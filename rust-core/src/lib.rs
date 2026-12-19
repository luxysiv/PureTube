//! PureTube data core.
//!
//! Rust owns network resolution, parsing, caching and coalescing. Kotlin only
//! exposes a thin JNI façade; browser-only challenges (PO token / player JS)
//! are provided by the JavaScript bridge and passed in as parameters.

// Nhiều hàm được port nguyên vẹn từ Kotlin để giữ parity và dùng trong unit test
// dù chưa được gọi từ bảng method JNI. Giữ chúng lại thay vì xoá dần.
#![allow(dead_code)]

use jni::objects::{JClass, JString};
use jni::sys::jstring;
use jni::JNIEnv;
use once_cell::sync::Lazy;
use serde_json::json;
use std::collections::HashMap;

mod dash;
mod extractor;
mod http;
mod js;
mod json;
mod methods;
mod misc;
mod model;
mod next;
mod player;
mod sabr;
mod web;
use std::sync::atomic::{AtomicUsize, Ordering};
use std::sync::{Arc, Condvar, Mutex};
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};

const PLAYBACK_CACHE_MAX_ENTRIES: usize = 25;
const DEFAULT_PLAYBACK_TTL: Duration = Duration::from_secs(30 * 60);
const EXPIRE_SAFETY_MARGIN: Duration = Duration::from_secs(10 * 60);

struct CacheEntry {
    value: String,
    expires_at: Instant,
}

type Cache = lru::LruCache<String, CacheEntry>;

static PLAYBACK_CACHE: Lazy<Mutex<Cache>> = Lazy::new(|| {
    Mutex::new(lru::LruCache::new(
        std::num::NonZeroUsize::new(PLAYBACK_CACHE_MAX_ENTRIES).unwrap(),
    ))
});

struct FlightState {
    done: bool,
    value: Option<String>,
}

struct Flight {
    state: Mutex<FlightState>,
    ready: Condvar,
}

impl Flight {
    fn new() -> Self {
        Self {
            state: Mutex::new(FlightState {
                done: false,
                value: None,
            }),
            ready: Condvar::new(),
        }
    }
}

static IN_FLIGHT: Lazy<Mutex<HashMap<String, Arc<Flight>>>> =
    Lazy::new(|| Mutex::new(HashMap::new()));

fn now_epoch_ms() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_millis() as u64)
        .unwrap_or_default()
}

/// Đọc tham số `expire=` (epoch giây) từ URL googlevideo đầu tiên.
pub fn parse_expire_seconds(uri: &str) -> Option<u64> {
    let parsed = url::Url::parse(uri).ok()?;
    let raw = parsed.query_pairs().find(|(k, _)| k == "expire")?.1;
    let value = raw.parse::<u64>().ok()?;
    (value > 0).then_some(value)
}

/// TTL cache: `expire - now - 10 phút`, fallback 30 phút khi không đọc được
/// hoặc khi khoảng cách còn lại không an toàn.
pub fn playback_ttl_ms(first_uri: &str, now_ms: u64) -> u64 {
    expire_ttl_ms(first_uri, now_ms).unwrap_or(DEFAULT_PLAYBACK_TTL.as_millis() as u64)
}

fn expire_ttl_ms(uri: &str, now_ms: u64) -> Option<u64> {
    let expire_sec = parse_expire_seconds(uri)?;
    let expire_ms = expire_sec.saturating_mul(1000);
    let ttl = expire_ms
        .checked_sub(now_ms)?
        .checked_sub(EXPIRE_SAFETY_MARGIN.as_millis() as u64)?;
    (ttl > 0).then_some(ttl)
}

fn cache_get(key: &str) -> Option<String> {
    let mut cache = PLAYBACK_CACHE.lock().ok()?;
    let entry = cache.get(key)?;
    if entry.expires_at <= Instant::now() {
        cache.pop(key);
        return None;
    }
    Some(entry.value.clone())
}

fn cache_put(key: &str, value: String, ttl: Duration) {
    if let Ok(mut cache) = PLAYBACK_CACHE.lock() {
        cache.put(
            key.to_owned(),
            CacheEntry {
                value,
                expires_at: Instant::now() + ttl,
            },
        );
    }
}

fn cache_remove(key: &str) {
    if let Ok(mut cache) = PLAYBACK_CACHE.lock() {
        cache.pop(key);
    }
}

/// Gộp nhiều caller cùng key: chỉ caller đầu tiên chạy `compute`.
fn coalesced<F>(key: &str, compute: F) -> String
where
    F: FnOnce() -> String,
{
    let (flight, is_owner) = {
        let mut inflight = match IN_FLIGHT.lock() {
            Ok(guard) => guard,
            Err(_) => return compute(),
        };
        if let Some(existing) = inflight.get(key) {
            (existing.clone(), false)
        } else {
            let created = Arc::new(Flight::new());
            inflight.insert(key.to_owned(), created.clone());
            (created, true)
        }
    };

    if !is_owner {
        let mut state = match flight.state.lock() {
            Ok(guard) => guard,
            Err(_) => return String::new(),
        };
        while !state.done {
            state = match flight.ready.wait(state) {
                Ok(guard) => guard,
                Err(_) => return String::new(),
            };
        }
        return state.value.clone().unwrap_or_default();
    }

    let value = compute();

    {
        let mut state = match flight.state.lock() {
            Ok(guard) => guard,
            Err(poisoned) => poisoned.into_inner(),
        };
        state.value = Some(value.clone());
        state.done = true;
    }
    flight.ready.notify_all();

    if let Ok(mut inflight) = IN_FLIGHT.lock() {
        inflight.remove(key);
    }
    value
}

fn ttl_from_result(raw: &str) -> u64 {
    let now = now_epoch_ms();
    let uris: Vec<String> = serde_json::from_str::<serde_json::Value>(raw)
        .ok()
        .and_then(|value| {
            value
                .get("plan")?
                .get("candidates")?
                .as_array()
                .map(|items| {
                    items
                        .iter()
                        .filter_map(|item| item.get("uri")?.as_str().map(str::to_owned))
                        .collect()
                })
        })
        .unwrap_or_default();

    // Candidate đầu có thể là data: DASH manifest (không có expire=), nên phải
    // tìm URL googlevideo đầu tiên có expire= thay vì chỉ đọc candidates[0].
    for uri in uris {
        if uri.contains("googlevideo") {
            if let Some(ttl) = expire_ttl_ms(&uri, now) {
                return ttl;
            }
        }
    }
    DEFAULT_PLAYBACK_TTL.as_millis() as u64
}

/// Resolve có cache + coalesce theo `videoId`. TTL được tính từ kết quả thật.
pub fn resolve_cached<F>(video_id: &str, compute: F) -> String
where
    F: FnOnce() -> String,
{
    if let Some(cached) = cache_get(video_id) {
        return cached;
    }
    let value = coalesced(video_id, compute);
    if !value.is_empty() && !value.starts_with("{\"error\"") {
        cache_put(
            video_id,
            value.clone(),
            Duration::from_millis(ttl_from_result(&value)),
        );
    }
    value
}

pub fn invalidate(video_id: &str) {
    cache_remove(video_id);
}

fn error_json(message: &str) -> String {
    json!({ "error": message }).to_string()
}

fn dispatch(method: &str, payload: &str) -> String {
    let request =
        serde_json::from_str::<serde_json::Value>(payload).unwrap_or(serde_json::Value::Null);
    match methods::handle(method, &request) {
        Ok(value) => value.to_string(),
        Err(message) => error_json(&message),
    }
}

/// Entry point duy nhất cho JNI. Mọi logic nằm ở hàm Rust thuần để `cargo test`
/// chạy được trên host mà không cần Android runtime.
#[no_mangle]
pub extern "system" fn Java_com_luxysiv_puretube_core_PureTubeCore_call(
    mut env: JNIEnv<'_>,
    _class: JClass<'_>,
    method: JString<'_>,
    payload: JString<'_>,
) -> jstring {
    let method: String = env
        .get_string(&method)
        .map(|s| s.into())
        .unwrap_or_default();
    let payload: String = env
        .get_string(&payload)
        .map(|s| s.into())
        .unwrap_or_default();

    let result = std::panic::catch_unwind(|| dispatch(&method, &payload))
        .unwrap_or_else(|_| error_json("native panic"));

    match env.new_string(result) {
        Ok(output) => output.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

/// Dùng bởi layer JS/Kotlin để báo số request warm-up đang chạy (future work).
pub fn warmup_slot(active: &AtomicUsize, limit: usize) -> bool {
    let mut current = active.load(Ordering::SeqCst);
    loop {
        if current >= limit {
            return false;
        }
        match active.compare_exchange(current, current + 1, Ordering::SeqCst, Ordering::SeqCst) {
            Ok(_) => return true,
            Err(actual) => current = actual,
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::sync::Barrier;
    use std::thread;
    use std::time::Duration as StdDuration;

    #[test]
    fn parses_expire_from_googlevideo_url() {
        let uri = "https://rr3---sn.googlevideo.com/videoplayback?expire=1800000000&id=abc";
        assert_eq!(parse_expire_seconds(uri), Some(1_800_000_000));
        assert_eq!(
            parse_expire_seconds("https://x/googlevideo?expire=oops"),
            None
        );
        assert_eq!(parse_expire_seconds("https://x/googlevideo?id=abc"), None);
    }

    #[test]
    fn ttl_uses_expire_with_safety_margin() {
        let now_ms = 1_700_000_000_000u64;
        // Còn đúng 25 phút -> trừ 10 phút safety = 15 phút.
        let expire_sec = (now_ms + 25 * 60 * 1000) / 1000;
        let uri = format!("https://x/googlevideo?expire={expire_sec}");
        let ttl = playback_ttl_ms(&uri, now_ms);
        assert_eq!(ttl, 15 * 60 * 1000);
    }

    #[test]
    fn ttl_skips_dash_data_uri_and_reads_googlevideo_candidate() {
        let now_sec = now_epoch_ms() / 1000;
        let expire = now_sec + 25 * 60;
        let raw = format!(
            r#"{{"plan":{{"candidates":[{{"uri":"data:application/dash+xml;base64,AAAA"}},{{"uri":"https://rr3---sn.googlevideo.com/videoplayback?expire={expire}&id=x"}}]}}}}"#
        );
        let ttl = ttl_from_result(&raw);
        assert!((14 * 60 * 1000..=15 * 60 * 1000).contains(&ttl), "{ttl}");
    }

    #[test]
    fn ttl_falls_back_when_expire_is_too_close() {
        let now_ms = 1_700_000_000_000u64;
        let expire_sec = (now_ms + 60 * 1000) / 1000;
        let uri = format!("https://x/googlevideo?expire={expire_sec}");
        assert_eq!(
            playback_ttl_ms(&uri, now_ms),
            DEFAULT_PLAYBACK_TTL.as_millis() as u64
        );
        assert_eq!(
            playback_ttl_ms("https://x/googlevideo", now_ms),
            DEFAULT_PLAYBACK_TTL.as_millis() as u64
        );
    }

    #[test]
    fn cache_expires_after_ttl() {
        cache_remove("ttl-test");
        cache_put("ttl-test", "value".to_owned(), StdDuration::from_millis(20));
        assert_eq!(cache_get("ttl-test"), Some("value".to_owned()));
        thread::sleep(StdDuration::from_millis(40));
        assert_eq!(cache_get("ttl-test"), None);
    }

    #[test]
    fn concurrent_callers_share_one_computation() {
        let calls = Arc::new(AtomicUsize::new(0));
        let barrier = Arc::new(Barrier::new(8));
        let mut handles = Vec::new();

        for _ in 0..8 {
            let calls = calls.clone();
            let barrier = barrier.clone();
            handles.push(thread::spawn(move || {
                barrier.wait();
                coalesced("coalesce-test", || {
                    calls.fetch_add(1, Ordering::SeqCst);
                    thread::sleep(StdDuration::from_millis(30));
                    "shared".to_owned()
                })
            }));
        }

        for handle in handles {
            assert_eq!(handle.join().unwrap(), "shared");
        }
        assert_eq!(calls.load(Ordering::SeqCst), 1);
    }

    #[test]
    fn invalidate_removes_cached_value() {
        cache_remove("invalidate-test");
        cache_put(
            "invalidate-test",
            "old".to_owned(),
            StdDuration::from_secs(30),
        );
        assert_eq!(cache_get("invalidate-test"), Some("old".to_owned()));
        invalidate("invalidate-test");
        assert_eq!(cache_get("invalidate-test"), None);
    }

    #[test]
    fn warmup_slot_respects_limit() {
        let active = AtomicUsize::new(0);
        assert!(warmup_slot(&active, 2));
        assert!(warmup_slot(&active, 2));
        assert!(!warmup_slot(&active, 2));
    }
}
