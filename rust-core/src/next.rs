//! Port of `YouTubeMetadataDataSource` / `YouTubeCommentsDataSource`.
//!
//! Rust owns the `next` requests, the short-lived metadata cache/coalescing and
//! the per-video comment sessions (continuation, reply and sort tokens).

use crate::json;
use crate::model::{CommentItem, CommentPage, CommentSort, Metadata, VideoDetails, VideoItem};
use once_cell::sync::Lazy;
use serde_json::Value;
use std::collections::{BTreeMap, HashMap};
use std::sync::{Arc, Condvar, Mutex};
use std::time::{Duration, Instant};

const NEXT_URL: &str = "https://www.youtube.com/youtubei/v1/next?prettyPrint=false";
const CACHE_TTL: Duration = Duration::from_secs(5 * 60);
const MAX_CACHE_ENTRIES: usize = 8;
const IN_FLIGHT_TIMEOUT: Duration = Duration::from_secs(20);
const MAX_SESSIONS: usize = 4;
const HEARTED: &str = "TOOLBAR_HEART_STATE_HEARTED";
const TOP: &str = "TOP";
const NEWEST: &str = "NEWEST";

// ---------------------------------------------------------------------------
// Small JSON helpers (mirror `InnerTubeJson` optional-object access).
// ---------------------------------------------------------------------------

fn at<'a>(value: Option<&'a Value>, path: &[&str]) -> Option<&'a Value> {
    let mut current = value?;
    for key in path {
        current = current.as_object()?.get(*key)?;
    }
    Some(current)
}

fn nonblank(value: Option<&Value>, key: &str) -> Option<String> {
    let text = json::str_key(value, key);
    if text.is_empty() {
        None
    } else {
        Some(text)
    }
}

fn token(value: Option<&Value>, key: &str) -> Option<String> {
    nonblank(value, key).map(|s| s.trim().to_owned())
}

fn as_i32(value: u64) -> i32 {
    value.min(i32::MAX as u64) as i32
}

fn sort_key(sort: CommentSort) -> &'static str {
    match sort {
        CommentSort::Top => TOP,
        CommentSort::Newest => NEWEST,
    }
}

fn context() -> Value {
    json!({
        "context": {
            "client": {
                "clientName": "WEB",
                "clientVersion": "2.20260120.01.00",
                "hl": "vi",
                "gl": "VN",
                "utcOffsetMinutes": 0
            },
            "request": { "internalExperimentFlags": [], "useSsl": true },
            "user": { "lockedSafetyMode": false }
        }
    })
}

fn post_next(payload: &Value, referer: &str) -> Option<Value> {
    let raw = crate::http::post_json(
        NEXT_URL,
        &payload.to_string(),
        crate::http::DESKTOP_USER_AGENT,
        &[("Referer", referer)],
        true,
    )?;
    json::parse_object(Some(raw.as_str()))
}

// ---------------------------------------------------------------------------
// Metadata cache + in-flight coalescing.
// ---------------------------------------------------------------------------

struct MetadataEntry {
    value: Metadata,
    created_at: Instant,
    last_access: Instant,
}

static METADATA_CACHE: Lazy<Mutex<HashMap<String, MetadataEntry>>> =
    Lazy::new(|| Mutex::new(HashMap::new()));

/// Metadata còn hạn cho `videoId`.
pub fn cached_metadata(video_id: &str) -> Option<Metadata> {
    if video_id.trim().is_empty() {
        return None;
    }
    let mut cache = METADATA_CACHE.lock().ok()?;
    let entry = cache.get_mut(video_id)?;
    if entry.created_at.elapsed() > CACHE_TTL {
        cache.remove(video_id);
        return None;
    }
    entry.last_access = Instant::now();
    Some(entry.value.clone())
}

fn put_metadata_cache(video_id: &str, value: &Metadata) {
    let Ok(mut cache) = METADATA_CACHE.lock() else {
        return;
    };
    let now = Instant::now();
    cache.retain(|_, entry| now.duration_since(entry.created_at) <= CACHE_TTL);
    cache.insert(
        video_id.to_owned(),
        MetadataEntry {
            value: value.clone(),
            created_at: now,
            last_access: now,
        },
    );
    while cache.len() > MAX_CACHE_ENTRIES {
        let eldest = cache
            .iter()
            .min_by_key(|(_, entry)| entry.last_access)
            .map(|(key, _)| key.clone());
        match eldest {
            Some(key) => {
                cache.remove(&key);
            }
            None => break,
        }
    }
}

struct FlightState {
    done: bool,
    value: Option<Metadata>,
}

struct Flight {
    state: Mutex<FlightState>,
    ready: Condvar,
}

static METADATA_IN_FLIGHT: Lazy<Mutex<HashMap<String, Arc<Flight>>>> =
    Lazy::new(|| Mutex::new(HashMap::new()));

/// Gọi `next` (hoặc chờ request cùng `videoId` đang chạy); `None` khi lỗi mạng/JSON.
pub fn metadata(video_id: &str) -> Option<Metadata> {
    if video_id.trim().is_empty() {
        return None;
    }
    if let Some(cached) = cached_metadata(video_id) {
        return Some(cached);
    }

    let (flight, is_owner) = {
        let mut in_flight = METADATA_IN_FLIGHT.lock().ok()?;
        if let Some(existing) = in_flight.get(video_id) {
            (existing.clone(), false)
        } else {
            let created = Arc::new(Flight {
                state: Mutex::new(FlightState {
                    done: false,
                    value: None,
                }),
                ready: Condvar::new(),
            });
            in_flight.insert(video_id.to_owned(), created.clone());
            (created, true)
        }
    };

    if !is_owner {
        let mut state = flight.state.lock().ok()?;
        let deadline = Instant::now() + IN_FLIGHT_TIMEOUT;
        while !state.done {
            let remaining = deadline.saturating_duration_since(Instant::now());
            let (next, timeout) = flight.ready.wait_timeout(state, remaining).ok()?;
            state = next;
            if timeout.timed_out() {
                break;
            }
        }
        return if state.done {
            state.value.clone().or_else(|| cached_metadata(video_id))
        } else {
            cached_metadata(video_id)
        };
    }

    let fetched = fetch_metadata(video_id);
    if let Some(ref value) = fetched {
        put_metadata_cache(video_id, value);
    }
    if let Ok(mut state) = flight.state.lock() {
        state.value = fetched.clone();
        state.done = true;
    }
    flight.ready.notify_all();
    if let Ok(mut in_flight) = METADATA_IN_FLIGHT.lock() {
        in_flight.remove(video_id);
    }
    fetched
}

fn fetch_metadata(video_id: &str) -> Option<Metadata> {
    let mut payload = context();
    payload
        .as_object_mut()?
        .insert("videoId".to_owned(), Value::String(video_id.to_owned()));
    let referer = format!("https://www.youtube.com/watch?v={video_id}");
    let root = post_next(&payload, &referer)?;
    Some(parse_metadata(&root, video_id))
}

fn fetch_continuation(continuation: &str) -> Option<Value> {
    let mut payload = context();
    payload.as_object_mut()?.insert(
        "continuation".to_owned(),
        Value::String(continuation.to_owned()),
    );
    post_next(&payload, "https://www.youtube.com/")
}

// ---------------------------------------------------------------------------
// Metadata parsing.
// ---------------------------------------------------------------------------

fn parse_metadata(root: &Value, video_id: &str) -> Metadata {
    let primary = json::first_object_named(root, "videoPrimaryInfoRenderer");
    let secondary = json::first_object_named(root, "videoSecondaryInfoRenderer");
    let owner = at(secondary, &["owner", "videoOwnerRenderer"]);

    let view_count_text = at(primary, &["viewCount", "videoViewCountRenderer"]).and_then(|r| {
        json::text(r.get("viewCount")).or_else(|| json::text(r.get("shortViewCount")))
    });
    let view_count = json::parse_count(view_count_text.as_deref());

    let description = at(secondary, &["attributedDescription", "content"])
        .and_then(Value::as_str)
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(str::to_owned)
        .or_else(|| json::text(at(secondary, &["description"])).map(|s| s.trim().to_owned()))
        .unwrap_or_default();

    let published_time = json::text(at(primary, &["dateText"]))
        .or_else(|| json::text(at(primary, &["relativeDateText"])))
        .unwrap_or_default();

    let subscriber_text = json::text(at(owner, &["subscriberCountText"])).unwrap_or_else(|| {
        json::str_key(
            at(
                owner,
                &["subscriberCountText", "accessibility", "accessibilityData"],
            ),
            "label",
        )
    });
    let subscriber_count = json::parse_count(Some(subscriber_text.as_str()));

    let details = VideoDetails {
        description,
        view_count,
        like_count: parse_like_count(primary),
        published_time,
        subscriber_count,
        channel_avatar_url: json::best_thumbnail_url(at(owner, &["thumbnail"])),
        channel_id: json::str_key(
            at(owner, &["navigationEndpoint", "browseEndpoint"]),
            "browseId",
        ),
        channel_title: json::text(at(owner, &["title"])).unwrap_or_default(),
    };

    let comments = parse_comments_info(root);
    Metadata {
        details,
        related: parse_related(root, video_id),
        comments_token: comments.token,
        comments_total_count: comments.total_count,
        comments_disabled: comments.disabled,
        comments_sort_tokens: comments.sort_tokens,
    }
}

/// Likes live in the LIKE button's `buttonViewModel`; prefer the exact
/// accessibility text over the compact `title`.
fn parse_like_count(primary: Option<&Value>) -> u64 {
    let empty = Value::Object(serde_json::Map::new());
    let buttons = json::objects_named(primary.unwrap_or(&empty), "buttonViewModel");
    let mut candidates: Vec<&Value> = buttons
        .iter()
        .copied()
        .filter(|button| {
            json::str_key(Some(*button), "iconName").eq_ignore_ascii_case("LIKE")
                || json::str_key(Some(*button), "accessibilityId") == "id.video.like.button"
        })
        .collect();
    if candidates.is_empty() {
        candidates = buttons;
    }

    let mut best = 0u64;
    for button in candidates {
        let exact = json::parse_count(Some(
            json::str_key(Some(button), "accessibilityText").as_str(),
        ));
        let count = if exact > 0 {
            exact
        } else {
            match button.get("title") {
                Some(Value::String(s)) => json::parse_count(Some(s.as_str())),
                Some(Value::Object(_)) => {
                    json::parse_count(json::text(button.get("title")).as_deref())
                }
                _ => 0,
            }
        };
        if count > best {
            best = count;
        }
    }
    best
}

struct CommentsInfo {
    token: Option<String>,
    total_count: i32,
    disabled: bool,
    sort_tokens: BTreeMap<String, String>,
}

fn parse_comments_info(root: &Value) -> CommentsInfo {
    let mut total_count = 0i32;
    let mut panel_token = None;
    let mut found_panel = false;
    let mut sort_tokens = BTreeMap::new();

    if let Some(panels) = root.get("engagementPanels").and_then(Value::as_array) {
        for panel in panels {
            let Some(renderer) = panel.get("engagementPanelSectionListRenderer") else {
                continue;
            };
            if json::str_key(Some(renderer), "panelIdentifier")
                != "engagement-panel-comments-section"
            {
                continue;
            }
            found_panel = true;
            let header = at(
                Some(renderer),
                &["header", "engagementPanelTitleHeaderRenderer"],
            );
            if let Some(count) = json::text(at(header, &["contextualInfo"])) {
                total_count = as_i32(json::parse_count(Some(count.as_str())));
            }
            let content = renderer.get("content");
            if sort_tokens.is_empty() {
                sort_tokens = parse_sort_menu(content.unwrap_or(renderer));
            }
            panel_token = comment_token_from_section(content);
            if panel_token.is_some() {
                break;
            }
        }
    }

    let mut section_token = None;
    let mut found_section = false;
    for node in json::objects_named(root, "itemSectionRenderer") {
        if json::str_key(Some(node), "sectionIdentifier") != "comment-item-section" {
            continue;
        }
        found_section = true;
        if sort_tokens.is_empty() {
            sort_tokens = parse_sort_menu(node);
        }
        section_token = comment_token_from_section(Some(node));
        if section_token.is_some() {
            break;
        }
    }

    let token = section_token.or(panel_token);
    CommentsInfo {
        disabled: token.is_none() && !found_section && !found_panel,
        token,
        total_count,
        sort_tokens,
    }
}

/// `continuationCommand.token` trong section danh sách bình luận.
fn comment_token_from_section(section: Option<&Value>) -> Option<String> {
    let section = section?;
    let contents = section
        .get("contents")
        .and_then(Value::as_array)
        .or_else(|| {
            at(Some(section), &["sectionListRenderer", "contents"]).and_then(Value::as_array)
        })?;
    for item in contents {
        let continuation = item.get("continuationItemRenderer").or_else(|| {
            let nested = at(Some(item), &["itemSectionRenderer", "contents"])?;
            let first = nested.as_array()?.first()?;
            first.get("continuationItemRenderer")
        });
        let Some(continuation) = continuation else {
            continue;
        };
        let endpoint = continuation
            .get("continuationEndpoint")
            .or_else(|| at(Some(continuation), &["button", "buttonRenderer", "command"]));
        if let Some(found) = command_token(endpoint) {
            return Some(found);
        }
    }
    None
}

// ---------------------------------------------------------------------------
// Related videos (subset of `InnerTubeVideoMapping` needed by `next`).
// ---------------------------------------------------------------------------

fn video_thumbnail_url(id: &str) -> String {
    format!("https://i.ytimg.com/vi/{id}/hqdefault.jpg")
}

fn byline_channel_id(byline: Option<&Value>) -> String {
    let Some(runs) = byline.and_then(|b| b.get("runs")).and_then(Value::as_array) else {
        return String::new();
    };
    for run in runs {
        if let Some(id) = token(
            at(Some(run), &["navigationEndpoint", "browseEndpoint"]),
            "browseId",
        ) {
            return id;
        }
    }
    String::new()
}

fn byline_channel_title(byline: Option<&Value>) -> String {
    json::text(byline)
        .map(|s| s.trim().to_owned())
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| "YouTube".to_owned())
}

fn renderer_thumbnail(renderer: &Value) -> String {
    json::best_thumbnail_url(renderer.get("thumbnail"))
}

fn renderer_channel_avatar(renderer: &Value) -> String {
    let candidates = [
        at(
            Some(renderer),
            &[
                "channelThumbnailSupportedRenderers",
                "channelThumbnailWithLinkRenderer",
                "thumbnail",
            ],
        ),
        renderer.get("channelThumbnail"),
        at(Some(renderer), &["owner", "thumbnail"]),
        at(Some(renderer), &["videoOwnerRenderer", "thumbnail"]),
    ];
    candidates
        .into_iter()
        .filter_map(|candidate| {
            let url = json::best_thumbnail_url(candidate);
            if url.is_empty() {
                None
            } else {
                Some(url)
            }
        })
        .next()
        .unwrap_or_default()
}

fn renderer_duration(renderer: &Value) -> String {
    if let Some(text) = json::text(renderer.get("lengthText")) {
        if !text.is_empty() {
            return text;
        }
    }
    if let Some(overlays) = renderer.get("thumbnailOverlays").and_then(Value::as_array) {
        for overlay in overlays {
            if let Some(text) = json::text(at(
                Some(overlay),
                &["thumbnailOverlayTimeStatusRenderer", "text"],
            )) {
                if !text.is_empty() {
                    return text;
                }
            }
        }
    }
    "--:--".to_owned()
}

fn renderer_view_count(renderer: &Value) -> String {
    renderer
        .get("viewCountText")
        .and_then(|v| v.get("simpleText"))
        .and_then(Value::as_str)
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(str::to_owned)
        .or_else(|| {
            renderer
                .get("shortViewCountText")
                .and_then(|v| v.get("simpleText"))
                .and_then(Value::as_str)
                .map(str::trim)
                .map(str::to_owned)
        })
        .unwrap_or_default()
}

fn renderer_video_item(renderer: &Value) -> Option<VideoItem> {
    let id = json::str_key(Some(renderer), "videoId");
    if id.is_empty() {
        return None;
    }
    let byline = renderer
        .get("ownerText")
        .or_else(|| renderer.get("longBylineText"))
        .or_else(|| renderer.get("shortBylineText"));
    let title = json::text(renderer.get("title"))
        .filter(|s| !s.is_empty())
        .or_else(|| nonblank(Some(renderer), "title"))
        .unwrap_or_else(|| "Video YouTube".to_owned());
    Some(VideoItem {
        id: id.clone(),
        title,
        channel_title: byline_channel_title(byline),
        channel_id: byline_channel_id(byline),
        description: json::text(renderer.get("descriptionSnippet")).unwrap_or_default(),
        duration: renderer_duration(renderer),
        view_count: renderer_view_count(renderer),
        published_time: renderer
            .get("publishedTimeText")
            .and_then(|v| v.get("simpleText"))
            .and_then(Value::as_str)
            .unwrap_or("")
            .trim()
            .to_owned(),
        thumbnail_url: {
            let url = renderer_thumbnail(renderer);
            if url.is_empty() {
                video_thumbnail_url(&id)
            } else {
                url
            }
        },
        category: "YouTube".to_owned(),
        channel_avatar_url: renderer_channel_avatar(renderer),
    })
}

fn lockup_metadata_rows(metadata: &Value) -> Vec<Vec<String>> {
    let Some(rows) = at(
        Some(metadata),
        &["metadata", "contentMetadataViewModel", "metadataRows"],
    )
    .and_then(Value::as_array) else {
        return Vec::new();
    };
    let mut result = Vec::with_capacity(rows.len());
    for row in rows {
        let Some(parts) = row.get("metadataParts").and_then(Value::as_array) else {
            continue;
        };
        let mut values = Vec::new();
        for part in parts {
            let value = json::str_key(part.get("text"), "content");
            if !value.is_empty() {
                values.push(value);
            }
        }
        if !values.is_empty() {
            result.push(values);
        }
    }
    result
}

/// `^\\d+(:\\d{2}){1,2}$` without pulling in a regex dependency.
fn is_duration_badge(text: &str) -> bool {
    let bytes = text.as_bytes();
    let mut i = 0;
    while i < bytes.len() && bytes[i].is_ascii_digit() {
        i += 1;
    }
    if i == 0 {
        return false;
    }
    let mut groups = 0;
    while i < bytes.len() {
        if bytes[i] != b':' {
            return false;
        }
        i += 1;
        if i + 2 > bytes.len()
            || !bytes[i].is_ascii_digit()
            || !bytes[i + 1].is_ascii_digit()
            || (i + 2 < bytes.len() && bytes[i + 2].is_ascii_digit())
        {
            return false;
        }
        i += 2;
        groups += 1;
        if groups > 2 {
            return false;
        }
    }
    groups >= 1
}

fn lockup_video_item(lockup: &Value) -> Option<VideoItem> {
    let id = json::str_key(Some(lockup), "contentId");
    if id.len() != 11 {
        return None;
    }
    let content_type = json::str_key(Some(lockup), "contentType");
    if !content_type.is_empty() && !content_type.contains("VIDEO") {
        return None;
    }
    let metadata = at(Some(lockup), &["metadata", "lockupMetadataViewModel"])?;
    let title = json::text(metadata.get("title"))?;

    let rows = lockup_metadata_rows(metadata);
    let channel_title = rows
        .first()
        .and_then(|row| row.first())
        .cloned()
        .unwrap_or_else(|| "YouTube".to_owned());
    let second_row = rows.get(1).map(Vec::as_slice).unwrap_or_default();
    let view_count = second_row
        .iter()
        .find(|text| json::parse_count(Some((*text).as_str())) > 0)
        .map(|text| (*text).clone())
        .unwrap_or_default();
    let published_time = second_row
        .iter()
        .find(|text| *text != &view_count)
        .map(|text| (*text).clone())
        .unwrap_or_default();

    let avatar_model = at(Some(metadata), &["image", "decoratedAvatarViewModel"]);
    let browse_id = token(
        at(
            avatar_model,
            &[
                "rendererContext",
                "commandContext",
                "onTap",
                "innertubeCommand",
                "browseEndpoint",
            ],
        ),
        "browseId",
    )
    .unwrap_or_default();
    let channel_avatar_url = [
        at(avatar_model, &["avatar", "avatarViewModel", "image"]),
        at(avatar_model, &["avatar", "avatarViewModel"]),
        metadata.get("image"),
    ]
    .into_iter()
    .filter_map(|candidate| {
        let url = json::best_thumbnail_url(candidate);
        if url.is_empty() {
            None
        } else {
            Some(url)
        }
    })
    .next()
    .unwrap_or_default();

    let thumbnail_view = at(Some(lockup), &["contentImage", "thumbnailViewModel"]);
    let thumbnail_url = json::best_thumbnail_url(at(thumbnail_view, &["image"]));
    let thumbnail_url = if thumbnail_url.is_empty() {
        video_thumbnail_url(&id)
    } else {
        thumbnail_url
    };

    let mut duration = "--:--".to_owned();
    if let Some(overlays) = thumbnail_view
        .and_then(|v| v.get("overlays"))
        .and_then(Value::as_array)
    {
        'outer: for overlay in overlays {
            let Some(badges) = at(
                Some(overlay),
                &["thumbnailBottomOverlayViewModel", "badges"],
            )
            .and_then(Value::as_array) else {
                continue;
            };
            for badge in badges {
                let text = json::str_key(at(Some(badge), &["thumbnailBadgeViewModel"]), "text");
                if is_duration_badge(&text) {
                    duration = text;
                    break 'outer;
                }
            }
        }
    }

    Some(VideoItem {
        id,
        title,
        channel_title,
        channel_id: browse_id,
        description: String::new(),
        duration,
        view_count,
        published_time,
        thumbnail_url,
        category: "YouTube".to_owned(),
        channel_avatar_url,
    })
}

fn parse_related(root: &Value, video_id: &str) -> Vec<VideoItem> {
    let mut out = Vec::new();
    let mut seen = std::collections::HashSet::new();

    for lockup in json::objects_named(root, "lockupViewModel") {
        let Some(item) = lockup_video_item(lockup) else {
            continue;
        };
        if item.id == video_id || !seen.insert(item.id.clone()) {
            continue;
        }
        out.push(item);
    }
    if out.is_empty() {
        let mut renderers = json::objects_named(root, "compactVideoRenderer");
        renderers.extend(json::objects_named(root, "videoRenderer"));
        for renderer in renderers {
            let Some(item) = renderer_video_item(renderer) else {
                continue;
            };
            if item.id == video_id || !seen.insert(item.id.clone()) {
                continue;
            }
            out.push(item);
        }
    }
    out
}

// ---------------------------------------------------------------------------
// Comment parsing.
// ---------------------------------------------------------------------------

#[derive(Clone, Copy, Debug)]
enum SortLabel {
    Top,
    Newest,
}

fn sort_from_label(label: &str) -> Option<SortLabel> {
    if label.trim().is_empty() {
        return None;
    }
    let normalized = label.to_lowercase();
    if normalized.contains("newest")
        || normalized.contains("mới nhất")
        || normalized.contains("最新")
    {
        Some(SortLabel::Newest)
    } else if normalized.contains("top")
        || normalized.contains("hàng đầu")
        || normalized.contains("nổi bật")
        || normalized.contains("phổ biến")
    {
        Some(SortLabel::Top)
    } else {
        None
    }
}

fn text_of(value: Option<&Value>) -> Option<String> {
    match value {
        Some(Value::String(s)) => {
            let trimmed = s.trim();
            if trimmed.is_empty() {
                None
            } else {
                Some(trimmed.to_owned())
            }
        }
        Some(Value::Object(_)) => json::text(value)
            .map(|s| s.trim().to_owned())
            .filter(|s| !s.is_empty()),
        _ => None,
    }
}

fn sort_item_token(item: &Value) -> Option<String> {
    let endpoint = item
        .get("serviceEndpoint")
        .or_else(|| item.get("navigationEndpoint"))
        .or_else(|| item.get("continuationEndpoint"))
        .unwrap_or(item);
    if let Some(found) = command_token(Some(endpoint)) {
        return Some(found);
    }
    let commands =
        at(Some(endpoint), &["commandExecutorCommand", "commands"]).and_then(Value::as_array)?;
    for command in commands {
        if let Some(found) = command_token(Some(command)) {
            return Some(found);
        }
    }
    None
}

/// Đọc menu "Sắp xếp bình luận": trả map với khoá `TOP` / `NEWEST`.
pub fn parse_sort_menu(root: &Value) -> BTreeMap<String, String> {
    let mut tokens = BTreeMap::new();
    let Some(menu) = json::first_object_named(root, "sortFilterSubMenuRenderer") else {
        return tokens;
    };
    let Some(items) = menu.get("subMenuItems").and_then(Value::as_array) else {
        return tokens;
    };

    let mut unknown: Vec<(String, String)> = Vec::new();
    for item in items {
        let label = text_of(item.get("title")).unwrap_or_default();
        let Some(token) = sort_item_token(item) else {
            continue;
        };
        match sort_from_label(&label) {
            Some(SortLabel::Newest) => {
                tokens.insert(NEWEST.to_owned(), token);
            }
            Some(SortLabel::Top) => {
                tokens.insert(TOP.to_owned(), token);
            }
            None => unknown.push((label, token)),
        }
    }

    if unknown.len() == 2 {
        tokens
            .entry(TOP.to_owned())
            .or_insert_with(|| unknown[0].1.clone());
        tokens
            .entry(NEWEST.to_owned())
            .or_insert_with(|| unknown[1].1.clone());
    } else if unknown.len() == 1 {
        let token = unknown[0].1.clone();
        if tokens.contains_key(TOP) && !tokens.contains_key(NEWEST) {
            tokens.insert(NEWEST.to_owned(), token);
        } else if tokens.contains_key(NEWEST) && !tokens.contains_key(TOP) {
            tokens.insert(TOP.to_owned(), token);
        }
    }
    tokens
}

fn command_token(value: Option<&Value>) -> Option<String> {
    token(at(value, &["continuationCommand"]), "token")
}

fn continuation_token(renderer: &Value) -> Option<String> {
    if let Some(found) = command_token(Some(renderer)) {
        return Some(found);
    }
    let endpoint = renderer
        .get("continuationEndpoint")
        .or_else(|| at(Some(renderer), &["button", "buttonRenderer", "command"]))
        .or_else(|| renderer.get("command"));
    command_token(endpoint)
}

fn thread_comment_id(thread: &Value) -> Option<String> {
    let view_model = thread.get("commentViewModel")?;
    let inner = view_model.get("commentViewModel").unwrap_or(view_model);
    token(Some(inner), "commentId")
}

fn thread_reply_token(thread: &Value) -> Option<String> {
    let replies = at(Some(thread), &["replies", "commentRepliesRenderer"])?;
    if let Some(contents) = replies.get("contents").and_then(Value::as_array) {
        for item in contents {
            if let Some(renderer) = item.get("continuationItemRenderer") {
                if let Some(found) = continuation_token(renderer) {
                    return Some(found);
                }
            }
        }
    }
    let view_replies = at(Some(replies), &["viewReplies", "buttonRenderer"])?;
    if let Some(found) = command_token(view_replies.get("command")) {
        return Some(found);
    }
    token(
        at(
            Some(view_replies),
            &["navigationEndpoint", "continuationCommand"],
        ),
        "token",
    )
}

fn collect_continuation_items(root: &Value) -> Vec<&Value> {
    fn scan<'a>(node: &'a Value, out: &mut Vec<&'a Value>) {
        if let Some(items) = node.get("continuationItems").and_then(Value::as_array) {
            for item in items {
                if item.is_object() {
                    out.push(item);
                }
            }
        }
        match node {
            Value::Object(map) => {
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
    let mut out = Vec::new();
    scan(root, &mut out);
    out
}

#[derive(Clone)]
struct ThreadInfo {
    reply_token: Option<String>,
    is_pinned: bool,
}

struct ParsedPage {
    comments: Vec<CommentItem>,
    next_token: Option<String>,
    reply_tokens: HashMap<String, String>,
    sort_tokens: BTreeMap<String, String>,
}

fn parse_page(root: &Value) -> ParsedPage {
    let mutations = at(
        Some(root),
        &["frameworkUpdates", "entityBatchUpdate", "mutations"],
    )
    .and_then(Value::as_array);

    let mut heart_states = HashMap::new();
    let mut comment_payloads = Vec::new();
    if let Some(mutations) = mutations {
        for mutation in mutations {
            let Some(payload) = mutation.get("payload") else {
                continue;
            };
            if let Some(comment) = payload.get("commentEntityPayload") {
                comment_payloads.push(comment);
            }
            if let Some(toolbar) = payload.get("engagementToolbarStateEntityPayload") {
                if let Some(key) = token(Some(toolbar), "key") {
                    heart_states.insert(key, json::str_key(Some(toolbar), "heartState"));
                }
            }
        }
    }

    let mut thread_info = HashMap::new();
    let mut reply_tokens = HashMap::new();
    let mut next_token = None;
    for item in collect_continuation_items(root) {
        if let Some(thread) = item.get("commentThreadRenderer") {
            if let Some(comment_id) = thread_comment_id(thread) {
                let reply = thread_reply_token(thread);
                if let Some(ref token) = reply {
                    reply_tokens.insert(comment_id.clone(), token.clone());
                }
                thread_info.insert(
                    comment_id,
                    ThreadInfo {
                        reply_token: reply,
                        is_pinned: json::bool_key(Some(thread), "isPinned")
                            || !json::str_key(Some(thread), "pinnedText").is_empty(),
                    },
                );
            }
        }
        if let Some(continuation) = item.get("continuationItemRenderer") {
            if let Some(found) = continuation_token(continuation) {
                next_token = Some(found);
            }
        }
    }

    let mut comments = Vec::new();
    let mut seen = std::collections::HashSet::new();
    for payload in comment_payloads {
        if let Some(comment) = to_comment_item(payload, &heart_states, &thread_info) {
            if seen.insert(comment.id.clone()) {
                comments.push(comment);
            }
        }
    }

    ParsedPage {
        comments,
        next_token,
        reply_tokens,
        sort_tokens: parse_sort_menu(root),
    }
}

/// Java/Kotlin `String.hashCode()` (UTF-16, wrapping i32) for the synthetic id.
fn java_hash_code(value: &str) -> i32 {
    let mut hash = 0i32;
    for unit in value.encode_utf16() {
        hash = hash.wrapping_mul(31).wrapping_add(unit as i32);
    }
    hash
}

fn comment_avatar(author: Option<&Value>) -> String {
    let Some(author) = author else {
        return String::new();
    };
    let raw = token(Some(author), "avatarThumbnailUrl")
        .or_else(|| {
            let url = json::best_thumbnail_url(author.get("avatar"));
            if url.is_empty() {
                None
            } else {
                Some(url)
            }
        })
        .or_else(|| {
            let url = json::best_thumbnail_url(author.get("authorThumbnail"));
            if url.is_empty() {
                None
            } else {
                Some(url)
            }
        })
        .unwrap_or_default();
    let trimmed = raw.trim();
    if let Some(rest) = trimmed.strip_prefix("//") {
        format!("https://{rest}")
    } else if let Some(rest) = trimmed.strip_prefix("http://") {
        format!("https://{rest}")
    } else {
        trimmed.to_owned()
    }
}

fn to_comment_item(
    payload: &Value,
    heart_states: &HashMap<String, String>,
    threads: &HashMap<String, ThreadInfo>,
) -> Option<CommentItem> {
    let properties = payload.get("properties")?;
    let text = json::str_key(properties.get("content"), "content");
    if text.trim().is_empty() {
        return None;
    }

    let author = payload.get("author");
    let toolbar = payload.get("toolbar");
    let comment_id = token(Some(properties), "commentId").unwrap_or_else(|| {
        let display = author
            .map(|a| json::str_key(Some(a), "displayName"))
            .unwrap_or_default();
        java_hash_code(&format!("{display}#{text}")).to_string()
    });

    let not_liked = json::str_key(toolbar, "likeCountNotliked");
    let liked = json::str_key(toolbar, "likeCountLiked");
    let like_raw = if not_liked.chars().any(char::is_numeric) {
        not_liked
    } else {
        liked
    };
    let like_count = as_i32(json::parse_count(Some(like_raw.as_str())));
    let reply_count = as_i32(json::parse_count(Some(
        json::str_key(toolbar, "replyCount").as_str(),
    )));

    let thread = threads.get(&comment_id);
    let state_key = json::str_key(Some(properties), "toolbarStateKey");
    let hearted = heart_states.get(&state_key).map(String::as_str) == Some(HEARTED);
    let pinned = thread.map(|t| t.is_pinned).unwrap_or(false)
        || !json::str_key(Some(properties), "pinnedText").is_empty();

    Some(CommentItem {
        id: comment_id,
        author: author
            .map(|a| json::str_key(Some(a), "displayName"))
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| "Người xem".to_owned()),
        avatar_url: comment_avatar(author),
        text,
        published_time: json::str_key(Some(properties), "publishedTime"),
        like_count,
        like_text: String::new(),
        reply_count,
        has_replies: thread.map(|t| t.reply_token.is_some()).unwrap_or(false) || reply_count > 0,
        is_pinned: pinned,
        is_hearted_by_uploader: hearted,
        is_verified: author
            .map(|a| json::bool_key(Some(a), "isVerified"))
            .unwrap_or(false),
        is_channel_owner: author
            .map(|a| json::bool_key(Some(a), "isCreator"))
            .unwrap_or(false),
    })
}

// ---------------------------------------------------------------------------
// Comment sessions (one per videoId).
// ---------------------------------------------------------------------------

#[derive(Clone)]
struct Session {
    video_id: String,
    next_token: Option<String>,
    total_count: i32,
    first_token: Option<String>,
    sort_tokens: BTreeMap<String, String>,
    sort: CommentSort,
    reply_tokens: HashMap<String, String>,
    reply_next_tokens: HashMap<String, String>,
    last_access: Instant,
}

static SESSIONS: Lazy<Mutex<HashMap<String, Session>>> = Lazy::new(|| Mutex::new(HashMap::new()));

impl Session {
    fn can_sort_newest(&self) -> bool {
        self.sort_tokens.contains_key(NEWEST)
    }

    fn current_page(&self) -> CommentPage {
        CommentPage {
            total_count: self.total_count,
            sort: self.sort,
            can_sort_newest: self.can_sort_newest(),
            ..Default::default()
        }
    }
}

fn touch_session(sessions: &mut HashMap<String, Session>, session: &Session) {
    let mut updated = session.clone();
    updated.last_access = Instant::now();
    sessions.insert(updated.video_id.clone(), updated);
    while sessions.len() > MAX_SESSIONS {
        let eldest = sessions
            .iter()
            .min_by_key(|(_, session)| session.last_access)
            .map(|(key, _)| key.clone());
        match eldest {
            Some(key) => {
                sessions.remove(&key);
            }
            None => break,
        }
    }
}

fn store_session(session: &Session) {
    if let Ok(mut sessions) = SESSIONS.lock() {
        touch_session(&mut sessions, session);
    }
}

fn get_session(video_id: &str) -> Option<Session> {
    SESSIONS.lock().ok()?.get(video_id).cloned()
}

fn get_or_create_session(video_id: &str, force_refresh: bool) -> Option<Session> {
    if !force_refresh {
        if let Some(existing) = get_session(video_id) {
            store_session(&existing);
            return Some(existing);
        }
    }
    let metadata = cached_metadata(video_id).or_else(|| metadata(video_id))?;
    let token = metadata.comments_token.filter(|t| !t.trim().is_empty());
    let mut sort_tokens = metadata.comments_sort_tokens;
    if let Some(ref first) = token {
        sort_tokens.insert(TOP.to_owned(), first.clone());
    }
    let session = Session {
        video_id: video_id.to_owned(),
        next_token: token.clone(),
        total_count: metadata.comments_total_count,
        first_token: token,
        sort_tokens,
        sort: CommentSort::Top,
        reply_tokens: HashMap::new(),
        reply_next_tokens: HashMap::new(),
        last_access: Instant::now(),
    };
    store_session(&session);
    Some(session)
}

fn sort_token(session: &mut Session, sort: CommentSort) -> Option<String> {
    if let Some(found) = session.sort_tokens.get(sort_key(sort)) {
        return Some(found.clone());
    }
    let first = session.first_token.clone()?;
    let root = fetch_continuation(&first)?;
    let page = parse_page(&root);
    session.sort_tokens.extend(page.sort_tokens);
    session.sort_tokens.get(sort_key(sort)).cloned()
}

/// Một trang bình luận. `load_more = false` tạo/refresh session;
/// `sort = Some(..)` đổi thứ tự và tải lại từ đầu.
pub fn comments(video_id: &str, load_more: bool, sort: Option<CommentSort>) -> Option<CommentPage> {
    if video_id.trim().is_empty() {
        return None;
    }

    let mut active = if sort.is_some() {
        get_session(video_id).or_else(|| get_or_create_session(video_id, true))?
    } else {
        get_or_create_session(video_id, !load_more)?
    };

    if let Some(target) = sort {
        if target != active.sort {
            let Some(token) = sort_token(&mut active, target) else {
                return Some(active.current_page());
            };
            active.next_token = Some(token);
            active.sort = target;
            store_session(&active);
        }
    }

    if active.next_token.is_none() && sort.is_none() && !load_more {
        let fresh = cached_metadata(video_id).or_else(|| metadata(video_id));
        let total_count = fresh
            .as_ref()
            .map(|m| m.comments_total_count)
            .unwrap_or(active.total_count);
        let is_disabled = fresh.map(|m| m.comments_disabled).unwrap_or(false);
        return Some(CommentPage {
            total_count,
            is_disabled,
            sort: active.sort,
            can_sort_newest: active.can_sort_newest(),
            ..Default::default()
        });
    }

    let Some(token) = active.next_token.clone() else {
        return Some(active.current_page());
    };
    let root = fetch_continuation(&token)?;
    let page = parse_page(&root);
    active.sort_tokens.extend(page.sort_tokens);
    active.next_token = page.next_token.clone();
    active.reply_tokens.extend(page.reply_tokens);
    store_session(&active);

    Some(CommentPage {
        comments: page.comments,
        has_more: page.next_token.is_some(),
        total_count: active.total_count,
        is_disabled: false,
        sort: active.sort,
        can_sort_newest: active.can_sort_newest(),
    })
}

/// Trang phản hồi của một bình luận (`load_more` lấy trang kế tiếp).
pub fn comment_replies(video_id: &str, comment_id: &str, load_more: bool) -> Option<CommentPage> {
    if video_id.trim().is_empty() || comment_id.trim().is_empty() {
        return None;
    }

    let mut active = get_or_create_session(video_id, false)?;
    let mut token = if load_more {
        active.reply_next_tokens.get(comment_id).cloned()
    } else {
        active.reply_tokens.get(comment_id).cloned()
    };
    if token.is_none() && !load_more {
        active = get_or_create_session(video_id, true)?;
        token = active.reply_tokens.get(comment_id).cloned();
    }
    let Some(token) = token else {
        return Some(CommentPage::default());
    };

    let root = fetch_continuation(&token)?;
    let page = parse_page(&root);
    let has_more = page.next_token.is_some();
    if let Some(next) = page.next_token {
        active.reply_next_tokens.insert(comment_id.to_owned(), next);
    } else {
        active.reply_next_tokens.remove(comment_id);
    }
    store_session(&active);

    Some(CommentPage {
        comments: page.comments,
        has_more,
        ..Default::default()
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parse_sort_menu_reads_labels_and_tokens() {
        let raw = r#"{
            "sortFilterSubMenuRenderer": {
                "subMenuItems": [
                    {
                        "title": {"runs": [{"text": "Top comments"}]},
                        "serviceEndpoint": {"continuationCommand": {"token": "top-token"}}
                    },
                    {
                        "title": {"simpleText": "Mới nhất"},
                        "navigationEndpoint": {"continuationCommand": {"token": "new-token"}}
                    }
                ]
            }
        }"#;
        let root = json::parse_object(Some(raw)).unwrap();
        let tokens = parse_sort_menu(&root);
        assert_eq!(tokens.get(TOP).map(String::as_str), Some("top-token"));
        assert_eq!(tokens.get(NEWEST).map(String::as_str), Some("new-token"));
    }

    #[test]
    fn parse_sort_menu_falls_back_for_unknown_labels() {
        let raw = r#"{
            "sortFilterSubMenuRenderer": {
                "subMenuItems": [
                    {"title": "Foo", "continuationCommand": {"token": "first"}},
                    {"title": "Bar", "continuationCommand": {"token": "second"}}
                ]
            }
        }"#;
        let root = json::parse_object(Some(raw)).unwrap();
        let tokens = parse_sort_menu(&root);
        assert_eq!(tokens.get(TOP).map(String::as_str), Some("first"));
        assert_eq!(tokens.get(NEWEST).map(String::as_str), Some("second"));

        let raw = r#"{
            "sortFilterSubMenuRenderer": {
                "subMenuItems": [
                    {"title": "Top", "continuationCommand": {"token": "known-top"}},
                    {"title": "??", "continuationCommand": {"token": "unknown"}}
                ]
            }
        }"#;
        let root = json::parse_object(Some(raw)).unwrap();
        let tokens = parse_sort_menu(&root);
        assert_eq!(tokens.get(TOP).map(String::as_str), Some("known-top"));
        assert_eq!(tokens.get(NEWEST).map(String::as_str), Some("unknown"));
    }

    #[test]
    fn parse_page_reads_all_comment_fields() {
        let raw = r#"{
            "frameworkUpdates": {
                "entityBatchUpdate": {
                    "mutations": [
                        {
                            "payload": {
                                "commentEntityPayload": {
                                    "properties": {
                                        "commentId": "c1",
                                        "toolbarStateKey": "state-1",
                                        "publishedTime": "2 ngày trước",
                                        "pinnedText": "Đã ghim",
                                        "content": {"content": "Bình luận hay"}
                                    },
                                    "author": {
                                        "displayName": "Channel Owner",
                                        "avatarThumbnailUrl": "//yt3.example/avatar.png",
                                        "isVerified": true,
                                        "isCreator": true
                                    },
                                    "toolbar": {
                                        "likeCountNotliked": "12",
                                        "replyCount": "3"
                                    }
                                }
                            }
                        },
                        {
                            "payload": {
                                "engagementToolbarStateEntityPayload": {
                                    "key": "state-1",
                                    "heartState": "TOOLBAR_HEART_STATE_HEARTED"
                                }
                            }
                        }
                    ]
                }
            },
            "continuationItems": [
                {
                    "commentThreadRenderer": {
                        "isPinned": false,
                        "commentViewModel": {"commentViewModel": {"commentId": "c1"}},
                        "replies": {
                            "commentRepliesRenderer": {
                                "contents": [
                                    {"continuationItemRenderer": {"continuationCommand": {"token": "replies-1"}}}
                                ]
                            }
                        }
                    }
                },
                {
                    "continuationItemRenderer": {
                        "continuationEndpoint": {"continuationCommand": {"token": "next-page"}}
                    }
                }
            ]
        }"#;
        let root = json::parse_object(Some(raw)).unwrap();
        let page = parse_page(&root);
        assert_eq!(page.next_token.as_deref(), Some("next-page"));
        assert_eq!(
            page.reply_tokens.get("c1").map(String::as_str),
            Some("replies-1")
        );
        assert_eq!(page.comments.len(), 1);
        let comment = &page.comments[0];
        assert_eq!(comment.id, "c1");
        assert_eq!(comment.author, "Channel Owner");
        assert_eq!(comment.text, "Bình luận hay");
        assert_eq!(comment.avatar_url, "https://yt3.example/avatar.png");
        assert_eq!(comment.published_time, "2 ngày trước");
        assert_eq!(comment.like_count, 12);
        assert!(comment.like_text.is_empty());
        assert_eq!(comment.reply_count, 3);
        assert!(comment.has_replies);
        assert!(comment.is_pinned);
        assert!(comment.is_hearted_by_uploader);
        assert!(comment.is_verified);
        assert!(comment.is_channel_owner);
    }

    #[test]
    fn synthetic_comment_id_matches_java_hash_code() {
        assert_eq!(java_hash_code(""), 0);
        assert_eq!(java_hash_code("hello"), 99162322);
    }
}
