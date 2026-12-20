//! Bảng điều phối method JNI. Mọi logic nghiệp vụ nằm trong module Rust thuần.

use crate::model::{CommentSort, HomeFeedPage, PlaybackData, VideoItem};
use crate::{extractor, invalidate, misc, next, playback_ttl_ms, resolve_cached, web};
use once_cell::sync::Lazy;
use serde_json::{json, Value};
use std::collections::HashMap;
use std::sync::Mutex;

type FeedSessions = HashMap<String, Vec<(String, String)>>;

static FEED_SESSIONS: Lazy<Mutex<FeedSessions>> = Lazy::new(|| Mutex::new(HashMap::new()));

fn s(value: &Value, key: &str) -> String {
    value
        .get(key)
        .and_then(Value::as_str)
        .unwrap_or("")
        .to_owned()
}

fn b(value: &Value, key: &str) -> bool {
    value.get(key).and_then(Value::as_bool).unwrap_or(false)
}

fn opt_s(value: &Value, key: &str) -> Option<String> {
    value
        .get(key)
        .and_then(Value::as_str)
        .filter(|v| !v.is_empty())
        .map(str::to_owned)
}

fn strings(value: &Value, key: &str) -> Vec<String> {
    value
        .get(key)
        .and_then(Value::as_array)
        .map(|items| {
            items
                .iter()
                .filter_map(Value::as_str)
                .map(str::to_owned)
                .collect()
        })
        .unwrap_or_default()
}

fn feeds_for(category: &str) -> Vec<(&'static str, web::BrowseFeed)> {
    match category {
        "music" => vec![("music", web::BrowseFeed::MusicCharts)],
        "gaming" => vec![(
            "gaming",
            web::BrowseFeed::Browse {
                browse_id: "FEgaming_destination".to_owned(),
                params: Some("Egh0cmVuZGluZw==".to_owned()),
            },
        )],
        "news" => vec![(
            "news",
            web::BrowseFeed::Browse {
                browse_id: "FEnews_destination".to_owned(),
                params: None,
            },
        )],
        "learning" => vec![(
            "learning",
            web::BrowseFeed::Browse {
                browse_id: "FElearning_destination".to_owned(),
                params: None,
            },
        )],
        // "all" và mọi giá trị khác: trộn cả bốn feed công khai.
        _ => vec![
            ("music", web::BrowseFeed::MusicCharts),
            (
                "gaming",
                web::BrowseFeed::Browse {
                    browse_id: "FEgaming_destination".to_owned(),
                    params: Some("Egh0cmVuZGluZw==".to_owned()),
                },
            ),
            (
                "news",
                web::BrowseFeed::Browse {
                    browse_id: "FEnews_destination".to_owned(),
                    params: None,
                },
            ),
            (
                "learning",
                web::BrowseFeed::Browse {
                    browse_id: "FElearning_destination".to_owned(),
                    params: None,
                },
            ),
        ],
    }
}

fn load_feed(category: &str, update_pagination: bool) -> Result<HomeFeedPage, String> {
    let mut videos: Vec<VideoItem> = Vec::new();
    let mut sessions: Vec<(String, String)> = Vec::new();

    for (name, feed) in feeds_for(category) {
        if let Some(page) = web::category_page(&feed, None) {
            videos.extend(page.videos);
            if update_pagination && !page.next_token.is_empty() {
                sessions.push((name.to_owned(), page.next_token));
            }
        }
    }
    if videos.is_empty() {
        return Err("feed unavailable".to_owned());
    }
    if update_pagination {
        if let Ok(map) = FEED_SESSIONS.lock() {
            let mut map = map;
            map.insert(category.to_owned(), sessions);
        }
    }
    let has_more = videos.len() >= 20;
    Ok(HomeFeedPage {
        videos,
        has_more,
        next_token: String::new(),
    })
}

fn load_more_feed(category: &str) -> Result<HomeFeedPage, String> {
    let sessions = FEED_SESSIONS
        .lock()
        .ok()
        .and_then(|map| map.get(category).cloned())
        .unwrap_or_default();
    if sessions.is_empty() {
        return Err("no feed continuation".to_owned());
    }

    let mut videos = Vec::new();
    let mut next_sessions = Vec::new();
    for (name, token) in sessions {
        let (_, feed) = feeds_for(category)
            .into_iter()
            .find(|(candidate, _)| *candidate == name.as_str())
            .ok_or_else(|| "unknown feed session".to_owned())?;
        if let Some(page) = web::category_page(&feed, Some(token.as_str())) {
            videos.extend(page.videos);
            if !page.next_token.is_empty() {
                next_sessions.push((name, page.next_token));
            }
        }
    }
    if videos.is_empty() {
        return Err("feed continuation empty".to_owned());
    }
    if let Ok(mut map) = FEED_SESSIONS.lock() {
        map.insert(category.to_owned(), next_sessions);
    }
    Ok(HomeFeedPage {
        videos,
        has_more: true,
        next_token: String::new(),
    })
}

fn playback_payload(video_id: &str, request: &Value) -> Result<String, String> {
    let video_id = video_id.to_owned();
    let po = opt_s(request, "poToken");
    let sabr_po = opt_s(request, "sabrPoToken");
    let visitor = opt_s(request, "visitorData");
    Ok(resolve_cached(
        &video_id.clone(),
        move || match extractor::playback(
            &video_id,
            po.as_deref(),
            visitor.as_deref(),
            sabr_po.as_deref(),
        ) {
            Some(result) => serde_json::to_string(&PlaybackData {
                plan: Some(result.plan),
                related: Vec::new(),
                details: Some(result.details),
            })
            .unwrap_or_else(|_| json!({ "error": "serialize playback" }).to_string()),
            None => json!({
                "error": "playback unavailable",
                "reason": "no playable WEB/SABR source"
            })
            .to_string(),
        },
    ))
}

fn extras_payload(video_id: &str) -> Result<String, String> {
    let metadata = next::metadata(video_id).ok_or_else(|| "metadata unavailable".to_owned())?;
    serde_json::to_string(&PlaybackData {
        plan: None,
        related: metadata.related,
        details: Some(metadata.details),
    })
    .map_err(|e| e.to_string())
}

pub fn handle(method: &str, request: &Value) -> Result<Value, String> {
    match method {
        "ping" => Ok(json!({ "ok": true, "engine": "rust" })),

        "playback" | "playback.warm" => {
            let video_id = s(request, "videoId");
            if video_id.is_empty() {
                return Err("missing videoId".to_owned());
            }
            let raw = playback_payload(&video_id, request)?;
            serde_json::from_str::<Value>(&raw).map_err(|e| e.to_string())
        }

        "playback.extras" => {
            let raw = extras_payload(&s(request, "videoId"))?;
            serde_json::from_str::<Value>(&raw).map_err(|e| e.to_string())
        }

        "playback.invalidate" => {
            invalidate(&s(request, "videoId"));
            Ok(json!({ "ok": true }))
        }

        "playback.expire" => {
            let uri = s(request, "uri");
            Ok(json!({ "expireSeconds": crate::parse_expire_seconds(&uri) }))
        }

        "playback.ttl" => Ok(json!({
            "ttlMs": playback_ttl_ms(&s(request, "uri"), crate::now_epoch_ms())
        })),

        "video.details" => {
            let metadata = next::metadata(&s(request, "videoId"))
                .ok_or_else(|| "video details unavailable".to_owned())?;
            serde_json::to_value(metadata.details).map_err(|e| e.to_string())
        }

        "trending.videos" => {
            let category = s(request, "category");
            let page = load_feed(&category, false)?;
            serde_json::to_value(page.videos).map_err(|e| e.to_string())
        }

        "trending.feed" => {
            let page = load_feed(&s(request, "category"), b(request, "updatePagination"))?;
            serde_json::to_value(page).map_err(|e| e.to_string())
        }

        "trending.more" => {
            let page = load_more_feed(&s(request, "category"))?;
            serde_json::to_value(page).map_err(|e| e.to_string())
        }

        "search.items" | "search.videos" => {
            let page = web::search_page(&s(request, "query"))
                .ok_or_else(|| "search unavailable".to_owned())?;
            serde_json::to_value(page).map_err(|e| e.to_string())
        }

        "search.more" => {
            let page = web::search_page_continuation(&s(request, "token"))
                .ok_or_else(|| "search continuation unavailable".to_owned())?;
            serde_json::to_value(page).map_err(|e| e.to_string())
        }

        "playlist.page" => {
            let page = web::playlist_page(
                &s(request, "playlistId"),
                opt_s(request, "continuation").as_deref(),
            )
            .ok_or_else(|| "playlist unavailable".to_owned())?;
            serde_json::to_value(page).map_err(|e| e.to_string())
        }

        "channel.page" => {
            let page = misc::channel_page(&s(request, "channelId"))
                .ok_or_else(|| "channel unavailable".to_owned())?;
            serde_json::to_value(page).map_err(|e| e.to_string())
        }

        "channel.more" => {
            let page =
                misc::channel_page_more(&s(request, "channelId"), &s(request, "continuation"))
                    .ok_or_else(|| "channel continuation unavailable".to_owned())?;
            serde_json::to_value(page).map_err(|e| e.to_string())
        }

        "suggestions" => {
            let limit = request.get("limit").and_then(Value::as_u64).unwrap_or(10) as usize;
            Ok(json!(misc::suggestions(&s(request, "query"), limit)))
        }

        "mix" => serde_json::to_value(
            misc::mix_playlist(&s(request, "videoId"))
                .ok_or_else(|| "mix unavailable".to_owned())?,
        )
        .map_err(|e| e.to_string()),

        "home.mix" => serde_json::to_value(
            misc::home_mix(&s(request, "videoId"))
                .ok_or_else(|| "home mix unavailable".to_owned())?,
        )
        .map_err(|e| e.to_string()),

        "mix.more" => serde_json::to_value(
            misc::more_mix(&s(request, "mixId"))
                .ok_or_else(|| "mix continuation unavailable".to_owned())?,
        )
        .map_err(|e| e.to_string()),

        "home.mix.more" => serde_json::to_value(
            misc::more_home_mix(&s(request, "mixId"), &s(request, "anchorVideoId"))
                .ok_or_else(|| "home mix continuation unavailable".to_owned())?,
        )
        .map_err(|e| e.to_string()),

        "comments" => {
            // Không có `sort` => giữ sort đã chọn trong session (giống Kotlin).
            let sort = opt_s(request, "sort").map(|value| {
                if value.eq_ignore_ascii_case("newest") {
                    CommentSort::Newest
                } else {
                    CommentSort::Top
                }
            });
            let page = next::comments(&s(request, "videoId"), b(request, "loadMore"), sort)
                .unwrap_or_default();
            serde_json::to_value(page).map_err(|e| e.to_string())
        }

        "replies" => {
            let page = next::comment_replies(
                &s(request, "videoId"),
                &s(request, "commentId"),
                b(request, "loadMore"),
            )
            .unwrap_or_default();
            serde_json::to_value(page).map_err(|e| e.to_string())
        }

        "sponsor.segments" => {
            let segments = misc::sponsor_segments(
                &s(request, "videoId"),
                &s(request, "apiUrl"),
                &strings(request, "categories"),
            );
            serde_json::to_value(segments).map_err(|e| e.to_string())
        }

        "sponsor.hash" => Ok(json!(misc::sponsor_hash_prefix(&s(request, "videoId")))),

        _ => Err(format!("unknown method: {method}")),
    }
}
