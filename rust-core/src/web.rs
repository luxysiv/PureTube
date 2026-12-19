use once_cell::sync::Lazy;
use serde_json::{json, Value};
use std::sync::Mutex;

use crate::http::{get_text, post_json, DESKTOP_USER_AGENT};
use crate::json::{
    array_key, best_thumbnail_url, first_object_named, obj, parse_count, str_key, text,
};
use crate::model::{
    HomeFeedPage, MixPlaylist, PlaylistItem, PlaylistPage, SearchItem, SearchPage, VideoItem,
};

const YT_URL: &str = "https://www.youtube.com/";
const YT_MUSIC_URL: &str = "https://music.youtube.com/";
const SEARCH_URL: &str = "https://www.youtube.com/youtubei/v1/search";
const BROWSE_URL: &str = "https://www.youtube.com/youtubei/v1/browse";
const SEARCH_PAGE_URL: &str = "https://www.youtube.com/results?search_query=";

#[derive(Clone, Debug)]
pub enum BrowseFeed {
    MusicCharts,
    Browse {
        browse_id: String,
        params: Option<String>,
    },
}

#[derive(Clone, Debug, Default)]
struct ClientConfig {
    api_key: String,
    client_version: String,
}

static WEB_CONFIG: Lazy<Mutex<Option<ClientConfig>>> = Lazy::new(|| Mutex::new(None));
static MUSIC_CONFIG: Lazy<Mutex<Option<ClientConfig>>> = Lazy::new(|| Mutex::new(None));

fn ensure_web_config() -> Option<ClientConfig> {
    {
        let guard = WEB_CONFIG.lock().ok()?;
        if let Some(cfg) = guard.as_ref() {
            if !cfg.api_key.is_empty() && !cfg.client_version.is_empty() {
                return Some(cfg.clone());
            }
        }
    }
    let html = get_text(YT_URL, DESKTOP_USER_AGENT)?;
    let cfg = extract_config(&html)?;
    let mut guard = WEB_CONFIG.lock().ok()?;
    *guard = Some(cfg.clone());
    Some(cfg)
}

fn ensure_music_config() -> Option<ClientConfig> {
    {
        let guard = MUSIC_CONFIG.lock().ok()?;
        if let Some(cfg) = guard.as_ref() {
            if !cfg.api_key.is_empty() && !cfg.client_version.is_empty() {
                return Some(cfg.clone());
            }
        }
    }
    let html = get_text(YT_MUSIC_URL, DESKTOP_USER_AGENT)?;
    let cfg = extract_config(&html)?;
    let mut guard = MUSIC_CONFIG.lock().ok()?;
    *guard = Some(cfg.clone());
    Some(cfg)
}

fn extract_config(html: &str) -> Option<ClientConfig> {
    let api_key = extract_quoted(html, "\"INNERTUBE_API_KEY\":\"")?;
    let client_version = extract_quoted(html, "\"INNERTUBE_CLIENT_VERSION\":\"")?;
    if api_key.is_empty() || client_version.is_empty() {
        return None;
    }
    Some(ClientConfig {
        api_key,
        client_version,
    })
}

fn extract_quoted(haystack: &str, needle: &str) -> Option<String> {
    let start = haystack.find(needle)? + needle.len();
    let rest = &haystack[start..];
    let end = rest.find('"')?;
    Some(rest[..end].to_owned())
}

fn web_context(version: &str) -> Value {
    json!({
        "context": {
            "client": {
                "clientName": "WEB",
                "clientVersion": version,
                "hl": "vi",
                "gl": "VN"
            }
        }
    })
}

fn music_context(version: &str) -> Value {
    json!({
        "context": {
            "client": {
                "clientName": "WEB_REMIX",
                "clientVersion": version,
                "hl": "vi",
                "gl": "VN"
            }
        }
    })
}

fn post_innertube(
    path: &str,
    key: &str,
    payload: &Value,
    client_header_id: &str,
    client_version: &str,
) -> Option<Value> {
    let url = format!(
        "https://www.youtube.com{}?key={}&prettyPrint=false",
        path, key
    );
    let body = post_json(
        &url,
        &payload.to_string(),
        DESKTOP_USER_AGENT,
        &[
            ("X-Youtube-Client-Name", client_header_id),
            ("X-Youtube-Client-Version", client_version),
        ],
        true,
    )?;
    let root: Value = serde_json::from_str(&body).ok()?;
    if root.get("error").is_some() {
        return None;
    }
    Some(root)
}

pub fn search_page(query: &str) -> Option<SearchPage> {
    let trimmed = query.trim();
    if trimmed.is_empty() {
        return Some(SearchPage::default());
    }
    inner_tube_search_root(trimmed)
        .map(|root| parse_search_page(&root))
        .or_else(|| scrape_search_root(trimmed).map(|root| parse_search_page(&root)))
}

pub fn search_page_continuation(token: &str) -> Option<SearchPage> {
    if token.trim().is_empty() {
        return None;
    }
    let cfg = ensure_web_config()?;
    let mut payload = web_context(&cfg.client_version);
    payload["continuation"] = Value::String(token.to_owned());
    let root = post_innertube(
        "/youtubei/v1/search",
        &cfg.api_key,
        &payload,
        "1",
        &cfg.client_version,
    )?;
    Some(parse_search_page(&root))
}

fn inner_tube_search_root(query: &str) -> Option<Value> {
    let cfg = ensure_web_config()?;
    let mut payload = web_context(&cfg.client_version);
    payload["query"] = Value::String(query.to_owned());
    post_innertube(
        "/youtubei/v1/search",
        &cfg.api_key,
        &payload,
        "1",
        &cfg.client_version,
    )
}

fn scrape_search_root(query: &str) -> Option<Value> {
    let encoded = url_encode_component(query);
    let url = format!("{}{}", SEARCH_PAGE_URL, encoded);
    let html = get_text(&url, DESKTOP_USER_AGENT)?;
    let json = extract_initial_data(&html)?;
    serde_json::from_str(&json).ok()
}

pub fn playlist_page(playlist_id: &str, continuation: Option<&str>) -> Option<PlaylistPage> {
    if playlist_id.trim().is_empty() && continuation.unwrap_or("").trim().is_empty() {
        return None;
    }
    let cfg = ensure_web_config()?;
    let mut payload = web_context(&cfg.client_version);
    if let Some(token) = continuation.filter(|s| !s.trim().is_empty()) {
        payload["continuation"] = Value::String(token.to_owned());
    } else {
        let browse_id = if playlist_id.starts_with("VL") {
            playlist_id.to_owned()
        } else {
            format!("VL{}", playlist_id)
        };
        payload["browseId"] = Value::String(browse_id);
    }
    let root = post_innertube(
        "/youtubei/v1/browse",
        &cfg.api_key,
        &payload,
        "1",
        &cfg.client_version,
    )?;
    Some(parse_playlist_page(&root))
}

pub fn category_page(feed: &BrowseFeed, continuation: Option<&str>) -> Option<HomeFeedPage> {
    match feed {
        BrowseFeed::MusicCharts => music_chart_page(continuation),
        BrowseFeed::Browse { browse_id, params } => {
            browse_category_page(browse_id, params.as_deref(), continuation)
        }
    }
}

pub fn category_videos(feed: &BrowseFeed) -> Option<Vec<VideoItem>> {
    Some(category_page(feed, None)?.videos)
}
fn browse_category_page(
    browse_id: &str,
    params: Option<&str>,
    continuation: Option<&str>,
) -> Option<HomeFeedPage> {
    if browse_id.trim().is_empty() && continuation.unwrap_or("").trim().is_empty() {
        return None;
    }
    let cfg = ensure_web_config()?;
    let root = if let Some(token) = continuation.filter(|s| !s.trim().is_empty()) {
        let mut payload = web_context(&cfg.client_version);
        payload["continuation"] = Value::String(token.to_owned());
        post_innertube(
            "/youtubei/v1/browse",
            &cfg.api_key,
            &payload,
            "1",
            &cfg.client_version,
        )?
    } else {
        let mut payload = web_context(&cfg.client_version);
        payload["browseId"] = Value::String(browse_id.to_owned());
        if let Some(params) = params.filter(|s| !s.trim().is_empty()) {
            payload["params"] = Value::String(params.to_owned());
        }
        post_innertube(
            "/youtubei/v1/browse",
            &cfg.api_key,
            &payload,
            "1",
            &cfg.client_version,
        )?
    };
    Some(parse_category_page(&root))
}

fn music_chart_page(continuation: Option<&str>) -> Option<HomeFeedPage> {
    let cfg = ensure_music_config()?;
    if let Some(token) = continuation.filter(|s| !s.trim().is_empty()) {
        let mut payload = music_context(&cfg.client_version);
        payload["continuation"] = Value::String(token.to_owned());
        let root = post_innertube(
            "/youtubei/v1/browse",
            &cfg.api_key,
            &payload,
            "67",
            &cfg.client_version,
        )?;
        return Some(parse_music_category_page(&root));
    }

    let mut charts_payload = music_context(&cfg.client_version);
    charts_payload["browseId"] = Value::String("FEmusic_charts".to_owned());
    let charts = post_innertube(
        "/youtubei/v1/browse",
        &cfg.api_key,
        &charts_payload,
        "67",
        &cfg.client_version,
    )?;
    let playlist_id = find_first_chart_playlist_id(&charts)?;
    let mut playlist_payload = music_context(&cfg.client_version);
    playlist_payload["browseId"] = Value::String(playlist_id);
    let playlist = post_innertube(
        "/youtubei/v1/browse",
        &cfg.api_key,
        &playlist_payload,
        "67",
        &cfg.client_version,
    )?;
    Some(parse_music_category_page(&playlist))
}

pub fn parse_search_page(root: &Value) -> SearchPage {
    SearchPage {
        items: collect_search_items(root),
        next_token: first_continuation_token(root),
    }
}

pub fn parse_playlist_page(root: &Value) -> PlaylistPage {
    let mut videos = Vec::new();
    fn scan(node: &Value, out: &mut Vec<VideoItem>) {
        match node {
            Value::Object(map) => {
                if let Some(lockup) = map.get("lockupViewModel") {
                    if let Some(video) = lockup_video_item(lockup, "YouTube") {
                        out.push(video);
                    }
                    return;
                }
                if let Some(renderer) = map
                    .get("playlistVideoRenderer")
                    .or_else(|| map.get("videoRenderer"))
                    .or_else(|| map.get("gridVideoRenderer"))
                {
                    if let Some(video) = renderer_video_item(renderer, "YouTube") {
                        out.push(video);
                    }
                    return;
                }
                for (_, child) in map {
                    scan(child, out);
                }
            }
            Value::Array(items) => {
                for child in items {
                    scan(child, out);
                }
            }
            _ => {}
        }
    }
    scan(root, &mut videos);
    PlaylistPage {
        videos: distinct_videos(videos),
        next_token: first_continuation_token(root),
    }
}

pub fn parse_category_page(root: &Value) -> HomeFeedPage {
    let videos = parse_browse_videos(root);
    let next_token = first_continuation_token(root);
    HomeFeedPage {
        has_more: !next_token.is_empty(),
        videos,
        next_token,
    }
}

pub fn parse_mix_playlist(root: &Value, seed: Option<&VideoItem>) -> Option<MixPlaylist> {
    let playlist = obj(Some(root), "contents")
        .and_then(|c| obj(Some(c), "twoColumnWatchNextResults"))
        .and_then(|c| obj(Some(c), "playlist"))
        .and_then(|c| obj(Some(c), "playlist"))?;

    let contents = array_key(Some(playlist), "contents");
    let mut items = Vec::new();
    for item in contents {
        if let Some(renderer) = obj(Some(item), "playlistPanelVideoRenderer") {
            if let Some(video) = playlist_panel_video_item(renderer) {
                items.push(video);
            }
        }
    }
    let distinct = distinct_videos(items);
    let anchor_id = seed.map(|s| s.id.as_str()).unwrap_or("");
    let anchor_index = if anchor_id.is_empty() {
        None
    } else {
        distinct.iter().position(|v| v.id == anchor_id)
    };
    let videos = match anchor_index {
        Some(index) => distinct.into_iter().skip(index + 1).collect::<Vec<_>>(),
        None => distinct,
    };

    Some(MixPlaylist {
        id: str_key(Some(playlist), "playlistId"),
        title: str_key(Some(playlist), "title"),
        has_more: !videos.is_empty(),
        videos,
    })
}
pub fn collect_search_items(root: &Value) -> Vec<SearchItem> {
    let mut items: Vec<SearchItem> = Vec::new();
    let mut seen: std::collections::HashSet<String> = std::collections::HashSet::new();

    fn add_video(
        items: &mut Vec<SearchItem>,
        seen: &mut std::collections::HashSet<String>,
        video: VideoItem,
    ) {
        if video.id.trim().is_empty() {
            return;
        }
        let key = format!("video:{}", video.id);
        if seen.insert(key) {
            items.push(SearchItem::Video(video));
        }
    }

    fn add_playlist(
        items: &mut Vec<SearchItem>,
        seen: &mut std::collections::HashSet<String>,
        playlist: PlaylistItem,
    ) {
        if playlist.id.trim().is_empty() {
            return;
        }
        let key = format!("playlist:{}", playlist.id);
        if seen.insert(key) {
            items.push(SearchItem::Playlist(playlist));
        }
    }

    fn scan(
        node: &Value,
        items: &mut Vec<SearchItem>,
        seen: &mut std::collections::HashSet<String>,
    ) {
        match node {
            Value::Object(map) => {
                if let Some(lockup) = map.get("lockupViewModel") {
                    if let Some(playlist) = playlist_lockup(lockup) {
                        add_playlist(items, seen, playlist);
                    } else if let Some(video) = lockup_video_item(lockup, "YouTube") {
                        add_video(items, seen, video);
                    }
                    return;
                }

                if let Some(renderer) = map
                    .get("playlistRenderer")
                    .or_else(|| map.get("gridPlaylistRenderer"))
                {
                    if let Some(playlist) = playlist_renderer_item(renderer) {
                        add_playlist(items, seen, playlist);
                    }
                    return;
                }

                if let Some(renderer) = map
                    .get("videoRenderer")
                    .or_else(|| map.get("videoWithContextRenderer"))
                    .or_else(|| map.get("gridVideoRenderer"))
                    .or_else(|| map.get("playlistVideoRenderer"))
                {
                    if let Some(video) = renderer_video_item(renderer, "YouTube") {
                        add_video(items, seen, video);
                    }
                    return;
                }

                for (_, child) in map {
                    scan(child, items, seen);
                }
            }
            Value::Array(arr) => {
                for child in arr {
                    scan(child, items, seen);
                }
            }
            _ => {}
        }
    }

    scan(root, &mut items, &mut seen);
    items
}

fn collect_videos(root: &Value) -> Vec<VideoItem> {
    let mut out = Vec::new();
    fn walk(node: &Value, out: &mut Vec<VideoItem>) {
        match node {
            Value::Object(map) => {
                if let Some(renderer) = map
                    .get("videoRenderer")
                    .or_else(|| map.get("videoWithContextRenderer"))
                    .or_else(|| map.get("gridVideoRenderer"))
                    .or_else(|| map.get("playlistVideoRenderer"))
                {
                    if let Some(video) = renderer_video_item(renderer, "YouTube") {
                        out.push(video);
                    }
                }
                for (_, child) in map {
                    walk(child, out);
                }
            }
            Value::Array(items) => {
                for child in items {
                    walk(child, out);
                }
            }
            _ => {}
        }
    }
    walk(root, &mut out);
    distinct_videos(out)
}

fn parse_browse_videos(root: &Value) -> Vec<VideoItem> {
    collect_videos(root)
}

fn distinct_videos(videos: Vec<VideoItem>) -> Vec<VideoItem> {
    let mut seen = std::collections::HashSet::new();
    let mut out = Vec::new();
    for video in videos {
        if video.id.trim().is_empty() {
            continue;
        }
        if seen.insert(video.id.clone()) {
            out.push(video);
        }
    }
    out
}

fn first_continuation_token(root: &Value) -> String {
    if let Some(item) = first_object_named(root, "continuationItemRenderer") {
        let token = obj(Some(item), "continuationEndpoint")
            .and_then(|v| obj(Some(v), "continuationCommand"))
            .map(|v| str_key(Some(v), "token"))
            .unwrap_or_default();
        if !token.trim().is_empty() {
            return token;
        }
    }
    first_object_named(root, "continuationCommand")
        .map(|v| str_key(Some(v), "token"))
        .unwrap_or_default()
}

fn extract_initial_data(html: &str) -> Option<String> {
    let marker = html.find("ytInitialData")?;
    let start = html[marker..].find('{')? + marker;
    let bytes = html.as_bytes();
    let mut depth = 0i32;
    let mut in_string = false;
    let mut escaped = false;
    let mut i = start;
    while i < bytes.len() {
        let c = bytes[i] as char;
        if escaped {
            escaped = false;
            i += 1;
            continue;
        }
        if c == '\\' {
            if in_string {
                escaped = true;
            }
            i += 1;
            continue;
        }
        if c == '"' {
            in_string = !in_string;
            i += 1;
            continue;
        }
        if in_string {
            i += 1;
            continue;
        }
        if c == '{' {
            depth += 1;
        } else if c == '}' {
            depth -= 1;
            if depth == 0 {
                return Some(html[start..=i].to_owned());
            }
        }
        i += 1;
    }
    None
}

fn url_encode_component(input: &str) -> String {
    let mut out = String::with_capacity(input.len());
    for b in input.bytes() {
        match b {
            b'A'..=b'Z' | b'a'..=b'z' | b'0'..=b'9' | b'-' | b'_' | b'.' | b'~' => {
                out.push(b as char)
            }
            b' ' => out.push_str("%20"),
            _ => out.push_str(&format!("%{:02X}", b)),
        }
    }
    out
}
fn channel_id_from_byline(byline: Option<&Value>) -> String {
    let runs = byline.and_then(|v| v.get("runs")).and_then(Value::as_array);
    let Some(runs) = runs else {
        return String::new();
    };
    for run in runs {
        let browse_id = obj(Some(run), "navigationEndpoint")
            .and_then(|v| obj(Some(v), "browseEndpoint"))
            .map(|v| str_key(Some(v), "browseId"))
            .unwrap_or_default();
        if !browse_id.is_empty() {
            return browse_id;
        }
    }
    String::new()
}

fn channel_title_from_byline(byline: Option<&Value>) -> String {
    text(byline)
        .filter(|s| !s.trim().is_empty())
        .unwrap_or_else(|| "YouTube".to_owned())
}

fn thumbnail_from_renderer(renderer: &Value) -> String {
    obj(Some(renderer), "thumbnail")
        .map(|v| best_thumbnail_url(Some(v)))
        .unwrap_or_default()
}

fn channel_avatar_from_renderer(renderer: &Value) -> String {
    let candidates = [
        obj(Some(renderer), "channelThumbnailSupportedRenderers")
            .and_then(|v| obj(Some(v), "channelThumbnailWithLinkRenderer"))
            .and_then(|v| obj(Some(v), "thumbnail")),
        obj(Some(renderer), "channelThumbnail"),
        obj(Some(renderer), "owner").and_then(|v| obj(Some(v), "thumbnail")),
        obj(Some(renderer), "videoOwnerRenderer").and_then(|v| obj(Some(v), "thumbnail")),
    ];
    for c in candidates.into_iter().flatten() {
        let url = best_thumbnail_url(Some(c));
        if !url.is_empty() {
            return url;
        }
    }
    String::new()
}

fn duration_from_renderer(renderer: &Value) -> String {
    if let Some(v) = obj(Some(renderer), "lengthText").and_then(|v| text(Some(v))) {
        if !v.trim().is_empty() {
            return v;
        }
    }
    let overlays = array_key(Some(renderer), "thumbnailOverlays");
    for overlay in overlays {
        let v = obj(Some(overlay), "thumbnailOverlayTimeStatusRenderer")
            .and_then(|r| obj(Some(r), "text"))
            .and_then(|v| text(Some(v)));
        if let Some(v) = v {
            if !v.trim().is_empty() {
                return v;
            }
        }
    }
    "--:--".to_owned()
}

fn view_count_from_renderer(renderer: &Value) -> String {
    obj(Some(renderer), "viewCountText")
        .and_then(|v| v.get("simpleText"))
        .and_then(Value::as_str)
        .filter(|s| !s.trim().is_empty())
        .map(|s| s.to_owned())
        .or_else(|| {
            obj(Some(renderer), "shortViewCountText")
                .and_then(|v| v.get("simpleText"))
                .and_then(Value::as_str)
                .map(|s| s.to_owned())
        })
        .unwrap_or_default()
}

fn published_time_from_renderer(renderer: &Value) -> String {
    obj(Some(renderer), "publishedTimeText")
        .and_then(|v| v.get("simpleText"))
        .and_then(Value::as_str)
        .unwrap_or("")
        .to_owned()
}

fn default_thumbnail(id: &str) -> String {
    format!("https://i.ytimg.com/vi/{}/hqdefault.jpg", id)
}

fn renderer_video_item(renderer: &Value, category: &str) -> Option<VideoItem> {
    let id = str_key(Some(renderer), "videoId");
    if id.trim().is_empty() {
        return None;
    }
    let byline = obj(Some(renderer), "ownerText")
        .or_else(|| obj(Some(renderer), "longBylineText"))
        .or_else(|| obj(Some(renderer), "shortBylineText"));
    let thumbnail_url = thumbnail_from_renderer(renderer);
    Some(VideoItem {
        id: id.clone(),
        title: obj(Some(renderer), "title")
            .and_then(|v| text(Some(v)))
            .unwrap_or_else(|| str_key(Some(renderer), "title"))
            .trim()
            .to_owned()
            .let_if_empty("Video YouTube"),
        channel_title: channel_title_from_byline(byline),
        channel_id: channel_id_from_byline(byline),
        description: obj(Some(renderer), "descriptionSnippet")
            .and_then(|v| text(Some(v)))
            .unwrap_or_default(),
        duration: duration_from_renderer(renderer),
        view_count: view_count_from_renderer(renderer),
        published_time: published_time_from_renderer(renderer),
        thumbnail_url: if thumbnail_url.is_empty() {
            default_thumbnail(&id)
        } else {
            thumbnail_url
        },
        category: category.to_owned(),
        channel_avatar_url: channel_avatar_from_renderer(renderer),
    })
}

fn playlist_panel_video_item(renderer: &Value) -> Option<VideoItem> {
    let id = str_key(Some(renderer), "videoId");
    if id.len() != 11 {
        return None;
    }
    let title = obj(Some(renderer), "title")
        .and_then(|v| text(Some(v)))
        .filter(|s| !s.trim().is_empty())?;
    let byline =
        obj(Some(renderer), "longBylineText").or_else(|| obj(Some(renderer), "shortBylineText"));
    let thumbnail_url = thumbnail_from_renderer(renderer);
    Some(VideoItem {
        id: id.clone(),
        title,
        channel_title: channel_title_from_byline(byline),
        channel_id: channel_id_from_byline(byline),
        description: String::new(),
        duration: duration_from_renderer(renderer),
        view_count: view_count_from_renderer(renderer),
        published_time: String::new(),
        thumbnail_url: if thumbnail_url.is_empty() {
            default_thumbnail(&id)
        } else {
            thumbnail_url
        },
        category: "YouTube".to_owned(),
        channel_avatar_url: String::new(),
    })
}

trait LetIfEmpty {
    fn let_if_empty(self, fallback: &str) -> String;
}
impl LetIfEmpty for String {
    fn let_if_empty(self, fallback: &str) -> String {
        if self.trim().is_empty() {
            fallback.to_owned()
        } else {
            self
        }
    }
}
fn lockup_video_item(lockup: &Value, category: &str) -> Option<VideoItem> {
    let id = str_key(Some(lockup), "contentId");
    if id.len() != 11 {
        return None;
    }
    let content_type = str_key(Some(lockup), "contentType");
    if !content_type.is_empty() && !content_type.contains("VIDEO") {
        return None;
    }

    let metadata =
        obj(Some(lockup), "metadata").and_then(|v| obj(Some(v), "lockupMetadataViewModel"))?;
    let title = obj(Some(metadata), "title").and_then(|v| text(Some(v)))?;

    let row_texts = lockup_metadata_rows(metadata);
    let channel_title = row_texts
        .first()
        .and_then(|r| r.first())
        .cloned()
        .unwrap_or_else(|| "YouTube".to_owned());
    let second_row = row_texts.get(1).cloned().unwrap_or_default();
    let view_count = second_row
        .iter()
        .find(|v| parse_count(Some(v.as_str())) > 0)
        .cloned()
        .unwrap_or_default();
    let published_time = second_row
        .iter()
        .find(|v| **v != view_count)
        .cloned()
        .unwrap_or_default();

    let avatar_model =
        obj(Some(metadata), "image").and_then(|v| obj(Some(v), "decoratedAvatarViewModel"));
    let channel_id = avatar_model
        .and_then(|v| obj(Some(v), "rendererContext"))
        .and_then(|v| obj(Some(v), "commandContext"))
        .and_then(|v| obj(Some(v), "onTap"))
        .and_then(|v| obj(Some(v), "innertubeCommand"))
        .and_then(|v| obj(Some(v), "browseEndpoint"))
        .map(|v| str_key(Some(v), "browseId"))
        .unwrap_or_default();

    let mut channel_avatar_url = String::new();
    let avatar_candidates = [
        avatar_model
            .and_then(|v| obj(Some(v), "avatar"))
            .and_then(|v| obj(Some(v), "avatarViewModel"))
            .and_then(|v| obj(Some(v), "image")),
        avatar_model
            .and_then(|v| obj(Some(v), "avatar"))
            .and_then(|v| obj(Some(v), "avatarViewModel")),
        obj(Some(metadata), "image"),
    ];
    for cand in avatar_candidates.into_iter().flatten() {
        let url = best_thumbnail_url(Some(cand));
        if !url.is_empty() {
            channel_avatar_url = url;
            break;
        }
    }

    let thumbnail_view_model =
        obj(Some(lockup), "contentImage").and_then(|v| obj(Some(v), "thumbnailViewModel"));
    let thumbnail_url = thumbnail_view_model
        .and_then(|v| obj(Some(v), "image"))
        .map(|v| best_thumbnail_url(Some(v)))
        .unwrap_or_default();

    let mut duration = "--:--".to_owned();
    if let Some(overlays) = thumbnail_view_model
        .and_then(|v| v.get("overlays"))
        .and_then(Value::as_array)
    {
        'outer: for overlay in overlays {
            let badges = obj(Some(overlay), "thumbnailBottomOverlayViewModel")
                .and_then(|v| v.get("badges"))
                .and_then(Value::as_array);
            let Some(badges) = badges else { continue };
            for badge in badges {
                let text = obj(Some(badge), "thumbnailBadgeViewModel")
                    .map(|v| str_key(Some(v), "text"))
                    .unwrap_or_default();
                if is_duration_text(&text) {
                    duration = text;
                    break 'outer;
                }
            }
        }
    }

    Some(VideoItem {
        id: id.clone(),
        title,
        channel_title,
        channel_id,
        description: String::new(),
        duration,
        view_count,
        published_time,
        thumbnail_url: if thumbnail_url.is_empty() {
            default_thumbnail(&id)
        } else {
            thumbnail_url
        },
        category: category.to_owned(),
        channel_avatar_url,
    })
}

fn is_duration_text(text: &str) -> bool {
    let parts: Vec<&str> = text.trim().split(':').collect();
    if !(parts.len() == 2 || parts.len() == 3) {
        return false;
    }
    parts.iter().enumerate().all(|(i, p)| {
        if p.is_empty() || !p.chars().all(|c| c.is_ascii_digit()) {
            return false;
        }
        if i == 0 {
            p.len() <= 2
        } else {
            p.len() == 2
        }
    })
}
fn lockup_metadata_rows(metadata: &Value) -> Vec<Vec<String>> {
    let rows = obj(Some(metadata), "metadata")
        .and_then(|v| obj(Some(v), "contentMetadataViewModel"))
        .and_then(|v| v.get("metadataRows"))
        .and_then(Value::as_array);
    let Some(rows) = rows else { return Vec::new() };
    let mut result = Vec::new();
    for row in rows {
        let parts = row.get("metadataParts").and_then(Value::as_array);
        let Some(parts) = parts else { continue };
        let mut values = Vec::new();
        for part in parts {
            let value = obj(Some(part), "text")
                .map(|v| str_key(Some(v), "content"))
                .unwrap_or_default();
            if !value.trim().is_empty() {
                values.push(value);
            }
        }
        if !values.is_empty() {
            result.push(values);
        }
    }
    result
}

fn playlist_lockup(lockup: &Value) -> Option<PlaylistItem> {
    let content_type = str_key(Some(lockup), "contentType");
    if !content_type.is_empty() && !content_type.contains("PLAYLIST") {
        return None;
    }

    let metadata =
        obj(Some(lockup), "metadata").and_then(|v| obj(Some(v), "lockupMetadataViewModel"))?;
    let title = obj(Some(metadata), "title")
        .and_then(|v| text(Some(v)))
        .filter(|s| !s.trim().is_empty())?;

    let watch_endpoint = obj(Some(lockup), "rendererContext")
        .and_then(|v| obj(Some(v), "commandContext"))
        .and_then(|v| obj(Some(v), "onTap"))
        .and_then(|v| obj(Some(v), "innertubeCommand"))
        .and_then(|v| obj(Some(v), "watchEndpoint"));

    let mut id = str_key(Some(lockup), "contentId");
    if id.is_empty() {
        id = watch_endpoint
            .map(|v| str_key(Some(v), "playlistId"))
            .unwrap_or_default();
    }
    if id.is_empty() {
        return None;
    }

    let content_image = obj(Some(lockup), "contentImage");
    let collection_thumbnail =
        content_image.and_then(|v| obj(Some(v), "collectionThumbnailViewModel"));
    if content_type.is_empty()
        && collection_thumbnail.is_none()
        && !id.starts_with("PL")
        && !id.starts_with("RD")
        && !id.starts_with("OL")
        && !id.starts_with("VL")
    {
        return None;
    }
    let thumbnail_view_model = collection_thumbnail
        .and_then(|v| obj(Some(v), "primaryThumbnail"))
        .and_then(|v| obj(Some(v), "thumbnailViewModel"))
        .or_else(|| content_image.and_then(|v| obj(Some(v), "thumbnailViewModel")));
    let thumbnail_url = thumbnail_view_model
        .and_then(|v| obj(Some(v), "image"))
        .map(|v| best_thumbnail_url(Some(v)))
        .unwrap_or_default();

    let mut first_video_id = watch_endpoint
        .map(|v| str_key(Some(v), "videoId"))
        .unwrap_or_default();
    if first_video_id.is_empty() {
        first_video_id = first_object_named(lockup, "watchEndpoint")
            .map(|v| str_key(Some(v), "videoId"))
            .unwrap_or_default();
    }

    let row_texts = lockup_metadata_rows(metadata);
    let parts: Vec<String> = row_texts.iter().flatten().cloned().collect();
    let mut video_count = playlist_badge_text(thumbnail_view_model)
        .and_then(|t| parse_playlist_video_count(&t))
        .unwrap_or(0);
    if video_count <= 0 {
        for text in &parts {
            let c = parse_playlist_video_count(text).unwrap_or(0);
            if c > 0 {
                video_count = c;
                break;
            }
        }
    }
    let channel_title = row_texts
        .first()
        .and_then(|row| {
            row.iter()
                .find(|v| parse_playlist_video_count(v).unwrap_or(0) == 0 && !is_playlist_label(v))
        })
        .cloned()
        .unwrap_or_default();
    let preview_titles: Vec<String> = row_texts
        .iter()
        .skip(1)
        .flat_map(|row| row.iter())
        .filter(|v| parse_playlist_video_count(v).unwrap_or(0) == 0)
        .map(|v| v.split(" · ").next().unwrap_or(v).trim().to_owned())
        .filter(|v| !v.is_empty())
        .collect();

    Some(PlaylistItem {
        id: id.clone(),
        title,
        channel_title,
        channel_id: String::new(),
        video_count,
        thumbnail_url: if thumbnail_url.is_empty() {
            if first_video_id.len() == 11 {
                default_thumbnail(&first_video_id)
            } else {
                String::new()
            }
        } else {
            thumbnail_url
        },
        first_video_id,
        first_video_title: preview_titles.first().cloned().unwrap_or_default(),
        preview_titles,
    })
}

fn playlist_renderer_item(renderer: &Value) -> Option<PlaylistItem> {
    let watch_endpoint =
        obj(Some(renderer), "navigationEndpoint").and_then(|v| obj(Some(v), "watchEndpoint"));
    let mut id = str_key(Some(renderer), "playlistId");
    if id.is_empty() {
        id = watch_endpoint
            .map(|v| str_key(Some(v), "playlistId"))
            .unwrap_or_default();
    }
    if id.is_empty() {
        return None;
    }
    let title = obj(Some(renderer), "title")
        .and_then(|v| text(Some(v)))
        .filter(|s| !s.trim().is_empty())?;
    let byline = obj(Some(renderer), "ownerText")
        .or_else(|| obj(Some(renderer), "longBylineText"))
        .or_else(|| obj(Some(renderer), "shortBylineText"));
    let first_video_id = watch_endpoint
        .map(|v| str_key(Some(v), "videoId"))
        .unwrap_or_default();
    let mut previews: Vec<String> = Vec::new();
    if let Some(videos) = renderer.get("videos").and_then(Value::as_array) {
        for v in videos {
            let t = obj(Some(v), "childVideoRenderer")
                .and_then(|r| obj(Some(r), "title"))
                .and_then(|v| text(Some(v)));
            if let Some(t) = t.filter(|s| !s.trim().is_empty()) {
                previews.push(t);
            }
        }
    }
    let count_text = obj(Some(renderer), "videoCountText")
        .and_then(|v| text(Some(v)))
        .or_else(|| obj(Some(renderer), "videoCountShortText").and_then(|v| text(Some(v))));
    let mut video_count = count_text
        .as_deref()
        .and_then(parse_playlist_video_count)
        .unwrap_or(0);
    if video_count <= 0 {
        video_count = renderer
            .get("videoCount")
            .and_then(Value::as_i64)
            .unwrap_or(0) as i32;
    }
    let thumbnail_url = thumbnail_from_renderer(renderer);
    Some(PlaylistItem {
        id: id.clone(),
        title,
        channel_title: channel_title_from_byline(byline),
        channel_id: channel_id_from_byline(byline),
        video_count,
        thumbnail_url: if thumbnail_url.is_empty() {
            if first_video_id.len() == 11 {
                default_thumbnail(&first_video_id)
            } else {
                String::new()
            }
        } else {
            thumbnail_url
        },
        first_video_id,
        first_video_title: previews.first().cloned().unwrap_or_default(),
        preview_titles: previews,
    })
}

fn playlist_badge_text(thumbnail_view_model: Option<&Value>) -> Option<String> {
    let overlays = thumbnail_view_model?.get("overlays")?.as_array()?;
    for overlay in overlays {
        let badges = obj(Some(overlay), "thumbnailOverlayBadgeViewModel")
            .and_then(|v| v.get("thumbnailBadges"))
            .and_then(Value::as_array);
        let Some(badges) = badges else { continue };
        for badge in badges {
            let text = obj(Some(badge), "thumbnailBadgeViewModel")
                .map(|v| str_key(Some(v), "text"))
                .unwrap_or_default();
            if parse_playlist_video_count(&text).unwrap_or(0) > 0 {
                return Some(text);
            }
        }
    }
    None
}

fn parse_playlist_video_count(text: &str) -> Option<i32> {
    let raw = text.trim();
    if raw.is_empty() || !raw.to_lowercase().contains("video") {
        return None;
    }
    let count = parse_count(Some(raw)) as i32;
    Some(count)
}

fn is_playlist_label(text: &str) -> bool {
    let t = text.trim().to_lowercase();
    t == "danh sách phát" || t == "playlist"
}
fn find_first_chart_playlist_id(root: &Value) -> Option<String> {
    fn scan(node: &Value) -> Option<String> {
        match node {
            Value::Object(map) => {
                if let Some(item) = map.get("musicTwoRowItemRenderer") {
                    let title = obj(Some(item), "title")
                        .and_then(|v| text(Some(v)))
                        .unwrap_or_default();
                    let browse_id = obj(Some(item), "navigationEndpoint")
                        .and_then(|v| obj(Some(v), "browseEndpoint"))
                        .map(|v| str_key(Some(v), "browseId"))
                        .unwrap_or_default();
                    if !title.trim().is_empty() && browse_id.starts_with("VL") {
                        return Some(browse_id);
                    }
                }
                for (_, child) in map {
                    if let Some(found) = scan(child) {
                        return Some(found);
                    }
                }
                None
            }
            Value::Array(items) => {
                for child in items {
                    if let Some(found) = scan(child) {
                        return Some(found);
                    }
                }
                None
            }
            _ => None,
        }
    }
    scan(root)
}

fn parse_music_category_page(root: &Value) -> HomeFeedPage {
    let videos = parse_music_chart(root);
    let next_token = first_continuation_token(root);
    HomeFeedPage {
        has_more: !next_token.is_empty(),
        videos,
        next_token,
    }
}

fn parse_music_chart(root: &Value) -> Vec<VideoItem> {
    let mut out = Vec::new();
    fn scan(node: &Value, out: &mut Vec<VideoItem>) {
        match node {
            Value::Object(map) => {
                if let Some(renderer) = map.get("musicResponsiveListItemRenderer") {
                    if let Some(video) = music_video_item(renderer) {
                        out.push(video);
                    }
                }
                for (_, child) in map {
                    scan(child, out);
                }
            }
            Value::Array(items) => {
                for child in items {
                    scan(child, out);
                }
            }
            _ => {}
        }
    }
    scan(root, &mut out);
    distinct_videos(out)
}

fn music_video_item(renderer: &Value) -> Option<VideoItem> {
    let id = obj(Some(renderer), "overlay")
        .and_then(|v| obj(Some(v), "musicItemThumbnailOverlayRenderer"))
        .and_then(|v| obj(Some(v), "content"))
        .and_then(|v| obj(Some(v), "musicPlayButtonRenderer"))
        .and_then(|v| obj(Some(v), "playNavigationEndpoint"))
        .and_then(|v| obj(Some(v), "watchEndpoint"))
        .map(|v| str_key(Some(v), "videoId"))
        .unwrap_or_default();
    if id.len() != 11 {
        return None;
    }
    let title = flex_column_text(renderer, 0)?;
    let channel = flex_column_text(renderer, 1).unwrap_or_else(|| "YouTube".to_owned());
    let duration = renderer
        .get("fixedColumns")
        .and_then(Value::as_array)
        .and_then(|cols| cols.first())
        .and_then(|col| obj(Some(col), "musicResponsiveListItemFixedColumnRenderer"))
        .and_then(|r| obj(Some(r), "text"))
        .and_then(|v| text(Some(v)))
        .filter(|s| !s.trim().is_empty())
        .unwrap_or_else(|| "--:--".to_owned());
    let thumbnail_url = obj(Some(renderer), "thumbnail")
        .and_then(|v| obj(Some(v), "musicThumbnailRenderer"))
        .and_then(|v| obj(Some(v), "thumbnail"))
        .map(|v| best_thumbnail_url(Some(v)))
        .unwrap_or_default();
    Some(VideoItem {
        id: id.clone(),
        title,
        channel_title: channel,
        channel_id: String::new(),
        description: String::new(),
        duration,
        view_count: String::new(),
        published_time: String::new(),
        thumbnail_url: if thumbnail_url.is_empty() {
            default_thumbnail(&id)
        } else {
            thumbnail_url
        },
        category: "Âm nhạc".to_owned(),
        channel_avatar_url: String::new(),
    })
}

fn flex_column_text(renderer: &Value, index: usize) -> Option<String> {
    renderer
        .get("flexColumns")
        .and_then(Value::as_array)
        .and_then(|cols| cols.get(index))
        .and_then(|col| obj(Some(col), "musicResponsiveListItemFlexColumnRenderer"))
        .and_then(|r| obj(Some(r), "text"))
        .and_then(|v| text(Some(v)))
        .filter(|s| !s.trim().is_empty())
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    #[test]
    fn parse_search_page_collects_video_and_playlist_in_order() {
        let root = json!({
            "contents": {
                "twoColumnSearchResultsRenderer": {
                    "primaryContents": {
                        "sectionListRenderer": {
                            "contents": [{
                                "itemSectionRenderer": {
                                    "contents": [
                                        {
                                            "videoRenderer": {
                                                "videoId": "abc123def45",
                                                "title": {"runs": [{"text": "Video One"}]},
                                                "ownerText": {"runs": [{"text": "Chan A", "navigationEndpoint": {"browseEndpoint": {"browseId": "UC123"}}}]},
                                                "lengthText": {"simpleText": "4:05"},
                                                "viewCountText": {"simpleText": "1.234 lượt xem"},
                                                "publishedTimeText": {"simpleText": "2 ngày trước"},
                                                "thumbnail": {"thumbnails": [{"url": "https://i.ytimg.com/vi/abc123def45/hqdefault.jpg", "width": 480, "height": 360}]}
                                            }
                                        },
                                        {
                                            "lockupViewModel": {
                                                "contentType": "LOCKUP_CONTENT_TYPE_PLAYLIST",
                                                "contentId": "PLTEST123",
                                                "metadata": {
                                                    "lockupMetadataViewModel": {
                                                        "title": {"content": "My Playlist"},
                                                        "metadata": {
                                                            "contentMetadataViewModel": {
                                                                "metadataRows": [
                                                                    {"metadataParts": [{"text": {"content": "Channel P"}}]},
                                                                    {"metadataParts": [{"text": {"content": "12 video"}}]}
                                                                ]
                                                            }
                                                        }
                                                    }
                                                },
                                                "contentImage": {
                                                    "collectionThumbnailViewModel": {
                                                        "primaryThumbnail": {
                                                            "thumbnailViewModel": {
                                                                "image": {"sources": [{"url": "https://i.ytimg.com/vi/zzz/hqdefault.jpg", "width": 480, "height": 360}]},
                                                                "overlays": [{"thumbnailOverlayBadgeViewModel": {"thumbnailBadges": [{"thumbnailBadgeViewModel": {"text": "12 video"}}]}}]
                                                            }
                                                        }
                                                    }
                                                },
                                                "rendererContext": {"commandContext": {"onTap": {"innertubeCommand": {"watchEndpoint": {"playlistId": "PLTEST123", "videoId": "vid11111111"}}}}}
                                            }
                                        }
                                    ]
                                }
                            }]
                        }
                    }
                }
            },
            "onResponseReceivedCommands": [{
                "appendContinuationItemsAction": {
                    "continuationItems": [{
                        "continuationItemRenderer": {
                            "continuationEndpoint": {
                                "continuationCommand": {"token": "TOKEN_NEXT"}
                            }
                        }
                    }]
                }
            }]
        });

        let page = parse_search_page(&root);
        assert_eq!(page.items.len(), 2);
        assert_eq!(page.next_token, "TOKEN_NEXT");
        match &page.items[0] {
            SearchItem::Video(v) => {
                assert_eq!(v.id, "abc123def45");
                assert_eq!(v.title, "Video One");
                assert_eq!(v.channel_title, "Chan A");
                assert_eq!(v.channel_id, "UC123");
                assert_eq!(v.duration, "4:05");
                assert_eq!(v.view_count, "1.234 lượt xem");
                assert_eq!(v.published_time, "2 ngày trước");
                assert!(v.thumbnail_url.contains("abc123def45"));
            }
            _ => panic!("expected video first"),
        }
        match &page.items[1] {
            SearchItem::Playlist(p) => {
                assert_eq!(p.id, "PLTEST123");
                assert_eq!(p.title, "My Playlist");
                assert_eq!(p.channel_title, "Channel P");
                assert_eq!(p.video_count, 12);
                assert_eq!(p.first_video_id, "vid11111111");
            }
            _ => panic!("expected playlist second"),
        }
    }

    #[test]
    fn parse_playlist_page_extracts_lockup_videos_and_token() {
        let root = json!({
            "contents": [{
                "lockupViewModel": {
                    "contentType": "LOCKUP_CONTENT_TYPE_VIDEO",
                    "contentId": "vid22222222",
                    "metadata": {
                        "lockupMetadataViewModel": {
                            "title": {"content": "Playlist Video"},
                            "metadata": {
                                "contentMetadataViewModel": {
                                    "metadataRows": [
                                        {"metadataParts": [{"text": {"content": "Owner"}}]},
                                        {"metadataParts": [{"text": {"content": "100 lượt xem"}}, {"text": {"content": "1 giờ trước"}}]}
                                    ]
                                }
                            },
                            "image": {"decoratedAvatarViewModel": {"avatar": {"avatarViewModel": {"image": {"sources":[{"url":"https://yt3.ggpht.com/a=s88", "width":88,"height":88}]}}}, "rendererContext": {"commandContext": {"onTap": {"innertubeCommand": {"browseEndpoint": {"browseId": "UCOWNER"}}}}}}}
                        }
                    },
                    "contentImage": {"thumbnailViewModel": {"image": {"sources":[{"url":"https://i.ytimg.com/vi/vid22222222/hqdefault.jpg","width":480,"height":360}]}, "overlays":[{"thumbnailBottomOverlayViewModel":{"badges":[{"thumbnailBadgeViewModel":{"text":"10:01"}}]}}]}}
                }
            }],
            "continuationCommand": {"token": "PL_CONT"}
        });
        let page = parse_playlist_page(&root);
        assert_eq!(page.next_token, "PL_CONT");
        assert_eq!(page.videos.len(), 1);
        let v = &page.videos[0];
        assert_eq!(v.id, "vid22222222");
        assert_eq!(v.title, "Playlist Video");
        assert_eq!(v.channel_title, "Owner");
        assert_eq!(v.channel_id, "UCOWNER");
        assert_eq!(v.duration, "10:01");
        assert_eq!(v.view_count, "100 lượt xem");
        assert_eq!(v.published_time, "1 giờ trước");
    }

    #[test]
    fn parse_category_page_sets_next_token_and_has_more() {
        let root = json!({
            "contents": [{
                "videoRenderer": {
                    "videoId": "catvid12345",
                    "title": {"runs":[{"text":"Cat Video"}]},
                    "ownerText": {"runs":[{"text":"Channel C"}]},
                    "lengthText": {"simpleText":"1:00"},
                    "thumbnail": {"thumbnails":[{"url":"https://i.ytimg.com/vi/catvid12345/hqdefault.jpg","width":480,"height":360}]}
                }
            }],
            "onResponseReceivedActions":[{"appendContinuationItemsAction":{"continuationItems":[{"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"CAT_NEXT"}}}}]}}]
        });
        let page = parse_category_page(&root);
        assert_eq!(page.videos.len(), 1);
        assert_eq!(page.videos[0].category, "YouTube");
        assert!(page.has_more);
        assert_eq!(page.next_token, "CAT_NEXT");
    }

    #[test]
    fn parse_mix_playlist_skips_anchor() {
        let root = json!({
            "contents": {
                "twoColumnWatchNextResults": {
                    "playlist": {
                        "playlist": {
                            "playlistId": "RDMIX",
                            "title": "Mix",
                            "contents": [
                                {"playlistPanelVideoRenderer": {"videoId":"aaaaaaaaaaa","title":{"runs":[{"text":"A"}]},"longBylineText":{"runs":[{"text":"CA"}]},"lengthText":{"simpleText":"1:00"}}},
                                {"playlistPanelVideoRenderer": {"videoId":"bbbbbbbbbbb","title":{"runs":[{"text":"B"}]},"longBylineText":{"runs":[{"text":"CB"}]},"lengthText":{"simpleText":"2:00"}}}
                            ]
                        }
                    }
                }
            }
        });
        let seed = VideoItem::new("aaaaaaaaaaa".into(), "A".into(), "CA".into());
        let mix = parse_mix_playlist(&root, Some(&seed)).unwrap();
        assert_eq!(mix.id, "RDMIX");
        assert_eq!(mix.videos.len(), 1);
        assert_eq!(mix.videos[0].id, "bbbbbbbbbbb");
        assert!(mix.has_more);
    }

    #[test]
    fn parse_music_chart_reads_responsive_items() {
        let root = json!({
            "contents": [{
                "musicResponsiveListItemRenderer": {
                    "overlay": {"musicItemThumbnailOverlayRenderer": {"content": {"musicPlayButtonRenderer": {"playNavigationEndpoint": {"watchEndpoint": {"videoId":"song1234567"}}}}}},
                    "flexColumns": [
                        {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs":[{"text":"Song Name"}]}}},
                        {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs":[{"text":"Artist"}]}}}
                    ],
                    "fixedColumns": [{"musicResponsiveListItemFixedColumnRenderer": {"text": {"runs":[{"text":"3:21"}]}}}],
                    "thumbnail": {"musicThumbnailRenderer": {"thumbnail": {"thumbnails":[{"url":"https://i.ytimg.com/vi/song1234567/hqdefault.jpg","width":120,"height":90}]}}}
                }
            }],
            "continuationCommand": {"token": "MUSIC_NEXT"}
        });
        let page = parse_music_category_page(&root);
        assert_eq!(page.videos.len(), 1);
        let v = &page.videos[0];
        assert_eq!(v.id, "song1234567");
        assert_eq!(v.title, "Song Name");
        assert_eq!(v.channel_title, "Artist");
        assert_eq!(v.duration, "3:21");
        assert_eq!(v.category, "Âm nhạc");
        assert_eq!(page.next_token, "MUSIC_NEXT");
        assert!(page.has_more);
    }
}
