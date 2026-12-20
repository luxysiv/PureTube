//! SABR (Server ABR) client, dùng khi player response WEB chỉ có
//! `serverAbrStreamingUrl` và không có URL tải trực tiếp.
//!
//! Request là `VideoPlaybackAbrRequest` (protobuf), response là UMP:
//! `[type][size][payload]`. PO token đi trong `streamerContext.po_token`,
//! visitor data đi ở header `X-Goog-Visitor-Id`. Các part MEDIA_HEADER/MEDIA/
//! MEDIA_END được ghép lại rồi phục vụ qua DASH manifest cục bộ, nên không
//! cần client ANDROID hay IOS.

use crate::http;
use crate::json;
use crate::model::{PlaybackPlan, PlaybackSource, PlayerResult, VideoDetails};
use crate::player;
use base64::engine::general_purpose::{STANDARD, URL_SAFE, URL_SAFE_NO_PAD};
use base64::Engine;
use flate2::read::GzDecoder;
use once_cell::sync::Lazy;
use serde_json::Value;
use std::collections::BTreeMap;
use std::io::{Read, Write};
use std::net::{TcpListener, TcpStream};
use std::sync::{Arc, Mutex};
use std::thread;
use std::time::Duration;
use url::Url;

const UMP_MEDIA_HEADER: u64 = 20;
const UMP_MEDIA: u64 = 21;
const UMP_MEDIA_END: u64 = 22;
const UMP_NEXT_REQUEST_POLICY: u64 = 35;
const UMP_SABR_REDIRECT: u64 = 43;
const UMP_SABR_ERROR: u64 = 44;
const UMP_END_OF_TRACK: u64 = 62;

/// WEB client id trong `StreamerContext.ClientInfo.client_name`.
const WEB_CLIENT_ID: u64 = 1;
const MAX_TRANSACTIONS: usize = 48;
const MAX_RESPONSE_BYTES: u64 = 64 * 1024 * 1024;
const MAX_TRACK_BYTES: usize = 128 * 1024 * 1024;

static SERVERS: Lazy<Mutex<Vec<Arc<SabrServer>>>> = Lazy::new(|| Mutex::new(Vec::new()));

#[derive(Clone, Debug)]
struct Format {
    itag: i32,
    last_modified: u64,
    xtags: String,
    is_audio: bool,
    width: i32,
    height: i32,
    bitrate: i32,
    mime_type: String,
    codec: String,
}

#[derive(Clone, Debug)]
struct Segment {
    seq: i32,
    start_ms: i64,
    duration_ms: i64,
    data: Vec<u8>,
}

#[derive(Debug)]
struct Track {
    itag: i32,
    mime_type: String,
    codec: String,
    width: i32,
    height: i32,
    bitrate: i32,
    init: Vec<u8>,
    segments: BTreeMap<i32, Segment>,
    last_end_ms: i64,
    last_seq: i32,
}

impl Track {
    fn new(format: &Format) -> Self {
        Self {
            itag: format.itag,
            mime_type: format.mime_type.clone(),
            codec: format.codec.clone(),
            width: format.width,
            height: format.height,
            bitrate: format.bitrate,
            init: Vec::new(),
            segments: BTreeMap::new(),
            last_end_ms: 0,
            last_seq: 0,
        }
    }

    fn add_segment(&mut self, segment: Segment) -> bool {
        if self.total_bytes() + segment.data.len() > MAX_TRACK_BYTES {
            return false;
        }
        self.last_end_ms = self.last_end_ms.max(segment.start_ms + segment.duration_ms);
        self.last_seq = self.last_seq.max(segment.seq);
        self.segments.insert(segment.seq, segment);
        true
    }

    fn total_bytes(&self) -> usize {
        self.init.len()
            + self
                .segments
                .values()
                .map(|segment| segment.data.len())
                .sum::<usize>()
    }
}

#[derive(Default)]
struct MediaHeader {
    header_id: u8,
    video_id: String,
    itag: i32,
    compression: u64,
    is_init: bool,
    seq: i32,
    start_ms: i64,
    duration_ms: i64,
    expected_len: u64,
}

#[derive(Default)]
struct ResponseOutcome {
    added_media: bool,
    end_of_track: bool,
    error: bool,
    backoff_ms: Option<u64>,
    redirect: Option<Url>,
    playback_cookie: Option<Vec<u8>>,
}

struct Session<'a> {
    url: Url,
    ustreamer: Vec<u8>,
    po_token: Option<Vec<u8>>,
    playback_cookie: Option<Vec<u8>>,
    visitor_data: Option<&'a str>,
    cpn: &'a str,
    client_version: &'a str,
    video_id: String,
    audio: Format,
    video: Option<Format>,
    request_number: usize,
}

#[derive(Clone)]
struct TrackAssets {
    mime: String,
    init: Vec<u8>,
    segments: BTreeMap<i32, Vec<u8>>,
}

struct SabrServer {
    base: String,
    tracks: Mutex<BTreeMap<String, TrackAssets>>,
}

/// Dựng `PlayerResult` từ session SABR. Trả None nếu response WEB không có đủ
/// thông tin để mở session hoặc server không trả media nào.
pub fn resolve_playback(
    root: &Value,
    po_token: Option<&str>,
    visitor_data: Option<&str>,
    cpn: Option<&str>,
    client_version: &str,
) -> Option<PlayerResult> {
    let streaming = root.get("streamingData")?;
    let endpoint = json::str_key(Some(streaming), "serverAbrStreamingUrl");
    let ustreamer_b64 = ustreamer_config(root)?;
    let ustreamer = decode_b64(&ustreamer_b64)?;
    let formats = parse_formats(streaming);
    let audio = pick_audio(&formats)?;
    let video = pick_video(&formats);
    let cpn = cpn.unwrap_or_default();

    let mut session = Session {
        url: endpoint_url(&endpoint, cpn)?,
        ustreamer,
        po_token: po_token_bytes(po_token),
        playback_cookie: None,
        visitor_data,
        cpn,
        client_version,
        video_id: json::str_key(root.get("videoDetails"), "id"),
        audio,
        video,
        request_number: 0,
    };
    let mut audio_track = Track::new(&session.audio);
    let mut video_track = session.video.as_ref().map(Track::new);
    let mut player_time_ms = 0i64;
    let mut last_bytes = 0usize;

    for _ in 0..MAX_TRANSACTIONS {
        let body = session.build_request(&audio_track, video_track.as_ref(), player_time_ms);
        let response = session.post(&body)?;
        let outcome = parse_response(
            &response,
            &session.video_id,
            &mut audio_track,
            video_track.as_mut(),
        );
        let has_redirect = outcome.redirect.is_some();
        let has_cookie = outcome.playback_cookie.is_some();
        let has_backoff = outcome.backoff_ms.is_some();
        let has_media =
            audio_track.total_bytes() > 0 || video_track.as_ref().map_or(0, Track::total_bytes) > 0;
        if outcome.error && !has_media {
            return None;
        }
        if outcome.error {
            break;
        }
        if let Some(url) = outcome.redirect {
            session.url = url;
        }
        if let Some(cookie) = outcome.playback_cookie {
            session.playback_cookie = Some(cookie);
        }
        if let Some(backoff) = outcome.backoff_ms {
            thread::sleep(Duration::from_millis(backoff.min(250)));
        }

        let total_bytes =
            audio_track.total_bytes() + video_track.as_ref().map_or(0, Track::total_bytes);
        let next_time = audio_track
            .last_end_ms
            .max(video_track.as_ref().map_or(0, |track| track.last_end_ms));
        let progressed =
            total_bytes > last_bytes || next_time > player_time_ms || outcome.added_media;
        last_bytes = total_bytes;
        if next_time > player_time_ms {
            player_time_ms = next_time;
        }

        if outcome.end_of_track {
            break;
        }
        // Có redirect/cookie/backoff nhưng chưa có media: server đang thiết lập
        // session, cần hỏi tiếp thay vì bỏ cuộc.
        if !progressed && !has_redirect && !has_cookie && !has_backoff {
            break;
        }
        session.request_number += 1;
        rebuild_query(&mut session.url, cpn, session.request_number);
    }

    if audio_track.total_bytes() == 0 && video_track.as_ref().map_or(0, Track::total_bytes) == 0 {
        return None;
    }

    let server = start_server(&audio_track, video_track.as_ref())?;
    let manifest = build_manifest(&server.base, video_track.as_ref(), &audio_track);
    let encoded = STANDARD.encode(manifest.as_bytes());
    let candidates = vec![PlaybackSource {
        uri: format!("data:application/dash+xml;base64,{encoded}"),
        mime_type: Some("application/dash+xml".to_owned()),
        height: None,
        is_adaptive: true,
    }];
    let qualities = video_track
        .as_ref()
        .filter(|track| track.height > 0)
        .map(|track| vec![track.height])
        .unwrap_or_default();

    Some(PlayerResult {
        plan: PlaybackPlan {
            candidates,
            is_live: false,
            qualities,
            subtitles: player::subtitle_tracks(root),
        },
        details: details_from_root(root),
        title: json::str_key(root.get("videoDetails"), "title"),
    })
}

impl Session<'_> {
    fn build_request(
        &self,
        audio_track: &Track,
        video_track: Option<&Track>,
        player_time_ms: i64,
    ) -> Vec<u8> {
        let mut out = Vec::new();
        let video = self.video.as_ref();
        let time = player_time_ms.max(0) as u64;

        // 1: client_abr_state
        let mut abr = Vec::new();
        if let Some(format) = video {
            pb_varint_field(&mut abr, 16, format.height.max(0) as u64);
            pb_varint_field(&mut abr, 18, format.width.max(0) as u64);
            pb_varint_field(&mut abr, 19, format.height.max(0) as u64);
            pb_varint_field(&mut abr, 21, format.height.max(360) as u64);
        }
        pb_bool_field(&mut abr, 22, false);
        let bandwidth = self.audio.bitrate.max(0) as u64 / 8
            + video.map_or(0, |format| format.bitrate.max(0) as u64 / 8);
        pb_varint_field(&mut abr, 23, bandwidth);
        pb_varint_field(&mut abr, 28, time);
        pb_varint_field(&mut abr, 34, 2); // visibility: fullscreen
        pb_fixed32_field(&mut abr, 35, 1.0);
        let track_mode = if video.is_some() { 0 } else { 1 };
        if track_mode != 0 {
            pb_varint_field(&mut abr, 40, track_mode);
        }
        pb_bool_field(&mut abr, 46, false);
        pb_bool_field(&mut abr, 85, false);
        pb_bytes_field(&mut out, 1, &abr);

        // 2: initialization_format_ids
        pb_bytes_field(&mut out, 2, &format_id_msg(&self.audio));
        if let Some(format) = video {
            pb_bytes_field(&mut out, 2, &format_id_msg(format));
        }

        // 3: buffered_ranges
        if player_time_ms > 0 {
            pb_buffered_range(&mut out, &self.audio, audio_track);
            if let (Some(format), Some(track)) = (video, video_track) {
                pb_buffered_range(&mut out, format, track);
            }
        }

        // 4/5: media_start_time_ms + video_playback_ustreamer_config
        pb_varint_field(&mut out, 4, time);
        if !self.ustreamer.is_empty() {
            pb_bytes_field(&mut out, 5, &self.ustreamer);
        }

        // 16/17: selected audio/video format ids
        pb_bytes_field(&mut out, 16, &format_id_msg(&self.audio));
        if let Some(format) = video {
            pb_bytes_field(&mut out, 17, &format_id_msg(format));
        }

        // 19: streamer_context — PO token là bytes, KHÔNG phải text.
        let mut context = Vec::new();
        let mut client_info = Vec::new();
        pb_string_field(&mut client_info, 1, "en");
        pb_varint_field(&mut client_info, 16, WEB_CLIENT_ID);
        pb_string_field(&mut client_info, 17, self.client_version);
        pb_bytes_field(&mut context, 1, &client_info);
        if let Some(token) = &self.po_token {
            pb_bytes_field(&mut context, 2, token);
        }
        if let Some(cookie) = &self.playback_cookie {
            pb_bytes_field(&mut context, 3, cookie);
        }
        pb_bytes_field(&mut out, 19, &context);

        // 22/23: itag cuối giúp server chọn đúng track khi tiếp tục session.
        pb_varint_field(&mut out, 22, video.map_or(0, |f| f.itag.max(0) as u64));
        pb_varint_field(&mut out, 23, self.audio.itag.max(0) as u64);
        out
    }

    fn post(&self, body: &[u8]) -> Option<Vec<u8>> {
        let mut request = http::agent()
            .post(self.url.as_str())
            .set("User-Agent", http::DESKTOP_USER_AGENT)
            .set("Accept", "application/vnd.yt-ump")
            .set("Accept-Encoding", "identity")
            .set("Content-Type", "application/x-protobuf")
            .set("Origin", "https://www.youtube.com")
            .set("Referer", "https://www.youtube.com/");
        if let Some(visitor) = self.visitor_data.filter(|value| !value.trim().is_empty()) {
            request = request.set("X-Goog-Visitor-Id", visitor);
        }
        let response = request.send_bytes(body).ok()?;
        let mut bytes = Vec::new();
        response
            .into_reader()
            .take(MAX_RESPONSE_BYTES)
            .read_to_end(&mut bytes)
            .ok()?;
        (!bytes.is_empty()).then_some(bytes)
    }
}

fn details_from_root(root: &Value) -> VideoDetails {
    let details = root.get("videoDetails");
    VideoDetails {
        description: json::str_key(details, "shortDescription"),
        view_count: json::str_key(details, "viewCount")
            .parse::<u64>()
            .unwrap_or(0),
        like_count: 0,
        published_time: String::new(),
        subscriber_count: 0,
        channel_avatar_url: String::new(),
        channel_id: json::str_key(details, "channelId"),
        channel_title: json::str_key(details, "author"),
    }
}

fn endpoint_url(raw: &str, cpn: &str) -> Option<Url> {
    let mut url = Url::parse(raw.trim()).ok()?;
    rebuild_query(&mut url, cpn, 0);
    Some(url)
}

fn rebuild_query(url: &mut Url, cpn: &str, request_number: usize) {
    let original_cpn = url
        .query_pairs()
        .find(|(key, _)| key == "cpn")
        .map(|(_, value)| value.into_owned());
    let kept: Vec<(String, String)> = url
        .query_pairs()
        .map(|(key, value)| (key.into_owned(), value.into_owned()))
        .filter(|(key, _)| !matches!(key.as_str(), "alr" | "cpn" | "rn"))
        .collect();
    let cpn = original_cpn.unwrap_or_else(|| cpn.to_owned());
    url.query_pairs_mut()
        .clear()
        .extend_pairs(kept)
        .append_pair("alr", "yes")
        .append_pair("cpn", &cpn)
        .append_pair("rn", &request_number.to_string());
}

fn ustreamer_config(root: &Value) -> Option<String> {
    let paths: &[&[&str]] = &[
        &[
            "player_config",
            "media_common_config",
            "media_ustreamer_request_config",
            "video_playback_ustreamer_config",
        ],
        &[
            "playerConfig",
            "mediaCommonConfig",
            "mediaUstreamerRequestConfig",
            "videoPlaybackUstreamerConfig",
        ],
    ];
    for path in paths {
        let mut value = Some(root);
        for key in *path {
            value = value.and_then(|current| current.get(*key));
        }
        if let Some(value) = value {
            let config = value
                .as_str()
                .map(str::to_owned)
                .unwrap_or_else(|| json::str_key(Some(value), "base64Config"));
            if !config.trim().is_empty() {
                return Some(config);
            }
        }
    }
    None
}

fn po_token_bytes(token: Option<&str>) -> Option<Vec<u8>> {
    let token = token?;
    if token.trim().is_empty() {
        return None;
    }
    Some(decode_b64(token).unwrap_or_else(|| token.as_bytes().to_vec()))
}

fn decode_b64(value: &str) -> Option<Vec<u8>> {
    let value = value.trim();
    if value.is_empty() {
        return None;
    }
    URL_SAFE_NO_PAD
        .decode(value)
        .or_else(|_| URL_SAFE.decode(value))
        .or_else(|_| STANDARD.decode(value))
        .ok()
}

fn parse_formats(streaming: &Value) -> Vec<Format> {
    let mut out = Vec::new();
    for key in ["adaptiveFormats", "formats"] {
        let Some(formats) = streaming.get(key).and_then(Value::as_array) else {
            continue;
        };
        for format in formats {
            let Some(itag) = format.get("itag").and_then(Value::as_i64) else {
                continue;
            };
            let mime = json::str_key(Some(format), "mimeType");
            let is_audio = mime.starts_with("audio/");
            if itag <= 0 || (!is_audio && !mime.starts_with("video/")) {
                continue;
            }
            let last_modified = format
                .get("lastModified")
                .and_then(Value::as_u64)
                .unwrap_or_else(|| {
                    json::str_key(Some(format), "lastModified")
                        .parse::<u64>()
                        .unwrap_or(0)
                });
            out.push(Format {
                itag: itag as i32,
                last_modified,
                xtags: json::str_key(Some(format), "xtags"),
                is_audio,
                width: format.get("width").and_then(Value::as_i64).unwrap_or(0) as i32,
                height: format.get("height").and_then(Value::as_i64).unwrap_or(0) as i32,
                bitrate: format.get("bitrate").and_then(Value::as_i64).unwrap_or(0) as i32,
                codec: json::mime_codec(&mime),
                mime_type: mime,
            });
        }
    }
    out
}

fn pick_audio(formats: &[Format]) -> Option<Format> {
    formats
        .iter()
        .filter(|format| format.is_audio)
        .max_by_key(|format| (format.bitrate, i32::from(format.mime_type.contains("mp4"))))
        .cloned()
}

fn pick_video(formats: &[Format]) -> Option<Format> {
    formats
        .iter()
        .filter(|format| !format.is_audio)
        .max_by_key(|format| {
            (
                format.height,
                format.bitrate,
                i32::from(format.mime_type.contains("mp4")),
            )
        })
        .cloned()
}

fn parse_response(
    data: &[u8],
    video_id: &str,
    audio_track: &mut Track,
    mut video_track: Option<&mut Track>,
) -> ResponseOutcome {
    let mut outcome = ResponseOutcome::default();
    let mut headers: BTreeMap<u8, MediaHeader> = BTreeMap::new();
    let mut buffers: BTreeMap<u8, Vec<u8>> = BTreeMap::new();

    for part in parse_ump(data) {
        match part.id {
            UMP_MEDIA_HEADER => {
                if let Some(header) = parse_media_header(part.payload) {
                    if header.video_id.is_empty()
                        || video_id.is_empty()
                        || header.video_id == video_id
                    {
                        headers.insert(header.header_id, header);
                    }
                }
            }
            UMP_MEDIA => {
                if let Some((header_id, payload)) = part.payload.split_first() {
                    buffers
                        .entry(*header_id)
                        .or_default()
                        .extend_from_slice(payload);
                }
            }
            UMP_MEDIA_END => {
                let Some(header_id) = part.payload.first().copied() else {
                    continue;
                };
                let Some(header) = headers.remove(&header_id) else {
                    continue;
                };
                let Some(bytes) = buffers.remove(&header_id) else {
                    continue;
                };
                if header.expected_len > 0 && header.expected_len != bytes.len() as u64 {
                    continue;
                }
                let Some(bytes) = decompress(&bytes, header.compression) else {
                    continue;
                };
                let video_matches = video_track
                    .as_ref()
                    .is_some_and(|track| track.itag == header.itag);
                let target = if header.itag == audio_track.itag {
                    Some(&mut *audio_track)
                } else if video_matches {
                    video_track.as_deref_mut()
                } else {
                    None
                };
                let Some(track) = target else {
                    continue;
                };
                if header.is_init {
                    track.init = bytes;
                    continue;
                }
                let seq = if header.seq > 0 {
                    header.seq
                } else {
                    track.segments.len() as i32 + 1
                };
                let start_ms = if header.start_ms > 0 {
                    header.start_ms
                } else {
                    track.last_end_ms
                };
                let segment = Segment {
                    seq,
                    start_ms,
                    duration_ms: header.duration_ms.max(1),
                    data: bytes,
                };
                outcome.added_media |= track.add_segment(segment);
            }
            UMP_NEXT_REQUEST_POLICY => {
                outcome.backoff_ms = pb_find_uint(part.payload, 4);
                outcome.playback_cookie = pb_find_bytes(part.payload, 7);
            }
            UMP_SABR_REDIRECT => {
                if let Some(raw) = pb_find_bytes(part.payload, 1) {
                    let raw = String::from_utf8_lossy(&raw);
                    if let Ok(url) = Url::parse(raw.trim()) {
                        if is_googlevideo(&url) {
                            outcome.redirect = Some(url);
                        }
                    }
                }
            }
            UMP_SABR_ERROR => outcome.error = true,
            UMP_END_OF_TRACK => outcome.end_of_track = true,
            _ => {}
        }
    }
    outcome
}

fn is_googlevideo(url: &Url) -> bool {
    url.scheme() == "https"
        && matches!(url.host_str(), Some(host) if host == "googlevideo.com" || host.ends_with(".googlevideo.com"))
}

fn decompress(data: &[u8], compression: u64) -> Option<Vec<u8>> {
    match compression {
        0 => Some(data.to_vec()),
        1 => {
            let mut out = Vec::new();
            GzDecoder::new(data).read_to_end(&mut out).ok()?;
            Some(out)
        }
        _ => None,
    }
}

fn parse_media_header(payload: &[u8]) -> Option<MediaHeader> {
    let mut header = MediaHeader::default();
    let mut pos = 0usize;
    while pos < payload.len() {
        let (tag, next) = read_pb_varint(payload, pos)?;
        pos = next;
        let field = tag >> 3;
        let wire = tag & 7;
        match (field, wire) {
            (1, 0) => {
                let (value, next) = read_pb_varint(payload, pos)?;
                header.header_id = value as u8;
                pos = next;
            }
            (2, 2) => {
                let (value, next) = pb_take_bytes(payload, pos)?;
                header.video_id = String::from_utf8_lossy(&value).into_owned();
                pos = next;
            }
            (3, 0) => {
                let (value, next) = read_pb_varint(payload, pos)?;
                header.itag = value as i32;
                pos = next;
            }
            (7, 0) => {
                let (value, next) = read_pb_varint(payload, pos)?;
                header.compression = value;
                pos = next;
            }
            (8, 0) => {
                let (value, next) = read_pb_varint(payload, pos)?;
                header.is_init = value != 0;
                pos = next;
            }
            (9, 0) => {
                let (value, next) = read_pb_varint(payload, pos)?;
                header.seq = value as i32;
                pos = next;
            }
            (11, 0) => {
                let (value, next) = read_pb_varint(payload, pos)?;
                header.start_ms = value as i64;
                pos = next;
            }
            (12, 0) => {
                let (value, next) = read_pb_varint(payload, pos)?;
                header.duration_ms = value as i64;
                pos = next;
            }
            (13, 2) => {
                let (value, next) = pb_take_bytes(payload, pos)?;
                if let Some(itag) = pb_find_uint(&value, 1) {
                    header.itag = itag as i32;
                }
                pos = next;
            }
            (14, 0) => {
                let (value, next) = read_pb_varint(payload, pos)?;
                header.expected_len = value;
                pos = next;
            }
            (15, 2) => {
                let (value, next) = pb_take_bytes(payload, pos)?;
                let start = pb_find_uint(&value, 1).unwrap_or(0) as i64;
                let duration = pb_find_uint(&value, 2).unwrap_or(0) as i64;
                let timescale = pb_find_uint(&value, 3).unwrap_or(1000) as i64;
                if timescale > 0 && header.start_ms == 0 && header.duration_ms == 0 {
                    header.start_ms = start * 1000 / timescale;
                    header.duration_ms = duration * 1000 / timescale;
                }
                pos = next;
            }
            _ => pos = pb_skip_field(payload, wire, pos)?,
        }
        if pos > payload.len() {
            return None;
        }
    }
    Some(header)
}

fn pb_find_uint(data: &[u8], target: u64) -> Option<u64> {
    let mut pos = 0usize;
    while pos < data.len() {
        let (tag, next) = read_pb_varint(data, pos)?;
        let field = tag >> 3;
        let wire = tag & 7;
        if field == target && wire == 0 {
            return read_pb_varint(data, next).map(|(value, _)| value);
        }
        pos = pb_skip_field(data, wire, next)?;
    }
    None
}

fn pb_find_bytes(data: &[u8], target: u64) -> Option<Vec<u8>> {
    let mut pos = 0usize;
    while pos < data.len() {
        let (tag, next) = read_pb_varint(data, pos)?;
        let field = tag >> 3;
        let wire = tag & 7;
        if field == target && wire == 2 {
            return pb_take_bytes(data, next).map(|(value, _)| value);
        }
        pos = pb_skip_field(data, wire, next)?;
    }
    None
}

fn pb_take_bytes(data: &[u8], pos: usize) -> Option<(Vec<u8>, usize)> {
    let (len, start) = read_pb_varint(data, pos)?;
    let end = start.checked_add(len as usize)?;
    if end > data.len() {
        return None;
    }
    Some((data[start..end].to_vec(), end))
}

fn pb_skip_field(data: &[u8], wire: u64, pos: usize) -> Option<usize> {
    match wire {
        0 => read_pb_varint(data, pos).map(|(_, next)| next),
        1 => (pos + 8 <= data.len()).then_some(pos + 8),
        2 => pb_take_bytes(data, pos).map(|(_, next)| next),
        5 => (pos + 4 <= data.len()).then_some(pos + 4),
        _ => None,
    }
}

fn format_id_msg(format: &Format) -> Vec<u8> {
    let mut out = Vec::new();
    pb_varint_field(&mut out, 1, format.itag.max(0) as u64);
    if format.last_modified > 0 {
        pb_varint_field(&mut out, 2, format.last_modified);
    }
    if !format.xtags.is_empty() {
        pb_string_field(&mut out, 3, &format.xtags);
    }
    out
}

fn pb_buffered_range(out: &mut Vec<u8>, format: &Format, track: &Track) {
    if track.last_seq <= 0 {
        return;
    }
    let mut range = Vec::new();
    pb_bytes_field(&mut range, 1, &format_id_msg(format));
    pb_varint_field(&mut range, 2, 0);
    pb_varint_field(&mut range, 3, track.last_end_ms.max(0) as u64);
    pb_varint_field(&mut range, 4, 1);
    pb_varint_field(&mut range, 5, track.last_seq.max(1) as u64);
    pb_bytes_field(out, 3, &range);
}

fn pb_varint_field(out: &mut Vec<u8>, field: u64, value: u64) {
    write_pb_varint(out, field << 3);
    write_pb_varint(out, value);
}

fn pb_bool_field(out: &mut Vec<u8>, field: u64, value: bool) {
    pb_varint_field(out, field, u64::from(value));
}

fn pb_fixed32_field(out: &mut Vec<u8>, field: u64, value: f32) {
    write_pb_varint(out, (field << 3) | 5);
    out.extend_from_slice(&value.to_le_bytes());
}

fn pb_bytes_field(out: &mut Vec<u8>, field: u64, value: &[u8]) {
    write_pb_varint(out, (field << 3) | 2);
    write_pb_varint(out, value.len() as u64);
    out.extend_from_slice(value);
}

fn pb_string_field(out: &mut Vec<u8>, field: u64, value: &str) {
    pb_bytes_field(out, field, value.as_bytes());
}

fn write_pb_varint(out: &mut Vec<u8>, mut value: u64) {
    while value >= 0x80 {
        out.push(((value as u8) & 0x7f) | 0x80);
        value >>= 7;
    }
    out.push(value as u8);
}

fn read_pb_varint(buf: &[u8], mut pos: usize) -> Option<(u64, usize)> {
    let mut shift = 0u32;
    let mut value = 0u64;
    while pos < buf.len() {
        let byte = buf[pos];
        pos += 1;
        value |= u64::from(byte & 0x7f) << shift;
        if byte & 0x80 == 0 {
            return Some((value, pos));
        }
        shift += 7;
        if shift > 63 {
            return None;
        }
    }
    None
}

struct UmpPart<'a> {
    id: u64,
    payload: &'a [u8],
}

fn parse_ump(data: &[u8]) -> Vec<UmpPart<'_>> {
    let mut parts = Vec::new();
    let mut pos = 0usize;
    while pos < data.len() {
        let Some((id, next)) = read_ump_varint(data, pos) else {
            break;
        };
        let Some((size, start)) = read_ump_varint(data, next) else {
            break;
        };
        let Some(end) = start.checked_add(size as usize) else {
            break;
        };
        if end > data.len() {
            break;
        }
        parts.push(UmpPart {
            id,
            payload: &data[start..end],
        });
        pos = end;
    }
    parts
}

/// UMP varint: 1–5 byte; với khung 5 byte, 4 byte sau là uint32 little-endian.
fn read_ump_varint(buf: &[u8], pos: usize) -> Option<(u64, usize)> {
    let first = *buf.get(pos)?;
    let len = if first < 0x80 {
        1
    } else if first < 0xc0 {
        2
    } else if first < 0xe0 {
        3
    } else if first < 0xf0 {
        4
    } else {
        5
    };
    let end = pos.checked_add(len)?;
    let bytes = buf.get(pos..end)?;
    let value = match len {
        1 => u64::from(bytes[0]),
        2 => u64::from(bytes[0] & 0x3f) | (u64::from(bytes[1]) << 6),
        3 => u64::from(bytes[0] & 0x1f) | (u64::from(bytes[1]) << 5) | (u64::from(bytes[2]) << 13),
        4 => {
            u64::from(bytes[0] & 0x0f)
                | (u64::from(bytes[1]) << 4)
                | (u64::from(bytes[2]) << 12)
                | (u64::from(bytes[3]) << 20)
        }
        _ => u64::from(u32::from_le_bytes([bytes[1], bytes[2], bytes[3], bytes[4]])),
    };
    Some((value, end))
}

fn write_ump_varint(out: &mut Vec<u8>, value: u64) {
    if value < 0x80 {
        out.push(value as u8);
    } else if value < 0x4000 {
        out.push(((value as u8) & 0x3f) | 0x80);
        out.push((value >> 6) as u8);
    } else if value < 0x20_0000 {
        out.push(((value as u8) & 0x1f) | 0xc0);
        out.push((value >> 5) as u8);
        out.push((value >> 13) as u8);
    } else if value < 0x1000_0000 {
        out.push(((value as u8) & 0x0f) | 0xe0);
        out.push((value >> 4) as u8);
        out.push((value >> 12) as u8);
        out.push((value >> 20) as u8);
    } else {
        out.push(0xf0);
        out.extend_from_slice(&(value as u32).to_le_bytes());
    }
}

fn start_server(audio: &Track, video: Option<&Track>) -> Option<Arc<SabrServer>> {
    let mut tracks = BTreeMap::new();
    tracks.insert("a".to_owned(), TrackAssets::from(audio));
    if let Some(track) = video {
        if !track.segments.is_empty() {
            tracks.insert("v".to_owned(), TrackAssets::from(track));
        }
    }
    let listener = TcpListener::bind("127.0.0.1:0").ok()?;
    let port = listener.local_addr().ok()?.port();
    let server = Arc::new(SabrServer {
        base: format!("http://127.0.0.1:{port}"),
        tracks: Mutex::new(tracks),
    });
    let shared = server.clone();
    thread::spawn(move || {
        for stream in listener.incoming().flatten() {
            let server = shared.clone();
            thread::spawn(move || handle_connection(stream, server));
        }
    });
    if let Ok(mut servers) = SERVERS.lock() {
        servers.push(server.clone());
        let excess = servers.len().saturating_sub(6);
        if excess > 0 {
            servers.drain(0..excess);
        }
    }
    Some(server)
}

impl From<&Track> for TrackAssets {
    fn from(track: &Track) -> Self {
        Self {
            mime: track.mime_type.clone(),
            init: track.init.clone(),
            segments: track
                .segments
                .iter()
                .map(|(seq, segment)| (*seq, segment.data.clone()))
                .collect(),
        }
    }
}

fn handle_connection(mut stream: TcpStream, server: Arc<SabrServer>) {
    let _ = stream.set_read_timeout(Some(Duration::from_secs(5)));
    let mut buffer = [0u8; 8192];
    let read = match stream.read(&mut buffer) {
        Ok(read) => read,
        Err(_) => return,
    };
    if read == 0 {
        return;
    }
    let request = String::from_utf8_lossy(&buffer[..read]);
    let path = request
        .lines()
        .next()
        .and_then(|line| line.split_whitespace().nth(1))
        .unwrap_or("/");
    let mut parts = path.trim_start_matches('/').split('/');
    let key = parts.next().unwrap_or("");
    let part = parts.next().unwrap_or("").split('.').next().unwrap_or("");

    let assets = match server
        .tracks
        .lock()
        .ok()
        .and_then(|tracks| tracks.get(key).cloned())
    {
        Some(assets) => assets,
        None => {
            send_not_found(&mut stream);
            return;
        }
    };
    let (data, mime) = if part == "init" {
        (assets.init.clone(), assets.mime.clone())
    } else {
        let Ok(seq) = part.parse::<i32>() else {
            send_not_found(&mut stream);
            return;
        };
        let Some(data) = assets.segments.get(&seq).cloned() else {
            send_not_found(&mut stream);
            return;
        };
        (data, assets.mime)
    };
    if data.is_empty() {
        send_not_found(&mut stream);
        return;
    }

    let (start, end) = parse_range(&request, data.len());
    let body = &data[start..end];
    let partial = request.to_ascii_lowercase().contains("range:");
    let status = if partial {
        "206 Partial Content"
    } else {
        "200 OK"
    };
    let mime = mime_base(&mime, "application/octet-stream");
    let mut headers = format!(
        "HTTP/1.1 {status}\r\nContent-Type: {mime}\r\nAccept-Ranges: bytes\r\nContent-Length: {}\r\nCache-Control: no-store\r\nAccess-Control-Allow-Origin: *\r\n",
        body.len()
    );
    if partial {
        headers.push_str(&format!(
            "Content-Range: bytes {}-{}/{}\r\n",
            start,
            end.saturating_sub(1),
            data.len()
        ));
    }
    headers.push_str("Connection: close\r\n\r\n");
    let _ = stream.write_all(headers.as_bytes());
    let _ = stream.write_all(body);
}

fn send_not_found(stream: &mut TcpStream) {
    let _ = stream
        .write_all(b"HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n");
}

fn parse_range(request: &str, len: usize) -> (usize, usize) {
    for line in request.lines() {
        let lower = line.to_ascii_lowercase();
        if let Some(value) = lower.strip_prefix("range:") {
            let value = value.trim().trim_start_matches("bytes=");
            let mut parts = value.split('-');
            let start = parts
                .next()
                .and_then(|value| value.parse::<usize>().ok())
                .unwrap_or(0);
            let end = parts
                .next()
                .and_then(|value| {
                    if value.is_empty() {
                        None
                    } else {
                        value.parse::<usize>().ok().map(|end| end + 1)
                    }
                })
                .unwrap_or(len);
            return (start.min(len), end.min(len).max(start));
        }
    }
    (0, len)
}

fn build_manifest(base: &str, video: Option<&Track>, audio: &Track) -> String {
    let duration = audio
        .last_end_ms
        .max(video.map_or(0, |track| track.last_end_ms));
    let mut manifest = format!(
        r#"<?xml version="1.0" encoding="UTF-8"?>
<MPD xmlns="urn:mpeg:dash:schema:mpd:2011" profiles="urn:mpeg:dash:profile:isoff-live:2011" type="static" mediaPresentationDuration="{}" minBufferTime="PT2S">
  <Period>
"#,
        dash_duration(duration)
    );
    if let Some(track) = video.filter(|track| !track.segments.is_empty()) {
        manifest.push_str(&adaptation_set(base, "v", track, true));
    }
    manifest.push_str(&adaptation_set(base, "a", audio, false));
    manifest.push_str("  </Period>\n</MPD>");
    manifest
}

fn adaptation_set(base: &str, key: &str, track: &Track, is_video: bool) -> String {
    let content_type = if is_video { "video" } else { "audio" };
    let id = if is_video { "0" } else { "1" };
    let dimensions = if is_video {
        format!(
            " width=\"{}\" height=\"{}\"",
            track.width.max(1),
            track.height.max(1)
        )
    } else {
        String::new()
    };
    format!(
        r#"    <AdaptationSet id="{id}" contentType="{content_type}" mimeType="{mime}" codecs="{codec}" segmentAlignment="true" startWithSAP="1"{dimensions}>
      <SegmentTemplate timescale="1000" initialization="{base}/{key}/init" media="{base}/{key}/$Number$.m4s">
        <SegmentTimeline>{timeline}</SegmentTimeline>
      </SegmentTemplate>
      <Representation id="{key}" bandwidth="{bitrate}"{dimensions}/>
    </AdaptationSet>
"#,
        mime = xml_escape(mime_base(&track.mime_type, "video/mp4")),
        codec = xml_escape(&track.codec),
        timeline = segment_timeline(track),
        bitrate = track.bitrate.max(1),
    )
}

fn segment_timeline(track: &Track) -> String {
    let mut timeline = String::new();
    let mut cursor = 0i64;
    for segment in track.segments.values() {
        let start = if segment.start_ms > 0 {
            segment.start_ms
        } else {
            cursor
        };
        let duration = segment.duration_ms.max(1);
        timeline.push_str(&format!("<S t=\"{}\" d=\"{}\"/>", start.max(0), duration));
        cursor = start + duration;
    }
    timeline
}

fn dash_duration(millis: i64) -> String {
    let seconds = (millis.max(1000) + 999) / 1000;
    format!("PT{seconds}S")
}

fn mime_base<'a>(mime: &'a str, fallback: &'a str) -> &'a str {
    let base = mime.split(';').next().unwrap_or("").trim();
    if base.is_empty() {
        fallback
    } else {
        base
    }
}

fn xml_escape(value: &str) -> String {
    value
        .replace('&', "&amp;")
        .replace('<', "&lt;")
        .replace('>', "&gt;")
        .replace('"', "&quot;")
        .replace('\'', "&apos;")
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    fn audio_format() -> Format {
        Format {
            itag: 140,
            last_modified: 1234,
            xtags: "itag=140".to_owned(),
            is_audio: true,
            width: 0,
            height: 0,
            bitrate: 128_000,
            mime_type: "audio/mp4; codecs=\"mp4a.40.2\"".to_owned(),
            codec: "mp4a.40.2".to_owned(),
        }
    }

    fn video_format() -> Format {
        Format {
            itag: 137,
            last_modified: 4321,
            xtags: "itag=137".to_owned(),
            is_audio: false,
            width: 1920,
            height: 1080,
            bitrate: 4_000_000,
            mime_type: "video/mp4; codecs=\"avc1.640028\"".to_owned(),
            codec: "avc1.640028".to_owned(),
        }
    }

    fn session() -> Session<'static> {
        Session {
            url: endpoint_url(
                "https://rr1.googlevideo.com/videoplayback?expire=42",
                "cpn-1",
            )
            .unwrap(),
            ustreamer: vec![1, 2, 3],
            po_token: Some(b"po-token".to_vec()),
            playback_cookie: None,
            visitor_data: Some("visitor-1"),
            cpn: "cpn-1",
            client_version: "2.20250312.04.00",
            video_id: "video-1".to_owned(),
            audio: audio_format(),
            video: Some(video_format()),
            request_number: 0,
        }
    }

    fn contains(bytes: &[u8], needle: &[u8]) -> bool {
        bytes.windows(needle.len()).any(|window| window == needle)
    }

    fn query(url: &Url, key: &str) -> Option<String> {
        url.query_pairs()
            .find(|(name, _)| name == key)
            .map(|(_, value)| value.into_owned())
    }

    #[test]
    fn ump_varints_round_trip() {
        for value in [
            0,
            1,
            127,
            128,
            300,
            16_383,
            16_384,
            1_000_000,
            u32::MAX as u64,
        ] {
            let mut bytes = Vec::new();
            write_ump_varint(&mut bytes, value);
            assert_eq!(read_ump_varint(&bytes, 0), Some((value, bytes.len())));
        }
    }

    #[test]
    fn request_uses_web_client_po_token_and_ustreamer_config() {
        let session = session();
        let body = session.build_request(&Track::new(&session.audio), None, 0);

        let mut client_info = Vec::new();
        pb_varint_field(&mut client_info, 16, WEB_CLIENT_ID);
        assert!(contains(&body, &client_info), "missing MWEB client id");
        assert!(contains(&body, b"2.20250312.04.00"), "missing version");
        assert!(contains(&body, b"po-token"), "missing PO token");
        assert!(contains(&body, &[1, 2, 3]), "missing ustreamer config");
        assert_eq!(query(&session.url, "rn").as_deref(), Some("0"));
    }

    #[test]
    fn endpoint_replaces_request_number_without_losing_existing_params() {
        let mut url =
            Url::parse("https://rr1.googlevideo.com/videoplayback?expire=42&rn=99&cpn=old")
                .unwrap();
        rebuild_query(&mut url, "new", 3);
        assert_eq!(query(&url, "expire").as_deref(), Some("42"));
        assert_eq!(query(&url, "rn").as_deref(), Some("3"));
        assert_eq!(query(&url, "cpn").as_deref(), Some("old"));
        assert_eq!(url.query_pairs().filter(|(key, _)| key == "rn").count(), 1);
    }

    #[test]
    fn reads_ustreamer_config_from_snake_and_camel_paths() {
        let snake = json!({
            "player_config": {
                "media_common_config": {
                    "media_ustreamer_request_config": {
                        "video_playback_ustreamer_config": "AQID"
                    }
                }
            }
        });
        let camel = json!({
            "playerConfig": {
                "mediaCommonConfig": {
                    "mediaUstreamerRequestConfig": {
                        "videoPlaybackUstreamerConfig": { "base64Config": "AQID" }
                    }
                }
            }
        });
        assert_eq!(ustreamer_config(&snake).as_deref(), Some("AQID"));
        assert_eq!(ustreamer_config(&camel).as_deref(), Some("AQID"));
    }

    #[test]
    fn parse_ump_reassembles_a_media_segment() {
        let mut header = Vec::new();
        pb_varint_field(&mut header, 1, 7);
        pb_string_field(&mut header, 2, "video-1");
        pb_varint_field(&mut header, 3, 140);
        pb_varint_field(&mut header, 8, 0);
        pb_varint_field(&mut header, 9, 1);
        pb_varint_field(&mut header, 12, 5000);
        pb_varint_field(&mut header, 14, 4);

        let mut data = Vec::new();
        write_ump_varint(&mut data, UMP_MEDIA_HEADER);
        write_ump_varint(&mut data, header.len() as u64);
        data.extend_from_slice(&header);
        write_ump_varint(&mut data, UMP_MEDIA);
        write_ump_varint(&mut data, 5);
        data.extend_from_slice(&[7, b'a', b'b', b'c', b'd']);
        write_ump_varint(&mut data, UMP_MEDIA_END);
        write_ump_varint(&mut data, 1);
        data.push(7);

        let mut audio = Track::new(&audio_format());
        let outcome = parse_response(&data, "video-1", &mut audio, None);
        assert!(outcome.added_media);
        assert_eq!(
            audio
                .segments
                .get(&1)
                .map(|segment| segment.data.as_slice()),
            Some(b"abcd".as_slice())
        );
        assert_eq!(audio.last_end_ms, 5000);
    }

    #[test]
    fn next_request_policy_supplies_playback_cookie() {
        let mut policy = Vec::new();
        pb_varint_field(&mut policy, 4, 120);
        pb_bytes_field(&mut policy, 7, b"cookie-1");
        let mut data = Vec::new();
        write_ump_varint(&mut data, UMP_NEXT_REQUEST_POLICY);
        write_ump_varint(&mut data, policy.len() as u64);
        data.extend_from_slice(&policy);

        let mut audio = Track::new(&audio_format());
        let outcome = parse_response(&data, "video-1", &mut audio, None);
        assert_eq!(outcome.backoff_ms, Some(120));
        assert_eq!(
            outcome.playback_cookie.as_deref(),
            Some(b"cookie-1".as_slice())
        );
    }

    #[test]
    fn manifest_uses_segment_template_for_local_media() {
        let mut audio = Track::new(&audio_format());
        audio.init = vec![1, 2];
        assert!(audio.add_segment(Segment {
            seq: 1,
            start_ms: 0,
            duration_ms: 5000,
            data: vec![3, 4, 5],
        }));
        let manifest = build_manifest("http://127.0.0.1:1234", None, &audio);
        assert!(manifest.contains("http://127.0.0.1:1234/a/init"));
        assert!(manifest.contains("http://127.0.0.1:1234/a/$Number$.m4s"));
        assert!(manifest.contains("<S t=\"0\" d=\"5000\"/>"));
    }
}
