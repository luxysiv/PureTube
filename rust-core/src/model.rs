//! Typed DTOs khớp 1-1 với Kotlin model under data/model.
//! Kotlin façade chỉ đọc JSON các struct này trả về rồi dựng lại data class.

use serde::{Deserialize, Serialize};

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct VideoItem {
    pub id: String,
    pub title: String,
    pub channel_title: String,
    #[serde(default)]
    pub channel_id: String,
    #[serde(default)]
    pub description: String,
    #[serde(default = "default_duration")]
    pub duration: String,
    #[serde(default = "default_view_count")]
    pub view_count: String,
    #[serde(default)]
    pub published_time: String,
    #[serde(default)]
    pub thumbnail_url: String,
    #[serde(default = "default_category")]
    pub category: String,
    #[serde(default)]
    pub channel_avatar_url: String,
}

fn default_duration() -> String {
    "00:00".to_owned()
}
fn default_view_count() -> String {
    "0".to_owned()
}
fn default_category() -> String {
    "General".to_owned()
}

impl VideoItem {
    pub fn new(id: String, title: String, channel_title: String) -> Self {
        let mut item = Self {
            id,
            title,
            channel_title,
            ..Default::default()
        };
        item.thumbnail_url = format!("https://i.ytimg.com/vi/{}/hqdefault.jpg", item.id);
        item
    }
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct VideoDetails {
    #[serde(default)]
    pub description: String,
    #[serde(default)]
    pub view_count: u64,
    #[serde(default)]
    pub like_count: u64,
    #[serde(default)]
    pub published_time: String,
    #[serde(default)]
    pub subscriber_count: u64,
    #[serde(default)]
    pub channel_avatar_url: String,
    #[serde(default)]
    pub channel_id: String,
    #[serde(default)]
    pub channel_title: String,
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PlaybackSource {
    pub uri: String,
    #[serde(default)]
    pub mime_type: Option<String>,
    #[serde(default)]
    pub height: Option<i32>,
    #[serde(default)]
    pub is_adaptive: bool,
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PlaybackSubtitle {
    pub uri: String,
    pub mime_type: String,
    #[serde(default)]
    pub language_tag: String,
    #[serde(default)]
    pub label: String,
    #[serde(default)]
    pub is_auto_generated: bool,
    #[serde(default)]
    pub is_default: bool,
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PlaybackPlan {
    pub candidates: Vec<PlaybackSource>,
    #[serde(default)]
    pub is_live: bool,
    #[serde(default)]
    pub qualities: Vec<i32>,
    #[serde(default)]
    pub subtitles: Vec<PlaybackSubtitle>,
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PlaybackData {
    #[serde(default)]
    pub plan: Option<PlaybackPlan>,
    #[serde(default)]
    pub related: Vec<VideoItem>,
    #[serde(default)]
    pub details: Option<VideoDetails>,
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PlayerResult {
    pub plan: PlaybackPlan,
    pub details: VideoDetails,
    #[serde(default)]
    pub title: String,
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PlaylistItem {
    pub id: String,
    pub title: String,
    #[serde(default)]
    pub channel_title: String,
    #[serde(default)]
    pub channel_id: String,
    #[serde(default)]
    pub video_count: i32,
    #[serde(default)]
    pub thumbnail_url: String,
    #[serde(default)]
    pub first_video_id: String,
    #[serde(default)]
    pub first_video_title: String,
    #[serde(default)]
    pub preview_titles: Vec<String>,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(tag = "type", content = "value", rename_all = "camelCase")]
pub enum SearchItem {
    Video(VideoItem),
    Playlist(PlaylistItem),
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SearchPage {
    #[serde(default)]
    pub items: Vec<SearchItem>,
    #[serde(default)]
    pub next_token: String,
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PlaylistPage {
    #[serde(default)]
    pub videos: Vec<VideoItem>,
    #[serde(default)]
    pub next_token: String,
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct HomeFeedPage {
    #[serde(default)]
    pub videos: Vec<VideoItem>,
    #[serde(default)]
    pub has_more: bool,
    /// Token nội bộ để `trending.more` nối trang kế tiếp; Kotlin facade bỏ qua.
    #[serde(default)]
    pub next_token: String,
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ChannelPage {
    pub channel_id: String,
    #[serde(default)]
    pub title: String,
    #[serde(default)]
    pub avatar_url: String,
    #[serde(default)]
    pub banner_url: String,
    #[serde(default)]
    pub subscriber_count: String,
    #[serde(default)]
    pub description: String,
    #[serde(default)]
    pub videos: Vec<VideoItem>,
    #[serde(default)]
    pub next_token: String,
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MixPlaylist {
    pub id: String,
    #[serde(default)]
    pub title: String,
    #[serde(default)]
    pub videos: Vec<VideoItem>,
    #[serde(default)]
    pub has_more: bool,
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CommentItem {
    pub id: String,
    pub author: String,
    #[serde(default)]
    pub avatar_url: String,
    pub text: String,
    #[serde(default)]
    pub published_time: String,
    #[serde(default)]
    pub like_count: i32,
    #[serde(default)]
    pub like_text: String,
    #[serde(default)]
    pub reply_count: i32,
    #[serde(default)]
    pub has_replies: bool,
    #[serde(default)]
    pub is_pinned: bool,
    #[serde(default)]
    pub is_hearted_by_uploader: bool,
    #[serde(default)]
    pub is_verified: bool,
    #[serde(default)]
    pub is_channel_owner: bool,
}

#[derive(Clone, Copy, Debug, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub enum CommentSort {
    #[default]
    Top,
    Newest,
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CommentPage {
    #[serde(default)]
    pub comments: Vec<CommentItem>,
    #[serde(default)]
    pub has_more: bool,
    #[serde(default)]
    pub total_count: i32,
    #[serde(default)]
    pub is_disabled: bool,
    #[serde(default)]
    pub sort: CommentSort,
    #[serde(default)]
    pub can_sort_newest: bool,
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Metadata {
    pub details: VideoDetails,
    #[serde(default)]
    pub related: Vec<VideoItem>,
    #[serde(default)]
    pub comments_token: Option<String>,
    #[serde(default)]
    pub comments_total_count: i32,
    #[serde(default)]
    pub comments_disabled: bool,
    #[serde(default)]
    pub comments_sort_tokens: std::collections::BTreeMap<String, String>,
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SponsorSegment {
    pub start_ms: u64,
    pub end_ms: u64,
    pub category: String,
    pub uuid: String,
    #[serde(default = "default_action_type")]
    pub action_type: String,
}

fn default_action_type() -> String {
    "skip".to_owned()
}
