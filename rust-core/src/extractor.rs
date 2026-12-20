//! Extractor WEB: lấy playability bằng client WEB rồi tự giải mã link phát.
//!
//! Đây là đường phát duy nhất của app. Khác với chuỗi multi-client cũ,
//! extractor chỉ dùng một client WEB cho mọi nguồn phát:
//!   - đọc watch page để lấy API key / visitorData / signatureTimestamp / jsUrl,
//!   - gọi InnerTube player với `params=2AMB` và cpn,
//!   - dùng hàm JS trích từ player.js (chạy bằng Boa) để giải mã `s`/`n`,
//!   - sau đó mới chuyển cho parser DASH/caption hiện có.

use crate::http;
use crate::js;
use crate::json;
use crate::model::PlayerResult;
use crate::player;
use once_cell::sync::Lazy;
use regex::Regex;
use serde_json::{json as j, Value};
use std::collections::HashMap;
use std::sync::Mutex;
use url::form_urlencoded;

const WATCH_URL: &str = "https://www.youtube.com/watch?v={video_id}&hl=vi&gl=VN";
const PLAYER_URL: &str = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false&params=2AMB";
const DEFAULT_API_KEY: &str = "AIzaSyAO_FJ2SlqU8Q4STEHLGCilw_Y9_11qcW8";
const DEFAULT_CLIENT_VERSION: &str = "2.20250312.04.00";

static PLAYER_JS_CACHE: Lazy<Mutex<HashMap<String, String>>> =
    Lazy::new(|| Mutex::new(HashMap::new()));
static PLAYER_JS_CACHE_MAX: usize = 4;

/// Giải mã playback hoàn toàn bằng WEB extractor.
pub fn playback(
    video_id: &str,
    po_token: Option<&str>,
    visitor_data: Option<&str>,
    sabr_po_token: Option<&str>,
) -> Option<PlayerResult> {
    if video_id.trim().is_empty() {
        return None;
    }

    let watch = http::get_text(
        &WATCH_URL.replace("{video_id}", video_id),
        http::DESKTOP_USER_AGENT,
    )?;
    let api_key =
        ytcfg_string(&watch, "INNERTUBE_API_KEY").unwrap_or_else(|| DEFAULT_API_KEY.to_owned());
    let client_version = ytcfg_string(&watch, "INNERTUBE_CLIENT_VERSION")
        .unwrap_or_else(|| DEFAULT_CLIENT_VERSION.to_owned());
    let player_js_url = player_js_url(&watch)
        .or_else(|| fallback_player_js_url(&watch))
        .map(|url| normalize_player_js_url(&url));
    // Watch page thường đã có `STS`; khi thiếu, lấy player.js ngay để đọc sts
    // trước khi gọi player. Các lần sau đều dùng cache nên không tăng độ trễ.
    let mut signature_timestamp = signature_timestamp(&watch);
    let player_js = if signature_timestamp.is_none() {
        player_js_url.as_deref().and_then(fetch_player_js)
    } else {
        None
    };
    if signature_timestamp.is_none() {
        signature_timestamp = player_js.as_deref().and_then(signature_timestamp_from_js);
    }
    let visitor = visitor_data
        .filter(|v| !v.trim().is_empty())
        .map(str::to_owned)
        .or_else(|| ytcfg_string(&watch, "VISITOR_DATA"));

    // Trang watch đã nhúng sẵn player response cho chính visitor/IP này. Giữ lại
    // làm fallback khi /player từ chối vì token/WebView chưa sẵn sàng.
    let watch_root = initial_player_response(&watch).filter(is_playable);

    let cpn = http::content_playback_nonce();
    let endpoint = format!("{PLAYER_URL}&key={api_key}");
    let payload = build_player_payload(
        video_id,
        &client_version,
        visitor.as_deref(),
        po_token,
        signature_timestamp.unwrap_or(0),
    );
    let raw = http::post_json(
        &endpoint,
        &payload.to_string(),
        http::DESKTOP_USER_AGENT,
        &[],
        true,
    );
    let mut root = raw
        .as_deref()
        .and_then(|text| json::parse_object(Some(text)))
        .filter(is_playable)
        .or_else(|| watch_root.clone())?;

    let player_js = player_js.or_else(|| player_js_url.as_deref().and_then(fetch_player_js));
    let cipher = Cipher::from_js(player_js);
    decipher_streaming_data(&mut root, &cipher);

    // WEB-only: ưu tiên URL trực tiếp sau khi decipher. Nếu session chỉ có
    // serverAbrStreamingUrl (SABR), dùng client SABR thật (protobuf/UMP).
    // Token SABR phải gắn visitorData; không dùng token videoId làm GVS token.
    let sabr_candidates: [Option<&str>; 2] = [sabr_po_token, None];
    let mut result = player::build_result(&root, Some(cpn.as_str()))
        .or_else(|| {
            sabr_candidates.iter().find_map(|token| {
                crate::sabr::resolve_playback(
                    &root,
                    *token,
                    visitor.as_deref(),
                    Some(cpn.as_str()),
                    &client_version,
                )
            })
        })
        .or_else(|| {
            // Một số phiên /player không trả nguồn dùng được; thử lại từ player
            // response nhúng trong watch page (đã OK ở browser cùng IP/cookie).
            let mut watch_root = watch_root.clone()?;
            decipher_streaming_data(&mut watch_root, &cipher);
            player::build_result(&watch_root, Some(cpn.as_str())).or_else(|| {
                sabr_candidates.iter().find_map(|token| {
                    crate::sabr::resolve_playback(
                        &watch_root,
                        *token,
                        visitor.as_deref(),
                        Some(cpn.as_str()),
                        &client_version,
                    )
                })
            })
        })?;
    if result.plan.subtitles.is_empty() {
        let captions = player::fetch_caption_tracks(video_id);
        if !captions.is_empty() {
            result.plan.subtitles = captions;
        }
    }
    Some(result)
}

fn build_player_payload(
    video_id: &str,
    client_version: &str,
    visitor_data: Option<&str>,
    po_token: Option<&str>,
    signature_timestamp: i64,
) -> Value {
    let mut client = j!({
        "clientName": "WEB",
        "clientVersion": client_version,
        "hl": "vi",
        "gl": "VN",
        "utcOffsetMinutes": 0,
    });
    if let Some(visitor) = visitor_data.filter(|v| !v.trim().is_empty()) {
        client
            .as_object_mut()
            .expect("client object")
            .insert("visitorData".to_owned(), j!(visitor));
    }

    let mut context = j!({
        "client": client,
        "request": {
            "internalExperimentFlags": [],
            "useSsl": true
        },
        "user": {
            "lockedSafetyMode": false
        }
    });
    if let Some(token) = po_token.filter(|t| !t.trim().is_empty()) {
        context.as_object_mut().expect("context object").insert(
            "serviceIntegrityDimensions".to_owned(),
            j!({ "poToken": token }),
        );
    }

    let mut payload = j!({
        "context": context,
        "videoId": video_id,
        "contentCheckOk": true,
        "racyCheckOk": true,
        "playbackContext": {
            "contentPlaybackContext": {
                "html5Preference": "HTML5_PREF_WANTS"
            }
        }
    });
    if signature_timestamp > 0 {
        if let Some(playback) = payload.get_mut("playbackContext") {
            if let Some(content) = playback.get_mut("contentPlaybackContext") {
                if let Some(obj) = content.as_object_mut() {
                    obj.insert("signatureTimestamp".to_owned(), j!(signature_timestamp));
                }
            }
        }
    }
    payload
}

struct Cipher {
    js: Option<String>,
    sig_name: Option<String>,
    n_name: Option<String>,
}

impl Cipher {
    fn from_js(js: Option<String>) -> Self {
        let sig_name = js.as_deref().and_then(js::sig_function_name);
        let n_name = js.as_deref().and_then(js::n_function_name);
        Self {
            js,
            sig_name,
            n_name,
        }
    }
}

trait ChallengeSolver {
    fn signature(&self, input: &str) -> Option<String>;
    fn throttle(&self, input: &str) -> Option<String>;
}

impl ChallengeSolver for Cipher {
    fn signature(&self, input: &str) -> Option<String> {
        let code = self.js.as_deref()?;
        let name = self.sig_name.as_deref()?;
        js::call_function(code, name, input)
    }

    fn throttle(&self, input: &str) -> Option<String> {
        let code = self.js.as_deref()?;
        let name = self.n_name.as_deref()?;
        js::call_function(code, name, input)
    }
}

fn fetch_player_js(url: &str) -> Option<String> {
    if let Ok(cache) = PLAYER_JS_CACHE.lock() {
        if let Some(code) = cache.get(url) {
            return Some(code.clone());
        }
    }
    let code = http::get_text(url, http::DESKTOP_USER_AGENT)?;
    if let Ok(mut cache) = PLAYER_JS_CACHE.lock() {
        if cache.len() >= PLAYER_JS_CACHE_MAX && !cache.contains_key(url) {
            if let Some(oldest) = cache.keys().next().cloned() {
                cache.remove(&oldest);
            }
        }
        cache.insert(url.to_owned(), code.clone());
    }
    Some(code)
}

fn decipher_streaming_data(root: &mut Value, cipher: &Cipher) {
    let Some(streaming) = root.get_mut("streamingData") else {
        return;
    };
    for key in ["formats", "adaptiveFormats"] {
        if let Some(formats) = streaming.get_mut(key).and_then(Value::as_array_mut) {
            for format in formats {
                decipher_format(format, cipher);
            }
        }
    }

    // serverAbrStreamingUrl có thể mang cùng tham số `s`/`sp` như format thường.
    // Giữ nguyên URL nếu JS không giải mã được để SABR vẫn có cơ hội chạy.
    let raw = json::str_key(Some(streaming), "serverAbrStreamingUrl");
    if raw.is_empty() {
        return;
    }
    let mut wrapper = j!({ "url": raw.clone() });
    decipher_format(&mut wrapper, cipher);
    let decoded = json::str_key(Some(&wrapper), "url");
    if !decoded.is_empty() && decoded != raw {
        if let Some(obj) = streaming.as_object_mut() {
            obj.insert("serverAbrStreamingUrl".to_owned(), j!(decoded));
        }
    }
}

fn decipher_format<C: ChallengeSolver>(format: &mut Value, cipher: &C) {
    let mut url = json::str_key(Some(format), "url");
    let mut signature = json::str_key(Some(format), "sig");
    let mut cipher_input = String::new();
    let mut signature_key = String::new();

    if url.is_empty() {
        let encoded = json::str_key(Some(format), "signatureCipher");
        if encoded.is_empty() {
            return;
        }
        for (key, value) in form_urlencoded::parse(encoded.as_bytes()) {
            match key.as_ref() {
                "url" => url = value.into_owned(),
                "s" => cipher_input = value.into_owned(),
                "sp" => signature_key = value.into_owned(),
                "sig" => signature = value.into_owned(),
                _ => {}
            }
        }
    }
    if url.is_empty() {
        return;
    }

    if signature.is_empty() && !cipher_input.is_empty() {
        // Không bao giờ gửi chữ ký thô: URL sẽ 403 và fallback SABR sẽ không
        // được kích hoạt vì format vẫn trông như có url.
        match cipher.signature(&cipher_input) {
            Some(solved) if !solved.is_empty() => signature = solved,
            _ => return,
        }
    }
    if !signature.is_empty() {
        let key = if signature_key.is_empty() {
            "signature"
        } else {
            signature_key.as_str()
        };
        url = set_query_param(&url, key, &signature);
    }

    if let Some(n) = query_param(&url, "n") {
        if let Some(new_n) = cipher.throttle(&n) {
            if !new_n.is_empty() && !new_n.starts_with("enhanced_except_") {
                url = set_query_param(&url, "n", &new_n);
            }
        }
    }

    if let Some(obj) = format.as_object_mut() {
        obj.insert("url".to_owned(), j!(url));
    }
}

fn query_param(url: &str, key: &str) -> Option<String> {
    let (_, query) = url.split_once('?')?;
    form_urlencoded::parse(query.as_bytes())
        .find(|(k, _)| k == key)
        .map(|(_, v)| v.into_owned())
}

fn set_query_param(url: &str, key: &str, value: &str) -> String {
    let encoded = form_urlencoded::byte_serialize(value.as_bytes()).collect::<String>();
    let (base, query) = url.split_once('?').unwrap_or((url, ""));
    let mut pairs: Vec<String> = query
        .split('&')
        .filter(|pair| !pair.is_empty())
        .map(str::to_owned)
        .collect();
    let mut replaced = false;
    for pair in &mut pairs {
        let raw_key = pair.split('=').next().unwrap_or("");
        let decoded = form_urlencoded::parse(raw_key.as_bytes())
            .next()
            .map(|(k, _)| k.into_owned())
            .unwrap_or_else(|| raw_key.to_owned());
        if decoded == key {
            *pair = format!("{key}={encoded}");
            replaced = true;
            break;
        }
    }
    if !replaced {
        pairs.push(format!("{key}={encoded}"));
    }
    format!("{base}?{}", pairs.join("&"))
}

/// Đọc `ytInitialPlayerResponse` được nhúng trong HTML trang watch.
/// Dùng stream parser của serde_json để cắt đúng object đầu tiên sau marker.
fn initial_player_response(watch: &str) -> Option<Value> {
    const MARKER: &str = "var ytInitialPlayerResponse = ";
    let start = watch.find(MARKER)? + MARKER.len();
    serde_json::Deserializer::from_str(&watch[start..])
        .into_iter::<Value>()
        .next()?
        .ok()
}

fn is_playable(root: &Value) -> bool {
    let status = json::str_key(root.get("playabilityStatus"), "status");
    status.is_empty() || status == "OK"
}

fn ytcfg_string(watch: &str, key: &str) -> Option<String> {
    let pattern = format!(r#""{}"\s*:\s*"([^"]+)""#, regex::escape(key));
    Regex::new(&pattern)
        .ok()?
        .captures(watch)
        .and_then(|c| c.get(1))
        .map(|m| m.as_str().trim().to_owned())
        .filter(|s| !s.is_empty())
}

fn signature_timestamp(watch: &str) -> Option<i64> {
    for pattern in [r#""signatureTimestamp"\s*:\s*(\d+)"#, r"\bSTS\s*:\s*(\d+)"] {
        if let Some(value) = Regex::new(pattern)
            .ok()
            .and_then(|re| re.captures(watch))
            .and_then(|c| c.get(1))
            .and_then(|m| m.as_str().parse::<i64>().ok())
        {
            return Some(value);
        }
    }
    None
}

fn signature_timestamp_from_js(js: &str) -> Option<i64> {
    for pattern in [
        r"SignatureTimestamp\s*[:=]\s*(\d+)",
        r"signatureTimestamp\s*[:=]\s*(\d+)",
    ] {
        if let Some(value) = Regex::new(pattern)
            .ok()
            .and_then(|re| re.captures(js))
            .and_then(|c| c.get(1))
        {
            if let Ok(value) = value.as_str().parse::<i64>() {
                return Some(value);
            }
        }
    }
    None
}

fn player_js_url(watch: &str) -> Option<String> {
    for pattern in [
        r#""jsUrl"\s*:\s*"([^"]+base\.js)""#,
        r#""js"\s*:\s*"([^"]+base\.js)""#,
    ] {
        if let Some(value) = Regex::new(pattern)
            .ok()
            .and_then(|re| re.captures(watch))
            .and_then(|c| c.get(1))
        {
            let value = value.as_str().replace("\\/", "/").replace("\\u0026", "&");
            if !value.is_empty() {
                return Some(value);
            }
        }
    }
    None
}

/// Khi watch page là bản consent/rút gọn, vẫn thường còn lại đường dẫn
/// `/s/player/<8 hex>/...`. Dựng lại URL base.js chuẩn từ player id đó.
fn fallback_player_js_url(watch: &str) -> Option<String> {
    let caps = Regex::new(r"/player/([0-9a-fA-F]{8})/")
        .ok()?
        .captures(watch)?;
    let id = caps.get(1)?.as_str();
    Some(format!(
        "https://www.youtube.com/s/player/{id}/player_ias.vflset/en_US/base.js"
    ))
}

fn normalize_player_js_url(url: &str) -> String {
    if url.starts_with("http://") || url.starts_with("https://") {
        url.to_owned()
    } else if let Some(rest) = url.strip_prefix("//") {
        format!("https:{rest}")
    } else if let Some(rest) = url.strip_prefix('/') {
        format!("https://www.youtube.com/{rest}")
    } else {
        format!("https://www.youtube.com/{url}")
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn reads_ytcfg_and_player_js_url() {
        let watch = r#""INNERTUBE_API_KEY":"AIzaTest","INNERTUBE_CLIENT_VERSION":"2.2025","signatureTimestamp":19940,"jsUrl":"\/s\/player\/abc\/base.js""#;
        assert_eq!(
            ytcfg_string(watch, "INNERTUBE_API_KEY").as_deref(),
            Some("AIzaTest")
        );
        assert_eq!(signature_timestamp(watch), Some(19940));
        assert_eq!(
            normalize_player_js_url(&player_js_url(watch).unwrap()),
            "https://www.youtube.com/s/player/abc/base.js"
        );
    }

    #[test]
    fn web_player_payload_uses_web_client_and_po_token() {
        let payload = build_player_payload(
            "Hc-NN30nj0A",
            "2.20250312.04.00",
            Some("visitor-1"),
            Some("po-token"),
            19940,
        );
        assert_eq!(
            payload["context"]["client"]["clientName"].as_str(),
            Some("WEB")
        );
        assert_eq!(
            payload["context"]["client"]["visitorData"].as_str(),
            Some("visitor-1")
        );
        assert_eq!(
            payload["context"]["serviceIntegrityDimensions"]["poToken"].as_str(),
            Some("po-token")
        );
        assert_eq!(payload["videoId"].as_str(), Some("Hc-NN30nj0A"));
        assert_eq!(payload.as_object().map_or(0, |obj| obj.len()), 5);
    }

    #[test]
    fn reads_signature_timestamp_from_player_js() {
        assert_eq!(
            signature_timestamp_from_js("...SignatureTimestamp:19940,..."),
            Some(19940)
        );
        assert_eq!(
            signature_timestamp_from_js("...signatureTimestamp = 42;..."),
            Some(42)
        );
    }

    #[test]
    fn falls_back_to_player_id_when_js_url_missing() {
        let watch = r#"ytcfg.set({"PLAYER_CONFIG":{"player_id":"abcd1234"},"src":"/s/player/abcd1234/player_ias.vflset/en_US/base.js"});"#;
        assert!(player_js_url(watch).is_none());
        let url = fallback_player_js_url(watch).unwrap();
        assert_eq!(
            normalize_player_js_url(&url),
            "https://www.youtube.com/s/player/abcd1234/player_ias.vflset/en_US/base.js"
        );
    }

    #[test]
    fn replaces_existing_query_param_without_touching_others() {
        let url = "https://googlevideo.com/videoplayback?n=old&expire=123&cpn=abc";
        assert_eq!(query_param(url, "n").as_deref(), Some("old"));
        assert_eq!(
            set_query_param(url, "n", "new value"),
            "https://googlevideo.com/videoplayback?n=new+value&expire=123&cpn=abc"
        );
        assert_eq!(
            set_query_param("https://googlevideo.com/videoplayback", "n", "x"),
            "https://googlevideo.com/videoplayback?n=x"
        );
    }

    #[test]
    fn deciphers_signature_cipher_format() {
        struct FakeCipher;
        // Không cần JS thật cho test này: signatureCipher đã có `sig`.
        impl ChallengeSolver for FakeCipher {
            fn signature(&self, input: &str) -> Option<String> {
                Some(format!("signed-{input}"))
            }
            fn throttle(&self, _: &str) -> Option<String> {
                None
            }
        }
        fn run<C: ChallengeSolver>(cipher: &C) -> Value {
            let mut format = j!({
                "itag": 18,
                "signatureCipher": "url=https%3A%2F%2Fgooglevideo.com%2Fvideoplayback%3Fn%3Dold&sp=sig&s=raw&sig=done"
            });
            decipher_format(&mut format, cipher);
            format
        }
        let format = run(&FakeCipher);
        let url = json::str_key(Some(&format), "url");
        assert!(url.contains("sig=done"), "{url}");
        assert!(url.contains("n=old"), "{url}");
    }

    #[test]
    fn reads_embedded_watch_player_response() {
        let watch = r#"<script>var ytInitialPlayerResponse = {"playabilityStatus":{"status":"OK"},"streamingData":{"serverAbrStreamingUrl":"https://googlevideo.com/videoplayback"}};</script>"#;
        let root = initial_player_response(watch).expect("embedded response");
        assert!(is_playable(&root));
        assert_eq!(
            json::str_key(root.get("streamingData"), "serverAbrStreamingUrl"),
            "https://googlevideo.com/videoplayback"
        );
    }

    #[test]
    fn rejects_unplayable_player_response() {
        let root = j!({ "playabilityStatus": { "status": "UNPLAYABLE" } });
        assert!(!is_playable(&root));
    }
}
