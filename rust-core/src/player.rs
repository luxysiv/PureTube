//! Parser streamingData/caption. Việc resolve và giải mã nằm ở `extractor`.

use crate::dash;
use crate::http;
use crate::json;
use crate::model::{PlaybackPlan, PlaybackSource, PlaybackSubtitle, PlayerResult, VideoDetails};
use base64::engine::general_purpose::STANDARD as BASE64_STANDARD;
use base64::Engine;
use serde_json::Value;

const CAPTION_PLAYER_URL: &str = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false";
const MIME_DASH: &str = "application/dash+xml";
const MIME_HLS: &str = "application/x-mpegURL";
const MIME_MP4: &str = "video/mp4";
const MIME_VTT: &str = "text/vtt";
const DATA_URI_PREFIX: &str = "data:application/dash+xml;base64,";

#[derive(Clone, Debug, Default)]
pub struct YouTubeDashVideo {
    pub itag: i32,
    pub url: String,
    pub mime_type: String,
    pub codec: String,
    pub width: i32,
    pub height: i32,
    pub fps: i32,
    pub bitrate: i32,
    pub init_start: i64,
    pub init_end: i64,
    pub index_start: i64,
    pub index_end: i64,
    pub approx_duration_ms: i64,
}

#[derive(Clone, Debug, Default)]
pub struct YouTubeDashAudio {
    pub itag: i32,
    pub url: String,
    pub mime_type: String,
    pub codec: String,
    pub bitrate: i32,
    pub average_bitrate: i32,
    pub sample_rate: i32,
    pub channels: i32,
    pub is_drc: bool,
    pub is_original: bool,
    pub init_start: i64,
    pub init_end: i64,
    pub index_start: i64,
    pub index_end: i64,
    pub approx_duration_ms: i64,
}

#[derive(Clone, Debug, Default)]
pub struct YouTubeProgressiveStream {
    pub url: String,
    pub mime_type: String,
    pub height: i32,
}

#[derive(Clone, Debug, Default)]
pub struct YouTubeMediaStreams {
    pub dash_videos: Vec<YouTubeDashVideo>,
    pub dash_audios: Vec<YouTubeDashAudio>,
    pub progressive: Vec<YouTubeProgressiveStream>,
    pub hls_url: Option<String>,
    pub duration_seconds: i64,
    pub is_live: bool,
}

pub(crate) fn build_result(root: &Value, cpn: Option<&str>) -> Option<PlayerResult> {
    let streams = parse_media_streams(root, cpn);
    let subtitles = subtitle_tracks(root);
    let plan = build_playback_plan(&streams, subtitles)?;
    let video_details = root.get("videoDetails");
    let details = VideoDetails {
        description: json::str_key(video_details, "shortDescription"),
        view_count: json::str_key(video_details, "viewCount")
            .parse::<u64>()
            .unwrap_or(0),
        like_count: 0,
        published_time: String::new(),
        subscriber_count: 0,
        channel_avatar_url: String::new(),
        channel_id: json::str_key(video_details, "channelId"),
        channel_title: json::str_key(video_details, "author"),
    };
    let title = json::str_key(video_details, "title");
    Some(PlayerResult {
        plan,
        details,
        title,
    })
}

pub fn parse_media_streams(root: &Value, cpn: Option<&str>) -> YouTubeMediaStreams {
    let video_details = root.get("videoDetails");
    let streaming_data = match root.get("streamingData") {
        Some(v) if v.is_object() => v,
        _ => return YouTubeMediaStreams::default(),
    };

    let mut videos: Vec<YouTubeDashVideo> = Vec::new();
    let mut audios: Vec<YouTubeDashAudio> = Vec::new();
    if let Some(adaptive) = streaming_data
        .get("adaptiveFormats")
        .and_then(Value::as_array)
    {
        for format in adaptive {
            if is_video_mime(format) {
                if let Some(v) = parse_dash_video(format, cpn) {
                    videos.push(v);
                }
            } else if is_audio_mime(format) {
                if let Some(a) = parse_dash_audio(format, cpn) {
                    audios.push(a);
                }
            }
        }
    }

    let mut progressive: Vec<YouTubeProgressiveStream> = Vec::new();
    if let Some(formats) = streaming_data.get("formats").and_then(Value::as_array) {
        for format in formats {
            let url = append_content_playback_nonce(&json::str_key(Some(format), "url"), cpn);
            if url.is_empty() || !is_video_mime(format) {
                continue;
            }
            let mime_raw = json::str_key(Some(format), "mimeType");
            let mime_base = json::mime_base(&mime_raw);
            let mime_type = if mime_base.is_empty() {
                MIME_MP4.to_owned()
            } else {
                mime_base.to_owned()
            };
            progressive.push(YouTubeProgressiveStream {
                url,
                mime_type,
                height: json::i64_key(Some(format), "height") as i32,
            });
        }
    }

    let hls_url = streaming_data
        .get("hlsManifestUrl")
        .and_then(Value::as_str)
        .map(|s| s.trim().to_owned())
        .filter(|s| !s.is_empty());

    let is_live = video_details
        .and_then(|v| v.get("isLive"))
        .and_then(Value::as_bool)
        .unwrap_or(false);
    let mut duration = json::str_key(video_details, "lengthSeconds")
        .parse::<i64>()
        .unwrap_or(0);
    if duration <= 0 {
        let mut max_ms: Option<i64> = None;
        for ms in videos
            .iter()
            .map(|v| v.approx_duration_ms)
            .chain(audios.iter().map(|a| a.approx_duration_ms))
        {
            if ms > 0 {
                max_ms = Some(max_ms.map(|m| m.max(ms)).unwrap_or(ms));
            }
        }
        duration = max_ms.map(|ms| ms / 1000).unwrap_or(0);
    }

    YouTubeMediaStreams {
        dash_videos: videos,
        dash_audios: audios,
        progressive,
        hls_url,
        duration_seconds: duration,
        is_live,
    }
}

fn is_direct_media_url(url: &str) -> bool {
    let url = url.trim();
    if url.is_empty() {
        return false;
    }
    // `/initplayback` là endpoint bootstrap SABR, không phải media trực tiếp.
    // Nếu dùng làm DASH/progressive sẽ phát lỗi; phải để extractor fallback SABR.
    let lower = url.to_ascii_lowercase();
    !lower.contains("/initplayback")
}

fn append_content_playback_nonce(url: &str, cpn: Option<&str>) -> String {
    let url = url.trim();
    if !is_direct_media_url(url) {
        return String::new();
    }
    let Some(cpn) = cpn.filter(|c| !c.trim().is_empty()) else {
        return url.to_owned();
    };
    if url.contains("?cpn=") || url.contains("&cpn=") {
        return url.to_owned();
    }
    let sep = if url.contains('?') { "&" } else { "?" };
    format!("{url}{sep}cpn={cpn}")
}

fn is_video_mime(format: &Value) -> bool {
    json::mime_base(&json::str_key(Some(format), "mimeType")).starts_with("video/")
}

fn is_audio_mime(format: &Value) -> bool {
    json::mime_base(&json::str_key(Some(format), "mimeType")).starts_with("audio/")
}

fn parse_dash_video(format: &Value, cpn: Option<&str>) -> Option<YouTubeDashVideo> {
    let url = append_content_playback_nonce(&json::str_key(Some(format), "url"), cpn);
    if url.is_empty() {
        return None;
    }
    let (init_start, init_end) = json::range(Some(format), "initRange")?;
    let (index_start, index_end) = json::range(Some(format), "indexRange")?;
    let mime_type = json::mime_base(&json::str_key(Some(format), "mimeType")).to_owned();
    let codec = json::mime_codec(&json::str_key(Some(format), "mimeType"));
    let height = json::i64_key(Some(format), "height") as i32;
    let width = json::i64_key(Some(format), "width") as i32;
    let bitrate = json::i64_key(Some(format), "bitrate") as i32;
    if height <= 0 || width <= 0 || bitrate <= 0 || codec.is_empty() {
        return None;
    }
    Some(YouTubeDashVideo {
        itag: json::i64_key(Some(format), "itag") as i32,
        url,
        mime_type,
        codec,
        width,
        height,
        fps: json::i64_key(Some(format), "fps") as i32,
        bitrate,
        init_start,
        init_end,
        index_start,
        index_end,
        approx_duration_ms: long_value(format, "approxDurationMs"),
    })
}

fn parse_dash_audio(format: &Value, cpn: Option<&str>) -> Option<YouTubeDashAudio> {
    let url = append_content_playback_nonce(&json::str_key(Some(format), "url"), cpn);
    if url.is_empty() {
        return None;
    }
    let (init_start, init_end) = json::range(Some(format), "initRange")?;
    let (index_start, index_end) = json::range(Some(format), "indexRange")?;
    let mime_type = json::mime_base(&json::str_key(Some(format), "mimeType")).to_owned();
    let codec = json::mime_codec(&json::str_key(Some(format), "mimeType"));
    let bitrate = json::i64_key(Some(format), "bitrate") as i32;
    if bitrate <= 0 || codec.is_empty() {
        return None;
    }
    let audio_track = format.get("audioTrack");
    let is_original = match audio_track {
        None => true,
        Some(track) => track
            .get("audioIsDefault")
            .and_then(Value::as_bool)
            .unwrap_or(true),
    };
    Some(YouTubeDashAudio {
        itag: json::i64_key(Some(format), "itag") as i32,
        url,
        mime_type,
        codec,
        bitrate,
        average_bitrate: json::i64_key(Some(format), "averageBitrate") as i32,
        sample_rate: int_value(format, "audioSampleRate"),
        channels: int_value(format, "audioChannels"),
        is_drc: false, // matches Kotlin: not marked in mobile response
        is_original,
        init_start,
        init_end,
        index_start,
        index_end,
        approx_duration_ms: long_value(format, "approxDurationMs"),
    })
}

fn build_playback_plan(
    streams: &YouTubeMediaStreams,
    subtitles: Vec<PlaybackSubtitle>,
) -> Option<PlaybackPlan> {
    let generated = if streams.is_live {
        None
    } else {
        // No device codec probing in Rust core; pass None to keep all families (same as JVM fallback).
        dash::build(
            &streams.dash_videos,
            &streams.dash_audios,
            Some(streams.duration_seconds),
            None,
        )
    };

    let generated_source = generated.as_ref().map(|manifest| {
        let encoded = BASE64_STANDARD.encode(manifest.xml.as_bytes());
        PlaybackSource {
            uri: format!("{DATA_URI_PREFIX}{encoded}"),
            mime_type: Some(MIME_DASH.to_owned()),
            height: None,
            is_adaptive: true,
        }
    });

    let hls = streams.hls_url.as_ref().map(|u| PlaybackSource {
        uri: u.clone(),
        mime_type: Some(MIME_HLS.to_owned()),
        height: None,
        is_adaptive: true,
    });

    let mut progressive = streams.progressive.clone();
    progressive.sort_by_key(|a| std::cmp::Reverse(a.height));
    let progressive_sources: Vec<PlaybackSource> = progressive
        .into_iter()
        .map(|s| PlaybackSource {
            uri: s.url,
            mime_type: Some(if s.mime_type.is_empty() {
                MIME_MP4.to_owned()
            } else {
                s.mime_type
            }),
            height: if s.height > 0 { Some(s.height) } else { None },
            is_adaptive: false,
        })
        .collect();

    let mut candidates: Vec<PlaybackSource> = Vec::new();
    if let Some(g) = generated_source {
        candidates.push(g);
    }
    if let Some(h) = hls {
        candidates.push(h);
    }
    candidates.extend(progressive_sources);
    if candidates.is_empty() {
        return None;
    }

    let adaptive_heights: Vec<i32> = streams.dash_videos.iter().map(|v| v.height).collect();
    let qualities: Vec<i32> = if let Some(g) = generated.as_ref() {
        g.video_heights.clone()
    } else if streams.hls_url.is_some() {
        let mut q: Vec<i32> = adaptive_heights
            .into_iter()
            .chain(streams.progressive.iter().map(|p| p.height))
            .filter(|h| *h > 0)
            .collect();
        q.sort_by(|a, b| b.cmp(a));
        q.dedup();
        q
    } else {
        let mut q: Vec<i32> = streams
            .progressive
            .iter()
            .map(|p| p.height)
            .filter(|h| *h > 0)
            .collect();
        q.sort_by(|a, b| b.cmp(a));
        q.dedup();
        q
    };

    Some(PlaybackPlan {
        candidates,
        is_live: streams.is_live,
        qualities,
        subtitles,
    })
}

pub fn subtitle_tracks(root: &Value) -> Vec<PlaybackSubtitle> {
    let tracks = root
        .get("captions")
        .and_then(|c| c.get("playerCaptionsTracklistRenderer"))
        .and_then(|r| r.get("captionTracks"))
        .and_then(Value::as_array);
    let Some(tracks) = tracks else {
        return Vec::new();
    };

    // Best-effort device language from env; fallback empty (matches Kotlin default locale behavior spirit).
    let device_language = std::env::var("LANG")
        .ok()
        .and_then(|l| l.split(['_', '.', '-']).next().map(|s| s.to_lowercase()))
        .unwrap_or_default();
    let matches_device = |tag: &str| {
        if device_language.is_empty() {
            return false;
        }
        let tag = tag.to_lowercase();
        tag == device_language || tag.starts_with(&format!("{device_language}-"))
    };

    let mut mapped: Vec<PlaybackSubtitle> = Vec::new();
    for track in tracks {
        let base_url = json::str_key(Some(track), "baseUrl");
        if base_url.is_empty() {
            continue;
        }
        let language_tag = json::str_key(Some(track), "languageCode");
        let is_auto = json::str_key(Some(track), "kind") == "asr";
        let label = json::text(track.get("name")).unwrap_or_else(|| language_tag.clone());
        mapped.push(PlaybackSubtitle {
            uri: force_vtt_format(&base_url),
            mime_type: MIME_VTT.to_owned(),
            language_tag: language_tag.clone(),
            label: if is_auto {
                format!("{label} (tự động)")
            } else {
                label
            },
            is_auto_generated: is_auto,
            is_default: false,
        });
    }

    mapped.sort_by(|a, b| {
        a.is_auto_generated
            .cmp(&b.is_auto_generated)
            .then(matches_device(&b.language_tag).cmp(&matches_device(&a.language_tag)))
    });
    // dedupe by languageTag (keep first)
    let mut seen: std::collections::HashSet<String> = std::collections::HashSet::new();
    let mut deduped: Vec<PlaybackSubtitle> = Vec::new();
    for s in mapped {
        if seen.insert(s.language_tag.clone()) {
            deduped.push(s);
        }
    }

    let default_tag = deduped
        .iter()
        .find(|s| !s.is_auto_generated && matches_device(&s.language_tag))
        .or_else(|| deduped.iter().find(|s| matches_device(&s.language_tag)))
        .or_else(|| deduped.iter().find(|s| !s.is_auto_generated))
        .map(|s| s.language_tag.clone());

    for s in &mut deduped {
        s.is_default = Some(&s.language_tag) == default_tag.as_ref();
    }
    deduped.sort_by(|a, b| {
        b.is_default
            .cmp(&a.is_default)
            .then(a.is_auto_generated.cmp(&b.is_auto_generated))
            .then(a.label.cmp(&b.label))
    });
    deduped
}

pub(crate) fn fetch_caption_tracks(video_id: &str) -> Vec<PlaybackSubtitle> {
    let payload = json!({
        "context": {
            "client": {
                "clientName": "WEB",
                "clientVersion": "2.20260120.01.00",
                "hl": "vi",
                "gl": "VN",
                "utcOffsetMinutes": 0
            },
            "request": {
                "internalExperimentFlags": [],
                "useSsl": true
            },
            "user": {
                "lockedSafetyMode": false
            }
        },
        "videoId": video_id,
        "contentCheckOk": true,
        "racyCheckOk": true
    });
    let raw = match http::post_json(
        CAPTION_PLAYER_URL,
        &payload.to_string(),
        http::DESKTOP_USER_AGENT,
        &[],
        true,
    ) {
        Some(r) => r,
        None => return Vec::new(),
    };
    let root = match json::parse_object(Some(raw.as_str())) {
        Some(r) => r,
        None => return Vec::new(),
    };
    let status = root
        .get("playabilityStatus")
        .and_then(|s| s.get("status"))
        .and_then(Value::as_str)
        .unwrap_or("");
    if !status.is_empty() && status != "OK" {
        return Vec::new();
    }
    subtitle_tracks(&root)
}

fn force_vtt_format(base_url: &str) -> String {
    // Replace fmt=... param with fmt=vtt (same intent as Kotlin regex).
    let mut stripped = base_url.to_owned();
    // simple removal of fmt param occurrences
    loop {
        if let Some(pos) = stripped.find("fmt=") {
            // ensure it's a param boundary
            let before_ok =
                pos == 0 || matches!(stripped.as_bytes().get(pos - 1), Some(b'?' | b'&'));
            if before_ok {
                let mut end = pos;
                let bytes = stripped.as_bytes();
                while end < bytes.len() && bytes[end] != b'&' {
                    end += 1;
                }
                // also consume trailing '&' if present
                let mut remove_end = end;
                if remove_end < bytes.len() && bytes[remove_end] == b'&' {
                    remove_end += 1;
                }
                stripped.replace_range(pos..remove_end, "");
                // clean up possible leftover '&&' or trailing '?&'
                stripped = stripped.replace("?&", "?").replace("&&", "&");
                if stripped.ends_with('&') || stripped.ends_with('?') {
                    stripped.pop();
                }
                continue;
            } else {
                // not a param key, break to avoid infinite loop
                break;
            }
        }
        break;
    }
    let separator = if stripped.ends_with('?') || stripped.ends_with('&') {
        ""
    } else if stripped.contains('?') {
        "&"
    } else {
        "?"
    };
    format!("{stripped}{separator}fmt=vtt")
}

fn int_value(value: &Value, key: &str) -> i32 {
    match value.get(key) {
        Some(Value::Number(n)) => n.as_i64().unwrap_or(0) as i32,
        Some(Value::String(s)) => s.parse::<i32>().unwrap_or(0),
        _ => 0,
    }
}

fn long_value(value: &Value, key: &str) -> i64 {
    match value.get(key) {
        Some(Value::Number(n)) => n.as_i64().unwrap_or(-1),
        Some(Value::String(s)) => s.parse::<i64>().unwrap_or(-1),
        _ => -1,
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    #[test]
    fn append_cpn_only_when_missing() {
        let url = "https://rr.googlevideo.com/videoplayback?itag=22";
        assert_eq!(
            append_content_playback_nonce(url, Some("abc")),
            "https://rr.googlevideo.com/videoplayback?itag=22&cpn=abc"
        );
        assert_eq!(append_content_playback_nonce(url, None), url);
        let with = "https://rr.googlevideo.com/videoplayback?itag=22&cpn=abc";
        assert_eq!(append_content_playback_nonce(with, Some("def")), with);
    }

    #[test]
    fn initplayback_urls_are_not_direct_media() {
        let url = "https://rr3---sn.example.googlevideo.com/initplayback?source=youtube&itag=137";
        assert_eq!(append_content_playback_nonce(url, Some("abc")), "");
        assert_eq!(append_content_playback_nonce(url, None), "");
    }

    #[test]
    fn parse_media_streams_extracts_dash_progressive_and_hls() {
        let root = json!({
            "videoDetails": { "lengthSeconds": "120", "isLive": false, "title": "t", "author": "a", "channelId": "c", "shortDescription": "d", "viewCount": "42" },
            "streamingData": {
                "hlsManifestUrl": "https://example.com/master.m3u8",
                "adaptiveFormats": [
                    {
                        "itag": 137,
                        "url": "https://v.example/v?itag=137",
                        "mimeType": "video/mp4; codecs=\"avc1.64001f\"",
                        "width": 1920, "height": 1080, "fps": 30, "bitrate": 1000000,
                        "initRange": {"start": "0", "end": "100"},
                        "indexRange": {"start": "101", "end": "200"},
                        "approxDurationMs": "120000"
                    },
                    {
                        "itag": 140,
                        "url": "https://v.example/a?itag=140",
                        "mimeType": "audio/mp4; codecs=\"mp4a.40.2\"",
                        "bitrate": 128000, "averageBitrate": 128000,
                        "audioSampleRate": "44100", "audioChannels": 2,
                        "audioTrack": { "audioIsDefault": true },
                        "initRange": {"start": "0", "end": "50"},
                        "indexRange": {"start": "51", "end": "90"},
                        "approxDurationMs": "120000"
                    }
                ],
                "formats": [
                    { "itag": 18, "url": "https://v.example/p?itag=18", "mimeType": "video/mp4; codecs=\"avc1.42001E, mp4a.40.2\"", "height": 360 }
                ]
            }
        });
        let streams = parse_media_streams(&root, Some("cpn1"));
        assert_eq!(streams.duration_seconds, 120);
        assert!(!streams.is_live);
        assert_eq!(
            streams.hls_url.as_deref(),
            Some("https://example.com/master.m3u8")
        );
        assert_eq!(streams.dash_videos.len(), 1);
        assert_eq!(streams.dash_audios.len(), 1);
        assert_eq!(streams.progressive.len(), 1);
        assert!(streams.dash_videos[0].url.contains("cpn=cpn1"));
        assert!(streams.dash_audios[0].url.contains("cpn=cpn1"));
        assert!(streams.progressive[0].url.contains("cpn=cpn1"));
        assert_eq!(streams.dash_videos[0].codec, "avc1.64001f");
        assert_eq!(streams.dash_audios[0].channels, 2);
        assert!(streams.dash_audios[0].is_original);
    }

    #[test]
    fn subtitle_tracks_maps_and_defaults() {
        let root = json!({
            "captions": { "playerCaptionsTracklistRenderer": { "captionTracks": [
                {"baseUrl": "https://c.example?fmt=srv3&lang=vi", "languageCode": "vi", "name": {"simpleText": "Tiếng Việt"}},
                {"baseUrl": "https://c.example?fmt=srv3&lang=en", "languageCode": "en", "kind": "asr", "name": {"simpleText": "English"}}
            ] } }
        });
        let subs = subtitle_tracks(&root);
        assert_eq!(subs.len(), 2);
        assert!(subs.iter().all(|s| s.uri.contains("fmt=vtt")));
        assert!(subs
            .iter()
            .any(|s| s.is_auto_generated && s.label.contains("(tự động)")));
        assert!(subs.iter().any(|s| s.is_default));
    }

    #[test]
    fn force_vtt_replaces_fmt_param() {
        assert_eq!(
            force_vtt_format("https://x.y/c?fmt=srv3&lang=en"),
            "https://x.y/c?lang=en&fmt=vtt"
        );
        assert_eq!(
            force_vtt_format("https://x.y/c?lang=en"),
            "https://x.y/c?lang=en&fmt=vtt"
        );
    }
}
