//! HTTP tối giản dùng chung cho InnerTube/SponsorBlock/suggestions.
//! Dùng rustls nên không cần OpenSSL hay native-tls trên Android.

use once_cell::sync::Lazy;
use std::sync::atomic::{AtomicU64, Ordering};
use std::time::{Duration, SystemTime, UNIX_EPOCH};
use ureq::Agent;

pub const DESKTOP_USER_AGENT: &str =
    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36";
pub const IOS_USER_AGENT: &str =
    "com.google.ios.youtube/21.03.2 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)";
pub const ANDROID_USER_AGENT: &str =
    "com.google.android.youtube/21.03.36 (Linux; U; Android 15; VN) gzip";
pub const VISIONOS_USER_AGENT: &str =
    "com.google.visionos.youtube/1.04(RealityDevice17,1; U; CPU visionOS 26_6_0 like Mac OS X; VN)";

const NONCE_ALPHABET: &[u8] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";

static AGENT: Lazy<Agent> = Lazy::new(|| {
    ureq::AgentBuilder::new()
        .timeout_connect(Duration::from_secs(15))
        .timeout_read(Duration::from_secs(25))
        .timeout_write(Duration::from_secs(15))
        .build()
});

static NONCE_COUNTER: AtomicU64 = AtomicU64::new(0);

fn seed() -> u64 {
    let nanos = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_nanos() as u64)
        .unwrap_or(0);
    nanos
        ^ NONCE_COUNTER
            .fetch_add(1, Ordering::Relaxed)
            .wrapping_mul(0x9E37_79B9_7F4A_7C15)
}

pub fn random_token(length: usize) -> String {
    let mut x = seed() | 1;
    (0..length)
        .map(|_| {
            x ^= x << 13;
            x ^= x >> 7;
            x ^= x << 17;
            NONCE_ALPHABET[(x % NONCE_ALPHABET.len() as u64) as usize] as char
        })
        .collect()
}

pub fn content_playback_nonce() -> String {
    random_token(16)
}

pub fn t_parameter() -> String {
    random_token(12)
}

/// JSON POST giống `InnerTubeHttp.post`. `web_headers=false` dùng cho client app.
pub fn post_json(
    url: &str,
    body: &str,
    user_agent: &str,
    extra_headers: &[(&str, &str)],
    web_headers: bool,
) -> Option<String> {
    let mut request = AGENT.post(url);
    request = request
        .set("User-Agent", user_agent)
        .set("Content-Type", "application/json")
        .set("Accept", "application/json")
        .set("Accept-Language", "vi-VN,vi;q=0.9,en;q=0.8");

    if web_headers {
        request = request
            .set("Origin", "https://www.youtube.com")
            .set("Referer", "https://www.youtube.com/")
            .set("Cookie", "SOCS=CAI; CONSENT=YES+1");
    }
    for (key, value) in extra_headers {
        request = request.set(key, value);
    }

    match request.send_string(body) {
        Ok(response) => response.into_string().ok().filter(|s| !s.trim().is_empty()),
        Err(ureq::Error::Status(_, response)) => {
            let _ = response.into_string();
            None
        }
        Err(_) => None,
    }
}

pub fn get_text(url: &str, user_agent: &str) -> Option<String> {
    let request = AGENT
        .get(url)
        .set("User-Agent", user_agent)
        .set("Accept-Language", "vi-VN,vi;q=0.9,en;q=0.8")
        .set("Cookie", "SOCS=CAI; CONSENT=YES+1");
    match request.call() {
        Ok(response) => response.into_string().ok().filter(|s| !s.trim().is_empty()),
        Err(ureq::Error::Status(_, response)) => {
            let _ = response.into_string();
            None
        }
        Err(_) => None,
    }
}

/// GET có thêm header (dùng cho SponsorBlock/suggestions).
pub fn get_with_headers(url: &str, headers: &[(&str, &str)]) -> Option<String> {
    let mut request = AGENT
        .get(url)
        .set("User-Agent", DESKTOP_USER_AGENT)
        .set("Accept-Language", "vi-VN,vi;q=0.9,en;q=0.8");
    for (key, value) in headers {
        request = request.set(key, value);
    }
    match request.call() {
        Ok(response) => response.into_string().ok(),
        Err(ureq::Error::Status(404, _)) => Some(String::new()),
        Err(ureq::Error::Status(_, response)) => {
            let _ = response.into_string();
            None
        }
        Err(_) => None,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn nonce_has_url_safe_alphabet_and_length() {
        let cpn = content_playback_nonce();
        assert_eq!(cpn.len(), 16);
        assert!(cpn.bytes().all(|b| NONCE_ALPHABET.contains(&b)));
        assert_eq!(t_parameter().len(), 12);
    }
}
