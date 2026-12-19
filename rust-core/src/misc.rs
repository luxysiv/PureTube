//! Misc extractors ported from Kotlin data sources.
//! Kept in one module by request; wiring into lib is intentionally left to caller.

use crate::http;
use crate::json;
use crate::model::{ChannelPage, MixPlaylist, PlaylistPage, SponsorSegment, VideoItem};
use once_cell::sync::Lazy;
use serde_json::Value;
use sha2::{Digest, Sha256};
use std::collections::HashSet;
use std::sync::Mutex;
use std::time::{SystemTime, UNIX_EPOCH};

const BROWSE_URL: &str = "https://www.youtube.com/youtubei/v1/browse?prettyPrint=false";
const VIDEOS_TAB_PARAMS: &str = "EgZ2aWRlb3PyBgQKAjoA";
const CLIENT_VERSION: &str = "2.20260120.01.00";
const SUGGEST_URL: &str =
    "https://suggestqueries.google.com/complete/search?client=firefox&ds=yt&hl=vi&gl=VN&q=";
const DEFAULT_SPONSOR_API: &str = "https://sponsor.ajay.app/api/skipSegments";
const SPONSOR_UA: &str = "PureTube/1.0 (https://github.com/luxysiv/PureTube)";

#[derive(Clone)]
struct MixSession {
    id: String,
    title: String,
    last_video_id: String,
    seen_ids: HashSet<String>,
}

static MIX_SESSION: Lazy<Mutex<Option<MixSession>>> = Lazy::new(|| Mutex::new(None));
static MIX_REQUESTED: Lazy<Mutex<String>> = Lazy::new(|| Mutex::new(String::new()));

fn now_ms() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_millis() as i64)
        .unwrap_or(0)
}

fn web_headers() -> Vec<(&'static str, &'static str)> {
    Vec::new()
}

fn browse_payload(extra: Value) -> Value {
    let mut base = json!({
        "context": {
            "client": {
                "clientName": "WEB",
                "clientVersion": CLIENT_VERSION,
                "hl": "vi",
                "gl": "VN",
                "utcOffsetMinutes": 0
            }
        }
    });
    if let (Some(dst), Some(src)) = (base.as_object_mut(), extra.as_object()) {
        for (k, v) in src {
            dst.insert(k.clone(), v.clone());
        }
    }
    base
}

fn post_browse(payload: Value, referer: &str) -> Option<Value> {
    let body = payload.to_string();
    let raw = http::post_json(
        BROWSE_URL,
        &body,
        http::DESKTOP_USER_AGENT,
        &[("Referer", referer)],
        true,
    )?;
    let root = json::parse_object(Some(raw.as_str()))?;
    if root.get("error").is_some() {
        return None;
    }
    Some(root)
}

fn first_continuation_token(root: &Value) -> String {
    if let Some(item) = json::first_object_named(root, "continuationItemRenderer") {
        let token = item
            .get("continuationEndpoint")
            .and_then(|v| v.get("continuationCommand"))
            .and_then(|v| v.get("token"))
            .and_then(Value::as_str)
            .unwrap_or("")
            .trim();
        if !token.is_empty() {
            return token.to_owned();
        }
    }
    json::first_object_named(root, "continuationCommand")
        .and_then(|v| v.get("token"))
        .and_then(Value::as_str)
        .unwrap_or("")
        .trim()
        .to_owned()
}

fn looks_like_view_count(text: &str) -> bool {
    let lower = text.to_lowercase();
    lower.contains("lượt xem") || lower.contains("view")
}

fn looks_like_published_time(text: &str) -> bool {
    let lower = text.to_lowercase();
    lower.contains("trước")
        || lower.contains("ago")
        || lower.contains("vừa xong")
        || lower.contains("just now")
}

fn looks_like_subscriber_count(text: &str) -> bool {
    let lower = text.to_lowercase();
    lower.contains("người đăng ký") || lower.contains("subscriber")
}

/// Khớp `formatCompactCount` của Kotlin: `1,5 N` · `2,4 tr` · `1,2 tỷ`.
fn format_compact_count(value: u64) -> String {
    if value == 0 {
        return String::new();
    }
    let (divisor, suffix) = if value >= 1_000_000_000 {
        (1_000_000_000.0, "tỷ")
    } else if value >= 1_000_000 {
        (1_000_000.0, "tr")
    } else if value >= 1_000 {
        (1_000.0, "N")
    } else {
        return value.to_string();
    };
    let scaled = value as f64 / divisor;
    let text = if scaled >= 100.0 {
        format!("{scaled:.0}")
    } else {
        format!("{scaled:.1}")
    };
    format!("{} {suffix}", text.replace('.', ","))
}

fn format_views(text: &str) -> String {
    let value = json::parse_count(Some(text));
    format_compact_count(value)
}

fn parse_relative_time(text: &str, now_millis: i64) -> i64 {
    let raw = text.trim().to_lowercase();
    if raw.is_empty() {
        return 0;
    }
    if raw.contains("vừa xong") || raw.contains("just now") {
        return now_millis;
    }
    let re = regex_lite_find_amount_unit(&raw);
    let Some((amount, unit)) = re else {
        return 0;
    };
    let unit_ms: i64 = match unit.as_str() {
        "giây" | "second" | "seconds" => 1_000,
        "phút" | "minute" | "minutes" => 60_000,
        "giờ" | "hour" | "hours" => 3_600_000,
        "ngày" | "day" | "days" => 86_400_000,
        "tuần" | "week" | "weeks" => 604_800_000,
        "tháng" | "month" | "months" => 2_592_000_000,
        "năm" | "year" | "years" => 31_536_000_000,
        _ => return 0,
    };
    (now_millis - (amount * unit_ms as f64) as i64).max(0)
}

fn regex_lite_find_amount_unit(raw: &str) -> Option<(f64, String)> {
    // simple parser for "<number> <unit> (trước|ago)"
    let tokens: Vec<&str> = raw.split_whitespace().collect();
    for i in 0..tokens.len() {
        let t = tokens[i].trim_matches(|c: char| !c.is_ascii_digit() && c != '.' && c != ',');
        if t.is_empty() || !t.chars().any(|c| c.is_ascii_digit()) {
            continue;
        }
        let amount = t.replace(',', ".").parse::<f64>().ok()?;
        if i + 1 >= tokens.len() {
            continue;
        }
        let mut unit = tokens[i + 1]
            .trim_matches(|c: char| {
                !(c.is_alphabetic()
                    || c == 'ă'
                    || c == 'â'
                    || c == 'ê'
                    || c == 'ô'
                    || c == 'ơ'
                    || c == 'ư'
                    || c == 'đ')
            })
            .to_lowercase();
        if unit.is_empty() {
            continue;
        }
        // normalize plural
        if unit.ends_with('s')
            && !matches!(
                unit.as_str(),
                "giây" | "phút" | "giờ" | "ngày" | "tuần" | "tháng" | "năm"
            )
        {
            unit.pop();
        }
        let rest = tokens[i + 1..].join(" ");
        if rest.contains("trước") || rest.contains("ago") {
            return Some((amount, unit));
        }
    }
    None
}

fn text_of(value: Option<&Value>) -> String {
    match value {
        Some(Value::Object(map)) => {
            if let Some(dyn_text) = map.get("dynamicTextViewModel").and_then(|v| v.get("text")) {
                let t = json::text(Some(dyn_text)).unwrap_or_default();
                if !t.is_empty() {
                    return t;
                }
            }
            let t = json::text(Some(value.unwrap())).unwrap_or_default();
            if !t.is_empty() {
                return t;
            }
            map.get("content")
                .and_then(Value::as_str)
                .unwrap_or("")
                .to_owned()
        }
        Some(Value::String(s)) => s.clone(),
        _ => String::new(),
    }
}

fn collect_content_texts(array: &[&Value]) -> Vec<String> {
    fn collect(node: &Value, out: &mut Vec<String>) {
        match node {
            Value::Object(map) => {
                if let Some(s) = map.get("content").and_then(Value::as_str) {
                    if !s.is_empty() {
                        out.push(s.to_owned());
                    }
                }
                if let Some(s) = map.get("simpleText").and_then(Value::as_str) {
                    if !s.is_empty() {
                        out.push(s.to_owned());
                    }
                }
                for (_, v) in map {
                    collect(v, out);
                }
            }
            Value::Array(items) => {
                for v in items {
                    collect(v, out);
                }
            }
            Value::String(s) if !s.is_empty() => {
                out.push(s.clone());
            }
            _ => {}
        }
    }
    let mut out = Vec::new();
    for item in array {
        collect(item, &mut out);
    }
    out.into_iter().filter(|s| !s.trim().is_empty()).collect()
}

fn renderer_thumbnail(renderer: &Value) -> String {
    renderer
        .get("thumbnail")
        .map(|v| json::best_thumbnail_url(Some(v)))
        .unwrap_or_default()
}

fn channel_id(byline: Option<&Value>) -> String {
    let runs = byline.and_then(|v| v.get("runs")).and_then(Value::as_array);
    let Some(runs) = runs else {
        return String::new();
    };
    for run in runs {
        let browse = run
            .get("navigationEndpoint")
            .and_then(|v| v.get("browseEndpoint"))
            .and_then(|v| v.get("browseId"))
            .and_then(Value::as_str)
            .unwrap_or("");
        if !browse.is_empty() {
            return browse.to_owned();
        }
    }
    String::new()
}

fn channel_title(byline: Option<&Value>) -> String {
    json::text(byline)
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| "YouTube".to_owned())
}

fn duration_from_renderer(renderer: &Value) -> String {
    if let Some(t) = json::text(renderer.get("lengthText")) {
        if !t.is_empty() {
            return t;
        }
    }
    if let Some(overlays) = renderer.get("thumbnailOverlays").and_then(Value::as_array) {
        for overlay in overlays {
            let text = overlay
                .get("thumbnailOverlayTimeStatusRenderer")
                .and_then(|v| v.get("text"));
            if let Some(t) = json::text(text) {
                if !t.is_empty() {
                    return t;
                }
            }
        }
    }
    "--:--".to_owned()
}

fn channel_avatar(renderer: &Value) -> String {
    let candidates = [
        renderer
            .get("channelThumbnailSupportedRenderers")
            .and_then(|v| v.get("channelThumbnailWithLinkRenderer"))
            .and_then(|v| v.get("thumbnail")),
        renderer.get("channelThumbnail"),
        renderer.get("owner").and_then(|v| v.get("thumbnail")),
        renderer
            .get("videoOwnerRenderer")
            .and_then(|v| v.get("thumbnail")),
    ];
    for c in candidates.into_iter().flatten() {
        let url = json::best_thumbnail_url(Some(c));
        if !url.is_empty() {
            return url;
        }
    }
    String::new()
}

fn renderer_video_item(renderer: &Value, category: &str) -> Option<VideoItem> {
    let id = renderer
        .get("videoId")
        .and_then(Value::as_str)
        .unwrap_or("")
        .trim()
        .to_owned();
    if id.is_empty() {
        return None;
    }
    let byline = renderer
        .get("ownerText")
        .or_else(|| renderer.get("longBylineText"))
        .or_else(|| renderer.get("shortBylineText"));
    let thumb = renderer_thumbnail(renderer);
    let thumbnail_url = if thumb.is_empty() {
        format!("https://i.ytimg.com/vi/{id}/hqdefault.jpg")
    } else {
        thumb
    };
    let title = json::text(renderer.get("title")).unwrap_or_else(|| "Video YouTube".to_owned());
    let view_count = renderer
        .get("viewCountText")
        .and_then(|v| v.get("simpleText"))
        .and_then(Value::as_str)
        .filter(|s| !s.is_empty())
        .or_else(|| {
            renderer
                .get("shortViewCountText")
                .and_then(|v| v.get("simpleText"))
                .and_then(Value::as_str)
                .filter(|s| !s.is_empty())
        })
        .unwrap_or("")
        .to_owned();
    let published_time = renderer
        .get("publishedTimeText")
        .and_then(|v| v.get("simpleText"))
        .and_then(Value::as_str)
        .unwrap_or("")
        .to_owned();
    let description = json::text(renderer.get("descriptionSnippet")).unwrap_or_default();

    Some(VideoItem {
        id,
        title,
        channel_title: channel_title(byline),
        channel_id: channel_id(byline),
        description,
        duration: duration_from_renderer(renderer),
        view_count,
        published_time,
        thumbnail_url,
        category: category.to_owned(),
        channel_avatar_url: channel_avatar(renderer),
    })
}

fn lockup_metadata_rows(metadata: &Value) -> Vec<Vec<String>> {
    let rows = metadata
        .get("metadata")
        .and_then(|v| v.get("contentMetadataViewModel"))
        .and_then(|v| v.get("metadataRows"))
        .and_then(Value::as_array);
    let Some(rows) = rows else { return Vec::new() };
    let mut out = Vec::new();
    for row in rows {
        let parts = row
            .get("metadataParts")
            .and_then(Value::as_array)
            .cloned()
            .unwrap_or_default();
        let mut texts = Vec::new();
        for part in parts {
            let t = json::text(part.get("text")).unwrap_or_default();
            if !t.is_empty() {
                texts.push(t);
            }
        }
        if !texts.is_empty() {
            out.push(texts);
        }
    }
    out
}

fn lockup_video_item(lockup: &Value, category: &str) -> Option<VideoItem> {
    let id = lockup
        .get("contentId")
        .and_then(Value::as_str)
        .unwrap_or("")
        .to_owned();
    if id.len() != 11 {
        return None;
    }
    let content_type = lockup
        .get("contentType")
        .and_then(Value::as_str)
        .unwrap_or("");
    if !content_type.is_empty() && !content_type.contains("VIDEO") {
        return None;
    }
    let metadata = lockup
        .get("metadata")
        .and_then(|v| v.get("lockupMetadataViewModel"))?;
    let title = json::text(metadata.get("title"))?;

    let row_texts = lockup_metadata_rows(metadata);
    let channel_title_val = row_texts
        .first()
        .and_then(|r| r.first())
        .cloned()
        .unwrap_or_else(|| "YouTube".to_owned());
    let second = row_texts.get(1).cloned().unwrap_or_default();
    let view_count = second
        .iter()
        .find(|t| json::parse_count(Some(t)) > 0)
        .cloned()
        .unwrap_or_default();
    let published_time = second
        .iter()
        .find(|t| *t != &view_count)
        .cloned()
        .unwrap_or_default();

    let avatar_model = metadata
        .get("image")
        .and_then(|v| v.get("decoratedAvatarViewModel"));
    let browse_id = avatar_model
        .and_then(|v| v.get("rendererContext"))
        .and_then(|v| v.get("commandContext"))
        .and_then(|v| v.get("onTap"))
        .and_then(|v| v.get("innertubeCommand"))
        .and_then(|v| v.get("browseEndpoint"))
        .and_then(|v| v.get("browseId"))
        .and_then(Value::as_str)
        .unwrap_or("")
        .to_owned();

    let mut channel_avatar_url = String::new();
    let avatar_candidates = [
        avatar_model
            .and_then(|v| v.get("avatar"))
            .and_then(|v| v.get("avatarViewModel"))
            .and_then(|v| v.get("image")),
        avatar_model
            .and_then(|v| v.get("avatar"))
            .and_then(|v| v.get("avatarViewModel")),
        metadata.get("image"),
    ];
    for c in avatar_candidates.into_iter().flatten() {
        let u = json::best_thumbnail_url(Some(c));
        if !u.is_empty() {
            channel_avatar_url = u;
            break;
        }
    }

    let thumbnail_vm = lockup
        .get("contentImage")
        .and_then(|v| v.get("thumbnailViewModel"));
    let thumbnail_url_raw = thumbnail_vm
        .and_then(|v| v.get("image"))
        .map(|v| json::best_thumbnail_url(Some(v)))
        .unwrap_or_default();
    let thumbnail_url = if thumbnail_url_raw.is_empty() {
        format!("https://i.ytimg.com/vi/{id}/hqdefault.jpg")
    } else {
        thumbnail_url_raw
    };

    let mut duration = "--:--".to_owned();
    if let Some(overlays) = thumbnail_vm
        .and_then(|v| v.get("overlays"))
        .and_then(Value::as_array)
    {
        'outer: for overlay in overlays {
            if duration != "--:--" {
                break;
            }
            let badges = overlay
                .get("thumbnailBottomOverlayViewModel")
                .and_then(|v| v.get("badges"))
                .and_then(Value::as_array);
            let Some(badges) = badges else { continue };
            for badge in badges {
                let text = badge
                    .get("thumbnailBadgeViewModel")
                    .and_then(|v| v.get("text"))
                    .and_then(Value::as_str)
                    .unwrap_or("")
                    .to_owned();
                if is_duration_text(&text) {
                    duration = text;
                    break 'outer;
                }
            }
        }
    }

    Some(VideoItem {
        id,
        title,
        channel_title: channel_title_val,
        channel_id: browse_id,
        description: String::new(),
        duration,
        view_count,
        published_time,
        thumbnail_url,
        category: category.to_owned(),
        channel_avatar_url,
    })
}

fn is_duration_text(text: &str) -> bool {
    let parts: Vec<&str> = text.split(':').collect();
    if !(parts.len() == 2 || parts.len() == 3) {
        return false;
    }
    if parts.is_empty() || !parts[0].chars().all(|c| c.is_ascii_digit()) || parts[0].is_empty() {
        return false;
    }
    parts
        .iter()
        .skip(1)
        .all(|p| p.len() == 2 && p.chars().all(|c| c.is_ascii_digit()))
}

fn extract_initial_data(html: &str) -> Option<String> {
    let marker = "ytInitialData";
    let pos = html.find(marker)?;
    let eq = html[pos..].find('=')? + pos;
    let brace = html[eq..].find('{')? + eq;
    // brace-match JSON object
    let mut depth = 0i32;
    let mut in_str = false;
    let mut esc = false;
    for (i, ch) in html[brace..].char_indices() {
        let c = ch;
        if in_str {
            if esc {
                esc = false;
            } else if c == '\\' {
                esc = true;
            } else if c == '"' {
                in_str = false;
            }
            continue;
        }
        match c {
            '"' => in_str = true,
            '{' => depth += 1,
            '}' => {
                depth -= 1;
                if depth == 0 {
                    return Some(html[brace..=brace + i].to_owned());
                }
            }
            _ => {}
        }
    }
    None
}

fn parse_mix_playlist(
    json: &str,
    anchor_video_id: &str,
    playlist_id: &str,
    include_anchor: bool,
) -> Option<MixPlaylist> {
    let root = json::parse_object(Some(json))?;
    let playlist = root
        .get("contents")
        .and_then(|v| v.get("twoColumnWatchNextResults"))
        .and_then(|v| v.get("playlist"))
        .and_then(|v| v.get("playlist"))?;
    let contents = playlist.get("contents").and_then(Value::as_array)?;

    let mut items: Vec<VideoItem> = Vec::new();
    for item in contents {
        let renderer = item.get("playlistPanelVideoRenderer");
        let Some(renderer) = renderer else { continue };
        if let Some(video) = playlist_panel_video_item(renderer) {
            items.push(video);
        }
    }
    // distinct by id
    let mut seen = HashSet::new();
    let mut distinct = Vec::new();
    for v in items {
        if seen.insert(v.id.clone()) {
            distinct.push(v);
        }
    }
    let anchor_index = distinct.iter().position(|v| v.id == anchor_video_id);
    let videos = if include_anchor {
        distinct
    } else if let Some(idx) = anchor_index {
        distinct.into_iter().skip(idx + 1).collect()
    } else {
        distinct
    };

    Some(MixPlaylist {
        id: playlist
            .get("playlistId")
            .and_then(Value::as_str)
            .filter(|s| !s.is_empty())
            .unwrap_or(playlist_id)
            .to_owned(),
        title: playlist
            .get("title")
            .and_then(Value::as_str)
            .unwrap_or("")
            .to_owned(),
        videos: videos.clone(),
        has_more: !videos.is_empty(),
    })
}

fn playlist_panel_video_item(renderer: &Value) -> Option<VideoItem> {
    let id = renderer
        .get("videoId")
        .and_then(Value::as_str)
        .unwrap_or("")
        .to_owned();
    if id.len() != 11 {
        return None;
    }
    let title = json::text(renderer.get("title")).filter(|s| !s.is_empty())?;
    let byline = renderer
        .get("longBylineText")
        .or_else(|| renderer.get("shortBylineText"));
    let thumb = renderer_thumbnail(renderer);
    let thumbnail_url = if thumb.is_empty() {
        format!("https://i.ytimg.com/vi/{id}/hqdefault.jpg")
    } else {
        thumb
    };
    let view_count = renderer
        .get("viewCountText")
        .and_then(|v| v.get("simpleText"))
        .and_then(Value::as_str)
        .filter(|s| !s.is_empty())
        .or_else(|| {
            renderer
                .get("shortViewCountText")
                .and_then(|v| v.get("simpleText"))
                .and_then(Value::as_str)
                .filter(|s| !s.is_empty())
        })
        .unwrap_or("")
        .to_owned();

    Some(VideoItem {
        id,
        title,
        channel_title: channel_title(byline),
        channel_id: channel_id(byline),
        description: String::new(),
        duration: duration_from_renderer(renderer),
        view_count,
        published_time: String::new(),
        thumbnail_url,
        category: "YouTube".to_owned(),
        channel_avatar_url: String::new(),
    })
}

fn mix_page_blocking(
    anchor_video_id: &str,
    playlist_id: &str,
    include_anchor: bool,
) -> Option<MixPlaylist> {
    if anchor_video_id.is_empty() || playlist_id.is_empty() {
        return None;
    }
    let url = format!("https://www.youtube.com/watch?v={anchor_video_id}&list={playlist_id}");
    let html = http::get_text(&url, http::DESKTOP_USER_AGENT)?;
    let data = extract_initial_data(&html)?;
    parse_mix_playlist(&data, anchor_video_id, playlist_id, include_anchor)
}

pub fn mix_playlist(video_id: &str) -> Option<MixPlaylist> {
    if video_id.trim().is_empty() {
        return None;
    }
    let mix_id = format!("RD{video_id}");
    if let Ok(mut req) = MIX_REQUESTED.lock() {
        *req = mix_id.clone();
    }

    let page = mix_page_blocking(video_id, &mix_id, true)?;
    if page.videos.len() <= 1 {
        return None;
    }

    let req = MIX_REQUESTED.lock().ok()?;
    if *req != mix_id {
        return None;
    }
    let mut session = MIX_SESSION.lock().ok()?;
    *session = Some(MixSession {
        id: mix_id.clone(),
        title: page.title.clone(),
        last_video_id: page.videos.last().map(|v| v.id.clone()).unwrap_or_default(),
        seen_ids: page.videos.iter().map(|v| v.id.clone()).collect(),
    });
    Some(MixPlaylist {
        id: mix_id,
        title: page.title,
        videos: page.videos,
        has_more: page.has_more,
    })
}

pub fn home_mix(video_id: &str) -> Option<MixPlaylist> {
    if video_id.trim().is_empty() {
        return None;
    }
    let mix_id = format!("RD{video_id}");
    let page = mix_page_blocking(video_id, &mix_id, true)?;
    if page.videos.len() <= 1 {
        return None;
    }
    Some(MixPlaylist {
        id: mix_id,
        title: page.title,
        videos: page.videos,
        has_more: page.has_more,
    })
}

pub fn more_mix(mix_id: &str) -> Option<MixPlaylist> {
    let current = {
        let session = MIX_SESSION.lock().ok()?;
        session.clone().filter(|s| s.id == mix_id)?
    };

    let page = mix_page_blocking(&current.last_video_id, &current.id, false)?;

    let mut session_guard = MIX_SESSION.lock().ok()?;
    let active = session_guard.as_mut()?;
    if active.id != current.id {
        return None;
    }
    let mut videos = Vec::new();
    for v in page.videos.iter() {
        if active.seen_ids.insert(v.id.clone()) {
            videos.push(v.clone());
        }
    }
    if let Some(last) = page.videos.last() {
        active.last_video_id = last.id.clone();
    }
    let has_more = !videos.is_empty();
    Some(MixPlaylist {
        id: active.id.clone(),
        title: if active.title.is_empty() {
            page.title
        } else {
            active.title.clone()
        },
        videos,
        has_more,
    })
}

pub fn more_home_mix(mix_id: &str, anchor_video_id: &str) -> Option<MixPlaylist> {
    if mix_id.trim().is_empty() || anchor_video_id.trim().is_empty() {
        return None;
    }
    let page = mix_page_blocking(anchor_video_id, mix_id, false)?;
    Some(MixPlaylist {
        id: mix_id.to_owned(),
        title: page.title,
        videos: page.videos.clone(),
        has_more: !page.videos.is_empty(),
    })
}

fn parse_videos(root: &Value) -> Vec<VideoItem> {
    let mut out: Vec<VideoItem> = Vec::new();
    for lockup in json::objects_named(root, "lockupViewModel") {
        if let Some(item) = lockup_video_item(lockup, "YouTube") {
            out.push(item);
        }
    }
    for renderer in json::objects_named(root, "videoRenderer") {
        if let Some(item) = renderer_video_item(renderer, "YouTube") {
            out.push(item);
        }
    }
    for renderer in json::objects_named(root, "gridVideoRenderer") {
        if let Some(item) = renderer_video_item(renderer, "YouTube") {
            out.push(item);
        }
    }
    let mut seen = HashSet::new();
    out.into_iter()
        .filter(|v| seen.insert(v.id.clone()))
        .collect()
}

#[derive(Clone, Default)]
struct Header {
    title: String,
    avatar_url: String,
    banner_url: String,
    subscriber_count: String,
    description: String,
}

fn metadata_description(root: &Value) -> String {
    json::first_object_named(root, "channelMetadataRenderer")
        .and_then(|v| v.get("description"))
        .and_then(Value::as_str)
        .unwrap_or("")
        .to_owned()
}

fn metadata_subscriber(root: &Value) -> String {
    let owner = json::first_object_named(root, "videoOwnerRenderer");
    if let Some(owner) = owner {
        let t = owner
            .get("subscriberCountText")
            .and_then(|v| json::text(Some(v)))
            .unwrap_or_default();
        if !t.is_empty() {
            return t;
        }
    }
    json::first_object_named(root, "microformatDataRenderer")
        .and_then(|v| v.get("subscriberCountText"))
        .and_then(Value::as_str)
        .unwrap_or("")
        .to_owned()
}

fn parse_page_header(header: &Value) -> Header {
    let view_model = header
        .get("content")
        .and_then(|v| v.get("pageHeaderViewModel"))
        .or_else(|| header.get("pageHeaderViewModel"));

    let mut title = String::new();
    let mut avatar = String::new();
    let mut banner = String::new();
    let mut subs = String::new();
    let mut desc = String::new();

    if let Some(vm) = view_model {
        title = text_of(vm.get("title"));
        if title.is_empty() {
            title = json::text(vm.get("title")).unwrap_or_default();
        }
        let avatar_candidates = [
            vm.get("image")
                .and_then(|v| v.get("decoratedAvatarViewModel"))
                .and_then(|v| v.get("avatar"))
                .and_then(|v| v.get("avatarViewModel"))
                .and_then(|v| v.get("image")),
            vm.get("image")
                .and_then(|v| v.get("decoratedAvatarViewModel"))
                .and_then(|v| v.get("avatar"))
                .and_then(|v| v.get("avatarViewModel")),
            vm.get("image"),
        ];
        for c in avatar_candidates.into_iter().flatten() {
            let u = json::best_thumbnail_url(Some(c));
            if !u.is_empty() {
                avatar = u;
                break;
            }
        }
        banner = vm
            .get("banner")
            .and_then(|v| v.get("imageBannerViewModel"))
            .and_then(|v| v.get("image"))
            .map(|v| json::best_thumbnail_url(Some(v)))
            .unwrap_or_default();
        let metadata_rows = vm
            .get("metadata")
            .and_then(|v| v.get("contentMetadataViewModel"))
            .and_then(|v| v.get("metadataRows"))
            .and_then(Value::as_array);
        if let Some(rows) = metadata_rows {
            let refs: Vec<&Value> = rows.iter().collect();
            let texts = collect_content_texts(&refs);
            subs = texts
                .into_iter()
                .find(|t| looks_like_subscriber_count(t))
                .unwrap_or_default();
        }
        desc = text_of(vm.get("description"));
        if desc.is_empty() {
            desc = vm
                .get("description")
                .and_then(|v| v.get("descriptionPreviewViewModel"))
                .and_then(|v| v.get("description"))
                .and_then(|v| json::text(Some(v)))
                .unwrap_or_default();
        }
    }

    if title.is_empty() {
        title = text_of(header.get("pageTitle"));
        if title.is_empty() {
            title = json::text(header.get("pageTitle")).unwrap_or_default();
        }
    }

    Header {
        title,
        avatar_url: avatar,
        banner_url: banner,
        subscriber_count: subs,
        description: desc,
    }
}

fn parse_header(root: &Value) -> Header {
    if let Some(page_header) = json::first_object_named(root, "pageHeaderRenderer") {
        let from_page = parse_page_header(page_header);
        if !from_page.title.is_empty() {
            let mut h = from_page;
            if h.subscriber_count.is_empty() {
                h.subscriber_count = metadata_subscriber(root);
            }
            if h.description.is_empty() {
                h.description = metadata_description(root);
            }
            return h;
        }
    }

    if let Some(c4) = json::first_object_named(root, "c4TabbedHeaderRenderer") {
        let title = c4
            .get("title")
            .and_then(Value::as_str)
            .filter(|s| !s.is_empty())
            .map(|s| s.to_owned())
            .unwrap_or_else(|| json::text(c4.get("title")).unwrap_or_default());
        let avatar = c4
            .get("avatar")
            .map(|v| json::best_thumbnail_url(Some(v)))
            .unwrap_or_default();
        let banner = c4
            .get("banner")
            .map(|v| json::best_thumbnail_url(Some(v)))
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| {
                c4.get("tvBanner")
                    .map(|v| json::best_thumbnail_url(Some(v)))
                    .unwrap_or_default()
            });
        let subs = c4
            .get("subscriberCountText")
            .and_then(|v| json::text(Some(v)))
            .unwrap_or_default();
        return Header {
            title,
            avatar_url: avatar,
            banner_url: banner,
            subscriber_count: if subs.is_empty() {
                metadata_subscriber(root)
            } else {
                subs
            },
            description: metadata_description(root),
        };
    }

    let meta = json::first_object_named(root, "channelMetadataRenderer");
    let micro = json::first_object_named(root, "microformatDataRenderer");
    let title = meta
        .and_then(|v| v.get("title"))
        .and_then(Value::as_str)
        .unwrap_or("")
        .to_owned();
    let title = if title.is_empty() {
        micro
            .and_then(|v| v.get("title"))
            .and_then(Value::as_str)
            .unwrap_or("")
            .to_owned()
    } else {
        title
    };
    let avatar = meta
        .and_then(|v| v.get("avatar"))
        .map(|v| json::best_thumbnail_url(Some(v)))
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| {
            micro
                .and_then(|v| v.get("thumbnail"))
                .map(|v| json::best_thumbnail_url(Some(v)))
                .unwrap_or_default()
        });
    let desc = meta
        .and_then(|v| v.get("description"))
        .and_then(Value::as_str)
        .unwrap_or("")
        .to_owned();
    let desc = if desc.is_empty() {
        micro
            .and_then(|v| v.get("description"))
            .and_then(Value::as_str)
            .unwrap_or("")
            .to_owned()
    } else {
        desc
    };
    Header {
        title,
        avatar_url: avatar,
        banner_url: String::new(),
        subscriber_count: metadata_subscriber(root),
        description: desc,
    }
}

pub fn channel_page(channel_id: &str) -> Option<ChannelPage> {
    if channel_id.trim().is_empty() {
        return None;
    }
    let payload = browse_payload(json!({
        "browseId": channel_id,
        "params": VIDEOS_TAB_PARAMS,
    }));
    let root = post_browse(
        payload,
        &format!("https://www.youtube.com/channel/{channel_id}/videos"),
    )?;
    Some(parse_channel_page(channel_id, &root))
}

pub fn channel_page_more(channel_id: &str, continuation: &str) -> Option<ChannelPage> {
    if continuation.trim().is_empty() {
        return None;
    }
    let payload = browse_payload(json!({"continuation": continuation}));
    let root = post_browse(
        payload,
        &format!("https://www.youtube.com/channel/{channel_id}/videos"),
    )?;
    let videos = parse_videos(&root);
    Some(ChannelPage {
        channel_id: channel_id.to_owned(),
        title: String::new(),
        avatar_url: String::new(),
        banner_url: String::new(),
        subscriber_count: String::new(),
        description: String::new(),
        videos,
        next_token: first_continuation_token(&root),
    })
}

fn parse_channel_page(channel_id: &str, root: &Value) -> ChannelPage {
    let header = parse_header(root);
    let videos = parse_videos(root)
        .into_iter()
        .map(|mut video| {
            let needs_fill = video.channel_id.is_empty()
                || video.channel_title.is_empty()
                || video.channel_title == "YouTube";
            if needs_fill {
                if video.channel_id.is_empty() {
                    video.channel_id = channel_id.to_owned();
                }
                if (video.channel_title.is_empty() || video.channel_title == "YouTube")
                    && !header.title.is_empty()
                {
                    video.channel_title = header.title.clone();
                }
                if video.channel_avatar_url.is_empty() {
                    video.channel_avatar_url = header.avatar_url.clone();
                }
            }
            video
        })
        .collect();
    ChannelPage {
        channel_id: channel_id.to_owned(),
        title: header.title,
        avatar_url: header.avatar_url,
        banner_url: header.banner_url,
        subscriber_count: header.subscriber_count,
        description: header.description,
        videos,
        next_token: first_continuation_token(root),
    }
}

pub fn channel_videos(channel_id: &str, continuation: Option<&str>) -> Option<PlaylistPage> {
    if channel_id.trim().is_empty() && continuation.unwrap_or("").trim().is_empty() {
        return None;
    }
    let payload = if let Some(token) = continuation.filter(|s| !s.trim().is_empty()) {
        browse_payload(json!({"continuation": token}))
    } else {
        browse_payload(json!({
            "browseId": channel_id,
            "params": VIDEOS_TAB_PARAMS,
        }))
    };
    let referer = if channel_id.is_empty() {
        "https://www.youtube.com".to_owned()
    } else {
        format!("https://www.youtube.com/channel/{channel_id}/videos")
    };
    let root = post_browse(payload, &referer)?;
    let videos = parse_videos(&root);
    Some(PlaylistPage {
        videos,
        next_token: first_continuation_token(&root),
    })
}

fn decode_xml_entities(s: &str) -> String {
    s.replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
}

fn strip_tag_prefix(name: &str) -> &str {
    name.rsplit(':').next().unwrap_or(name)
}

fn find_tag_block<'a>(xml: &'a str, tag: &str, from: usize) -> Option<(usize, usize, &'a str)> {
    // returns (start_of_open_tag, end_of_block, inner)
    let mut i = from;
    let bytes = xml.as_bytes();
    while i < bytes.len() {
        if bytes[i] != b'<' {
            i += 1;
            continue;
        }
        // skip comments/decl
        if xml[i..].starts_with("<!--") {
            {
                let end = xml[i..].find("-->")?;
                i += end + 3;
                continue;
            }
        }
        if xml[i..].starts_with("<?") || xml[i..].starts_with("<!") {
            {
                let end = xml[i..].find('>')?;
                i += end + 1;
                continue;
            }
        }
        if xml[i..].starts_with("</") {
            i += 1;
            continue;
        }
        // parse tag name
        let name_start = i + 1;
        let mut k = name_start;
        while k < bytes.len() {
            let c = bytes[k] as char;
            if c.is_ascii_alphanumeric() || c == ':' || c == '_' || c == '-' {
                k += 1;
            } else {
                break;
            }
        }
        if k == name_start {
            i += 1;
            continue;
        }
        let name = &xml[name_start..k];
        if strip_tag_prefix(name) != tag {
            i = k;
            continue;
        }
        // find end of open tag
        let mut p = k;
        let mut self_close = false;
        let mut in_quote: Option<u8> = None;
        while p < bytes.len() {
            let b = bytes[p];
            if let Some(q) = in_quote {
                if b == q {
                    in_quote = None;
                }
                p += 1;
                continue;
            }
            if b == b'"' || b == b'\'' {
                in_quote = Some(b);
                p += 1;
                continue;
            }
            if b == b'>' {
                self_close = p > 0 && bytes[p - 1] == b'/';
                p += 1;
                break;
            }
            p += 1;
        }
        if self_close {
            return Some((i, p, ""));
        }
        // find matching close tag, accounting nesting of same tag name
        let mut depth = 1usize;
        let mut qpos = p;
        while qpos < bytes.len() {
            if bytes[qpos] != b'<' {
                qpos += 1;
                continue;
            }
            if xml[qpos..].starts_with("<!--") {
                if let Some(end) = xml[qpos..].find("-->") {
                    qpos += end + 3;
                    continue;
                } else {
                    break;
                }
            }
            if xml[qpos..].starts_with("<?")
                || (xml[qpos..].starts_with("<!") && !xml[qpos..].starts_with("</"))
            {
                if let Some(end) = xml[qpos..].find('>') {
                    qpos += end + 1;
                    continue;
                } else {
                    break;
                }
            }
            let is_close = xml[qpos..].starts_with("</");
            let ns = if is_close { qpos + 2 } else { qpos + 1 };
            let mut ne = ns;
            while ne < bytes.len() {
                let c = bytes[ne] as char;
                if c.is_ascii_alphanumeric() || c == ':' || c == '_' || c == '-' {
                    ne += 1;
                } else {
                    break;
                }
            }
            if ne == ns {
                qpos += 1;
                continue;
            }
            let n = &xml[ns..ne];
            if strip_tag_prefix(n) == tag {
                // find tag end
                let mut r = ne;
                let mut iq: Option<u8> = None;
                let mut sc = false;
                while r < bytes.len() {
                    let b = bytes[r];
                    if let Some(q) = iq {
                        if b == q {
                            iq = None;
                        }
                        r += 1;
                        continue;
                    }
                    if b == b'"' || b == b'\'' {
                        iq = Some(b);
                        r += 1;
                        continue;
                    }
                    if b == b'>' {
                        sc = r > 0 && bytes[r - 1] == b'/';
                        r += 1;
                        break;
                    }
                    r += 1;
                }
                if is_close {
                    depth -= 1;
                    if depth == 0 {
                        return Some((i, r, &xml[p..qpos]));
                    }
                } else if !sc {
                    depth += 1;
                }
                qpos = r;
                continue;
            }
            qpos = ne;
        }
        return None;
    }
    None
}

fn find_all_tag_blocks<'a>(xml: &'a str, tag: &str) -> Vec<(usize, usize, &'a str)> {
    let mut out = Vec::new();
    let mut from = 0usize;
    while let Some((s, e, inner)) = find_tag_block(xml, tag, from) {
        out.push((s, e, inner));
        from = e;
        if from >= xml.len() {
            break;
        }
    }
    out
}

fn tag_text(xml: &str, tag: &str) -> String {
    find_tag_block(xml, tag, 0)
        .map(|(_, _, inner)| decode_xml_entities(inner.trim()))
        .unwrap_or_default()
}

fn tag_attr(xml: &str, tag: &str, attr: &str) -> String {
    // find first matching tag (open or self-close) and read attr
    let mut i = 0usize;
    let bytes = xml.as_bytes();
    while i < bytes.len() {
        if bytes[i] != b'<' {
            i += 1;
            continue;
        }
        if xml[i..].starts_with("</")
            || xml[i..].starts_with("<!--")
            || xml[i..].starts_with("<!")
            || xml[i..].starts_with("<?")
        {
            i += 1;
            continue;
        }
        let ns = i + 1;
        let mut ne = ns;
        while ne < bytes.len() {
            let c = bytes[ne] as char;
            if c.is_ascii_alphanumeric() || c == ':' || c == '_' || c == '-' {
                ne += 1;
            } else {
                break;
            }
        }
        if ne == ns {
            i += 1;
            continue;
        }
        let name = &xml[ns..ne];
        let mut p = ne;
        let mut in_quote: Option<u8> = None;
        let mut tag_end = p;
        while p < bytes.len() {
            let b = bytes[p];
            if let Some(q) = in_quote {
                if b == q {
                    in_quote = None;
                }
                p += 1;
                continue;
            }
            if b == b'"' || b == b'\'' {
                in_quote = Some(b);
                p += 1;
                continue;
            }
            if b == b'>' {
                tag_end = p;
                p += 1;
                break;
            }
            p += 1;
        }
        if strip_tag_prefix(name) == tag {
            let head = &xml[ne..tag_end];
            // parse attributes
            let mut a = 0usize;
            let hb = head.as_bytes();
            while a < hb.len() {
                while a < hb.len() && (hb[a] as char).is_whitespace() {
                    a += 1;
                }
                let ks = a;
                while a < hb.len() {
                    let c = hb[a] as char;
                    if c.is_ascii_alphanumeric() || c == ':' || c == '_' || c == '-' {
                        a += 1;
                    } else {
                        break;
                    }
                }
                if a == ks {
                    a += 1;
                    continue;
                }
                let key = &head[ks..a];
                while a < hb.len() && (hb[a] as char).is_whitespace() {
                    a += 1;
                }
                if a >= hb.len() || hb[a] != b'=' {
                    continue;
                }
                a += 1;
                while a < hb.len() && (hb[a] as char).is_whitespace() {
                    a += 1;
                }
                if a >= hb.len() {
                    break;
                }
                let quote = hb[a];
                if quote != b'"' && quote != b'\'' {
                    // unquoted
                    let vs = a;
                    while a < hb.len() && !(hb[a] as char).is_whitespace() && hb[a] != b'>' {
                        a += 1;
                    }
                    if strip_tag_prefix(key) == attr || key == attr {
                        return decode_xml_entities(&head[vs..a]);
                    }
                    continue;
                }
                a += 1;
                let vs = a;
                while a < hb.len() && hb[a] != quote {
                    a += 1;
                }
                let val = &head[vs..a.min(hb.len())];
                if a < hb.len() {
                    a += 1;
                }
                if strip_tag_prefix(key) == attr || key == attr {
                    return decode_xml_entities(val);
                }
            }
        }
        i = p.max(i + 1);
    }
    String::new()
}

fn parse_rfc3339_millis(value: &str) -> i64 {
    let s = value.trim();
    if s.is_empty() {
        return 0;
    }
    // Formats: 2024-05-01T12:34:56Z or +00:00
    // Minimal parse without chrono.
    let re_date = split_once(s, 'T');
    let Some((date, time_part)) = re_date else {
        return 0;
    };
    let mut dparts = date.split('-');
    let (Some(y), Some(mo), Some(d)) = (dparts.next(), dparts.next(), dparts.next()) else {
        return 0;
    };
    let Ok(year) = y.parse::<i32>() else {
        return 0;
    };
    let Ok(month) = mo.parse::<u32>() else {
        return 0;
    };
    let Ok(day) = d.parse::<u32>() else {
        return 0;
    };

    // time part may end with Z or timezone
    let (time_str, tz_offset_secs) = if let Some(t) = time_part.strip_suffix('Z') {
        (t, 0i64)
    } else {
        // find +hh:mm or -hh:mm at end
        let mut split_idx = None;
        let bytes = time_part.as_bytes();
        let mut i = bytes.len() as i32 - 1;
        while i >= 0 {
            let b = bytes[i as usize];
            if b == b'+' || b == b'-' {
                // ensure looks like timezone
                if time_part.len() - (i as usize) >= 6 {
                    split_idx = Some(i as usize);
                }
                break;
            }
            i -= 1;
        }
        if let Some(idx) = split_idx {
            let t = &time_part[..idx];
            let tz = &time_part[idx..];
            let sign = if tz.starts_with('-') { -1i64 } else { 1i64 };
            let tzv = tz.trim_start_matches('+').trim_start_matches('-');
            let mut tp = tzv.split(':');
            let hh = tp.next().and_then(|x| x.parse::<i64>().ok()).unwrap_or(0);
            let mm = tp.next().and_then(|x| x.parse::<i64>().ok()).unwrap_or(0);
            (t, sign * (hh * 3600 + mm * 60))
        } else {
            (time_part, 0i64)
        }
    };

    let mut tparts = time_str.split(':');
    let Some(hs) = tparts.next() else {
        return 0;
    };
    let Some(ms) = tparts.next() else {
        return 0;
    };
    let ss_raw = tparts.next().unwrap_or("0");
    // seconds may have fractional
    let ss = ss_raw.split('.').next().unwrap_or(ss_raw);
    let Ok(hour) = hs.parse::<i64>() else {
        return 0;
    };
    let Ok(min) = ms.parse::<i64>() else {
        return 0;
    };
    let Ok(sec) = ss.parse::<i64>() else {
        return 0;
    };

    let days = days_from_civil(year, month as i32, day as i32);
    let mut epoch = days * 86_400_000 + (hour * 3600 + min * 60 + sec) * 1000;
    // tz_offset_secs is local offset from UTC; epoch should be UTC
    epoch -= tz_offset_secs * 1000;
    epoch.max(0)
}

fn split_once(s: &str, ch: char) -> Option<(&str, &str)> {
    let idx = s.find(ch)?;
    Some((&s[..idx], &s[idx + ch.len_utf8()..]))
}

// days since Unix epoch, algorithm from Howard Hinnant (public domain)
fn days_from_civil(y: i32, m: i32, d: i32) -> i64 {
    let y = y - if m <= 2 { 1 } else { 0 };
    let era = if y >= 0 { y } else { y - 399 } / 400;
    let yoe = y - era * 400;
    let mp = m + if m > 2 { -3 } else { 9 };
    let doy = (153 * mp + 2) / 5 + d - 1;
    let doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
    (era as i64) * 146097 + (doe as i64) - 719468
}

pub fn parse_atom_feed(xml: &str, now_millis: i64) -> Vec<VideoItem> {
    let _ = now_millis;
    let mut paired: Vec<(i64, VideoItem)> = Vec::new();
    let mut seen = HashSet::new();
    for (_, _, inner) in find_all_tag_blocks(xml, "entry") {
        let video_id = tag_text(inner, "videoId");
        if video_id.is_empty() || !seen.insert(video_id.clone()) {
            continue;
        }
        let title = {
            let t = tag_text(inner, "title");
            if t.is_empty() {
                format!("Video {video_id}")
            } else {
                t
            }
        };
        let group_inner = find_tag_block(inner, "group", 0)
            .map(|(_, _, g)| g)
            .unwrap_or(inner);
        let thumb = tag_attr(group_inner, "thumbnail", "url");
        let thumb = if thumb.is_empty() {
            tag_attr(inner, "thumbnail", "url")
        } else {
            thumb
        };
        let views_raw = tag_attr(inner, "statistics", "views");
        let view_count = views_raw
            .parse::<u64>()
            .ok()
            .map(format_compact_count)
            .unwrap_or_default();
        let published_at = parse_rfc3339_millis(&tag_text(inner, "published"));
        paired.push((
            published_at,
            VideoItem {
                id: video_id,
                title,
                channel_title: String::new(),
                channel_id: String::new(),
                description: String::new(),
                duration: "--:--".to_owned(),
                view_count,
                published_time: String::new(),
                thumbnail_url: json::normalize_url(&thumb),
                category: "YouTube".to_owned(),
                channel_avatar_url: String::new(),
            },
        ));
    }
    paired.sort_by_key(|a| std::cmp::Reverse(a.0));
    paired.into_iter().map(|(_, item)| item).collect()
}

pub fn subscription_feed(url: &str) -> Option<PlaylistPage> {
    let xml = http::get_text(url, http::DESKTOP_USER_AGENT)?;
    let videos = parse_atom_feed(&xml, now_ms());
    Some(PlaylistPage {
        videos,
        next_token: String::new(),
    })
}

pub fn suggestions(query: &str, limit: usize) -> Vec<String> {
    let trimmed = query.trim();
    if trimmed.is_empty() {
        return Vec::new();
    }
    let limit = limit.clamp(1, 20);
    let url = format!("{}{}", SUGGEST_URL, url_encode(trimmed));
    let raw = match http::get_with_headers(&url, &[("Accept-Language", "vi-VN,vi;q=0.9,en;q=0.8")])
    {
        Some(v) if !v.trim().is_empty() => v,
        _ => return Vec::new(),
    };
    let parsed = match serde_json::from_str::<Value>(&raw) {
        Ok(v) => v,
        Err(_) => return Vec::new(),
    };
    let arr = parsed.get(1).and_then(Value::as_array);
    let Some(arr) = arr else {
        return Vec::new();
    };
    let mut out: Vec<String> = Vec::new();
    for item in arr {
        let Some(s) = item.as_str() else { continue };
        let s = s.trim();
        if s.is_empty() {
            continue;
        }
        if out.iter().any(|x| x.eq_ignore_ascii_case(s)) {
            continue;
        }
        out.push(s.to_owned());
        if out.len() >= limit {
            break;
        }
    }
    out
}

fn url_encode(s: &str) -> String {
    // minimal encode for query
    let mut out = String::with_capacity(s.len());
    for b in s.bytes() {
        match b {
            b'A'..=b'Z' | b'a'..=b'z' | b'0'..=b'9' | b'-' | b'_' | b'.' | b'~' => {
                out.push(b as char)
            }
            b' ' => out.push_str("%20"),
            _ => {
                out.push('%');
                out.push_str(&format!("{:02X}", b));
            }
        }
    }
    out
}

pub fn sponsor_hash_prefix(video_id: &str) -> String {
    let mut hasher = Sha256::new();
    hasher.update(video_id.as_bytes());
    let digest = hasher.finalize();
    let mut hex = String::with_capacity(digest.len() * 2);
    for b in digest {
        hex.push_str(&format!("{:02x}", b));
    }
    hex.chars().take(4).collect()
}

fn sponsor_url(
    base: &str,
    video_id: &str,
    categories: &[String],
    use_hash_prefix: bool,
) -> Option<String> {
    let base = if base.trim().is_empty() {
        DEFAULT_SPONSOR_API
    } else {
        base.trim()
    };
    let base_trim = base.trim_end_matches('/');
    let mut url = if use_hash_prefix {
        format!("{}/{}", base_trim, sponsor_hash_prefix(video_id))
    } else {
        base_trim.to_owned()
    };
    let mut sep = if url.contains('?') { '&' } else { '?' };
    if !use_hash_prefix {
        url.push(sep);
        url.push_str("videoID=");
        url.push_str(&url_encode(video_id));
        sep = '&';
    }
    // categories JSON array
    let mut cats: Vec<String> = categories
        .iter()
        .filter(|s| !s.trim().is_empty())
        .cloned()
        .collect();
    cats.sort();
    let cats_json = serde_json::to_string(&cats).unwrap_or_else(|_| "[]".to_owned());
    url.push(sep);
    url.push_str("categories=");
    url.push_str(&url_encode(&cats_json));
    url.push('&');
    url.push_str("actionTypes=%5B%22skip%22%2C%22poi%22%5D");
    Some(url)
}

pub fn sponsor_segments(
    video_id: &str,
    api_url: &str,
    categories: &[String],
) -> Vec<SponsorSegment> {
    if video_id.trim().is_empty() || categories.is_empty() {
        return Vec::new();
    }
    let base = if api_url.trim().is_empty() {
        DEFAULT_SPONSOR_API
    } else {
        api_url.trim()
    };
    let uses_hash_prefix = base.trim_end_matches('/').ends_with("/skipSegments");
    let Some(url) = sponsor_url(base, video_id, categories, uses_hash_prefix) else {
        return Vec::new();
    };

    let raw = match http::get_with_headers(&url, &[("User-Agent", SPONSOR_UA)]) {
        Some(v) => v,
        None => return Vec::new(),
    };
    if raw.is_empty() {
        // 404 mapped to empty string by our http helper
        return Vec::new();
    }
    let mut segments = parse_sponsor_segments(&raw, video_id);
    // filter again client-side
    let allowed: HashSet<String> = categories.iter().cloned().collect();
    segments.retain(|s| allowed.contains(&s.category));
    segments.sort_by_key(|s| s.start_ms);
    segments
}

pub fn parse_sponsor_segments(body: &str, video_id: &str) -> Vec<SponsorSegment> {
    let root: Value = match serde_json::from_str(body) {
        Ok(v) => v,
        Err(_) => return Vec::new(),
    };
    let mut out = Vec::new();

    fn add_from_array(arr: &[Value], video_id: &str, out: &mut Vec<SponsorSegment>) {
        for item in arr {
            let Some(obj) = item.as_object() else {
                continue;
            };
            if let Some(nested) = obj.get("segments").and_then(Value::as_array) {
                if !video_id.is_empty() {
                    let group_video_id = obj.get("videoID").and_then(Value::as_str).unwrap_or("");
                    if !group_video_id.is_empty() && group_video_id != video_id {
                        continue;
                    }
                }
                add_from_array(nested, video_id, out);
            } else {
                if let Some(seg) = parse_sponsor_segment(item, video_id) {
                    out.push(seg);
                }
            }
        }
    }

    match &root {
        Value::Array(arr) => add_from_array(arr, video_id, &mut out),
        Value::Object(obj) => {
            if let Some(nested) = obj.get("segments").and_then(Value::as_array) {
                if video_id.is_empty()
                    || obj
                        .get("videoID")
                        .and_then(Value::as_str)
                        .map(|v| v.is_empty() || v == video_id)
                        .unwrap_or(true)
                {
                    add_from_array(nested, video_id, &mut out);
                }
            } else if let Some(seg) = parse_sponsor_segment(&root, video_id) {
                out.push(seg);
            }
        }
        _ => {}
    }
    out.sort_by_key(|s| s.start_ms);
    out
}

fn parse_sponsor_segment(item: &Value, video_id: &str) -> Option<SponsorSegment> {
    let obj = item.as_object()?;
    if !video_id.is_empty() {
        let item_video_id = obj.get("videoID").and_then(Value::as_str).unwrap_or("");
        if !item_video_id.is_empty() && item_video_id != video_id {
            return None;
        }
    }
    let action_type = obj
        .get("actionType")
        .and_then(Value::as_str)
        .unwrap_or("skip");
    if action_type != "skip" && action_type != "poi" {
        return None;
    }
    let range = obj.get("segment").and_then(Value::as_array)?;
    if range.len() < 2 {
        return None;
    }
    let start = range[0].as_f64()?;
    let end = range[1].as_f64()?;
    if !start.is_finite() || !end.is_finite() || end <= start || start < 0.0 {
        return None;
    }
    Some(SponsorSegment {
        start_ms: (start * 1000.0) as u64,
        end_ms: (end * 1000.0) as u64,
        category: obj
            .get("category")
            .and_then(Value::as_str)
            .unwrap_or("sponsor")
            .to_owned(),
        uuid: obj
            .get("UUID")
            .and_then(Value::as_str)
            .unwrap_or("")
            .to_owned(),
        action_type: action_type.to_owned(),
    })
}

#[derive(Clone, Debug)]
pub struct SponsorSkipTarget {
    pub segment: SponsorSegment,
    pub keys: Vec<String>,
}

pub fn find_skip_target(
    segments: &[SponsorSegment],
    position_ms: u64,
    tolerance_ms: u64,
    skipped: &HashSet<String>,
    ignore_tolerance: bool,
) -> Option<SponsorSkipTarget> {
    let mut candidates: Vec<&SponsorSegment> = segments
        .iter()
        .filter(|s| s.action_type == "skip")
        .filter(|s| position_ms >= s.start_ms && position_ms < s.end_ms)
        .filter(|s| !skipped.contains(&s.uuid))
        .collect();
    candidates.sort_by_key(|s| s.start_ms);
    let segment = (*candidates.first()?).clone();

    if !ignore_tolerance && position_ms.saturating_sub(segment.start_ms) >= tolerance_ms {
        return None;
    }

    let mut keys: Vec<String> = vec![segment.uuid.clone()];
    let mut key_set: HashSet<String> = keys.iter().cloned().collect();
    let mut end_ms = segment.end_ms;
    loop {
        let next = segments
            .iter()
            .filter(|candidate| {
                candidate.action_type == "skip"
                    && !key_set.contains(&candidate.uuid)
                    && candidate.start_ms <= end_ms
                    && candidate.end_ms > end_ms
            })
            .min_by_key(|s| s.start_ms)
            .cloned();
        let Some(next) = next else {
            break;
        };
        key_set.insert(next.uuid.clone());
        keys.push(next.uuid.clone());
        end_ms = next.end_ms;
    }

    Some(SponsorSkipTarget { segment, keys })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn sponsor_hash_prefix_uses_sha256_first_4_hex() {
        // Parity với SponsorBlockDataSource.hashPrefix (Kotlin).
        assert_eq!(sponsor_hash_prefix("dQw4w9WgXcQ"), "5f6b");
        assert_eq!(sponsor_hash_prefix("jNQXAC9IVRw"), "6745");
    }

    #[test]
    fn parse_relative_time_vi_and_en() {
        let now = 1_700_000_000_000i64;
        assert_eq!(parse_relative_time("vừa xong", now), now);
        assert_eq!(
            parse_relative_time("2 ngày trước", now),
            now - 2 * 86_400_000
        );
        assert_eq!(parse_relative_time("3 hours ago", now), now - 3 * 3_600_000);
    }

    #[test]
    fn parse_atom_feed_extracts_and_dedupes() {
        let xml = r#"<?xml version="1.0" encoding="UTF-8"?>
<feed xmlns:yt="http://www.youtube.com/xml/schemas/2015" xmlns:media="http://search.yahoo.com/mrss/">
  <entry>
    <yt:videoId>abc12345678</yt:videoId>
    <title>First</title>
    <published>2024-05-01T12:34:56+00:00</published>
    <media:group>
      <media:thumbnail url="//i.ytimg.com/vi/abc12345678/hqdefault.jpg"/>
      <media:community><media:statistics views="12345"/></media:community>
    </media:group>
  </entry>
  <entry>
    <yt:videoId>def12345678</yt:videoId>
    <title>Second</title>
    <published>2024-05-02T12:34:56Z</published>
    <media:group>
      <media:thumbnail url="https://i.ytimg.com/vi/def12345678/hqdefault.jpg"/>
      <media:community><media:statistics views="2000"/></media:community>
    </media:group>
  </entry>
  <entry>
    <yt:videoId>abc12345678</yt:videoId>
    <title>Dup</title>
    <published>2024-05-03T12:34:56Z</published>
  </entry>
</feed>"#;
        let videos = parse_atom_feed(xml, 0);
        assert_eq!(videos.len(), 2);
        assert_eq!(videos[0].id, "def12345678"); // newest first
        assert_eq!(videos[1].id, "abc12345678");
        assert!(videos[1].thumbnail_url.starts_with("https://"));
        assert_eq!(videos[1].view_count, "12,3 N");
    }

    #[test]
    fn parse_sponsor_segments_supports_shapes_and_filters_video() {
        let flat = r#"[{"segment":[1.0,2.0],"category":"sponsor","UUID":"a","actionType":"skip","videoID":"vid1"}]"#;
        let segs = parse_sponsor_segments(flat, "vid1");
        assert_eq!(segs.len(), 1);
        assert_eq!(segs[0].start_ms, 1000);

        let wrapped = r#"[{"videoID":"other","segments":[{"segment":[1.0,2.0],"category":"sponsor","UUID":"x","actionType":"skip"}]},{"videoID":"vid2","segments":[{"segment":[3.0,4.0],"category":"selfpromo","UUID":"y","actionType":"skip"}]}]"#;
        let segs2 = parse_sponsor_segments(wrapped, "vid2");
        assert_eq!(segs2.len(), 1);
        assert_eq!(segs2[0].category, "selfpromo");

        let single = r#"{"segments":[{"segment":[5.0,6.0],"category":"sponsor","UUID":"z","actionType":"poi","videoID":"vid3"}]}"#;
        let segs3 = parse_sponsor_segments(single, "vid3");
        assert_eq!(segs3.len(), 1);
        assert_eq!(segs3[0].action_type, "poi");
    }

    #[test]
    fn find_skip_target_merges_contiguous_segments() {
        let segments = vec![
            SponsorSegment {
                start_ms: 10_000,
                end_ms: 20_000,
                category: "sponsor".into(),
                uuid: "a".into(),
                action_type: "skip".into(),
            },
            SponsorSegment {
                start_ms: 20_000,
                end_ms: 25_000,
                category: "outro".into(),
                uuid: "b".into(),
                action_type: "skip".into(),
            },
            SponsorSegment {
                start_ms: 30_000,
                end_ms: 35_000,
                category: "selfpromo".into(),
                uuid: "c".into(),
                action_type: "skip".into(),
            },
        ];
        let mut skipped = HashSet::new();
        let t = find_skip_target(&segments, 10_500, 2000, &skipped, false).unwrap();
        assert_eq!(t.segment.uuid, "a");
        assert_eq!(t.keys, vec!["a".to_string(), "b".to_string()]);

        skipped.insert("a".into());
        let t2 = find_skip_target(&segments, 20_100, 2000, &skipped, false);
        assert!(t2.is_some()); // b still skippable when inside
    }

    #[test]
    fn parse_mix_playlist_extracts_and_drops_anchor() {
        let json = r#"{
          "contents": {
            "twoColumnWatchNextResults": {
              "playlist": {
                "playlist": {
                  "playlistId": "RDabc",
                  "title": "Mix",
                  "contents": [
                    {"playlistPanelVideoRenderer": {"videoId":"abc12345678","title":{"simpleText":"A"},"lengthText":{"simpleText":"1:00"},"longBylineText":{"runs":[{"text":"Ch","navigationEndpoint":{"browseEndpoint":{"browseId":"UC1"}}}]}}},
                    {"playlistPanelVideoRenderer": {"videoId":"def12345678","title":{"simpleText":"B"},"lengthText":{"simpleText":"2:00"},"longBylineText":{"runs":[{"text":"Ch2","navigationEndpoint":{"browseEndpoint":{"browseId":"UC2"}}}]}}}
                  ]
                }
              }
            }
          }
        }"#;
        let p = parse_mix_playlist(json, "abc12345678", "RDabc12345678", false).unwrap();
        assert_eq!(p.id, "RDabc");
        assert_eq!(p.videos.len(), 1);
        assert_eq!(p.videos[0].id, "def12345678");
    }
}
