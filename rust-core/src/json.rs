//! Tiện ích đọc JSON YouTube tương đương `InnerTubeSupport.InnerTubeJson`.

use serde_json::Value;

pub fn parse_object(raw: Option<&str>) -> Option<Value> {
    let raw = raw?;
    if raw.trim().is_empty() {
        return None;
    }
    serde_json::from_str(raw).ok()
}

pub fn obj<'a>(value: Option<&'a Value>, key: &str) -> Option<&'a Value> {
    value?.as_object()?.get(key)
}

pub fn str_of(value: Option<&Value>) -> String {
    match value {
        Some(Value::String(s)) => s.clone(),
        Some(Value::Number(n)) => n.to_string(),
        Some(Value::Bool(b)) => b.to_string(),
        _ => String::new(),
    }
}

pub fn str_key(value: Option<&Value>, key: &str) -> String {
    str_of(obj(value, key)).trim().to_owned()
}

pub fn i64_key(value: Option<&Value>, key: &str) -> i64 {
    match obj(value, key) {
        Some(Value::String(s)) => s.parse::<i64>().unwrap_or(0),
        Some(Value::Number(n)) => n.as_i64().unwrap_or(0),
        _ => 0,
    }
}

pub fn bool_key(value: Option<&Value>, key: &str) -> bool {
    matches!(obj(value, key), Some(Value::Bool(true)))
}

pub fn array_key<'a>(value: Option<&'a Value>, key: &str) -> Vec<&'a Value> {
    obj(value, key)
        .and_then(Value::as_array)
        .map(|a| a.iter().collect())
        .unwrap_or_default()
}

/// `runs[].text` > `content` > `simpleText`, giống Kotlin `text()`.
pub fn text(value: Option<&Value>) -> Option<String> {
    let value = value?;
    if let Some(runs) = value.get("runs").and_then(Value::as_array) {
        let joined: String = runs
            .iter()
            .filter_map(|run| run.get("text").and_then(Value::as_str))
            .collect();
        let joined = joined.trim();
        if !joined.is_empty() {
            return Some(joined.to_owned());
        }
    }
    let content = value
        .get("content")
        .and_then(Value::as_str)
        .unwrap_or("")
        .trim();
    if !content.is_empty() {
        return Some(content.to_owned());
    }
    let simple = value
        .get("simpleText")
        .and_then(Value::as_str)
        .unwrap_or("")
        .trim();
    if simple.is_empty() {
        None
    } else {
        Some(simple.to_owned())
    }
}

pub fn normalize_url(url: &str) -> String {
    let trimmed = url.trim();
    if trimmed.starts_with("//") {
        format!("https:{trimmed}")
    } else {
        trimmed.to_owned()
    }
}

pub fn absolute_url(url: &str) -> String {
    normalize_url(url)
}

/// Ảnh có diện tích lớn nhất trong `thumbnails` / `sources`.
pub fn best_thumbnail_url(value: Option<&Value>) -> String {
    let Some(value) = value else {
        return String::new();
    };
    let direct = str_key(Some(value), "url");
    let candidates = value
        .get("thumbnails")
        .or_else(|| value.get("sources"))
        .and_then(Value::as_array);

    let Some(candidates) = candidates else {
        return normalize_url(&direct);
    };

    let mut best_url = String::new();
    let mut best_area = -1i64;
    for item in candidates {
        let url = str_key(Some(item), "url");
        if url.is_empty() {
            continue;
        }
        let area = i64_key(Some(item), "width").saturating_mul(i64_key(Some(item), "height"));
        if area >= best_area {
            best_url = url;
            best_area = area;
        }
    }
    normalize_url(&best_url)
}

/// Tìm mọi object có khóa [name] ở bất kỳ độ sâu nào.
pub fn objects_named<'a>(root: &'a Value, name: &str) -> Vec<&'a Value> {
    fn scan<'a>(node: &'a Value, name: &str, out: &mut Vec<&'a Value>) {
        match node {
            Value::Object(map) => {
                if let Some(found) = map.get(name) {
                    out.push(found);
                }
                for (_, child) in map {
                    scan(child, name, out);
                }
            }
            Value::Array(items) => {
                for child in items {
                    scan(child, name, out);
                }
            }
            _ => {}
        }
    }
    let mut out = Vec::new();
    scan(root, name, &mut out);
    out
}

pub fn first_object_named<'a>(root: &'a Value, name: &str) -> Option<&'a Value> {
    objects_named(root, name).into_iter().next()
}

pub fn range(value: Option<&Value>, key: &str) -> Option<(i64, i64)> {
    let range = obj(value, key)?;
    let start = str_key(Some(range), "start").parse::<i64>().ok()?;
    let end = str_key(Some(range), "end").parse::<i64>().ok()?;
    Some((start, end))
}

pub fn mime_base(mime_type: &str) -> &str {
    mime_type.split(';').next().unwrap_or("").trim()
}

pub fn mime_codec(mime_type: &str) -> String {
    if let Some(start) = mime_type.find("codecs=\"") {
        let rest = &mime_type[start + "codecs=\"".len()..];
        if let Some(end) = rest.find('"') {
            return rest[..end].trim().to_owned();
        }
    }
    mime_type
        .split_once("codecs=")
        .map(|(_, rest)| rest.trim().trim_matches('"').to_owned())
        .unwrap_or_default()
}

/// Số kiểu YouTube tiếng Việt: `1.834.597.073`, `1,8 T`, `671 N`, `2,4 Tr`.
pub fn parse_count(value: Option<&str>) -> u64 {
    let raw = value.unwrap_or("").trim();
    if raw.is_empty() {
        return 0;
    }

    let bytes = raw.as_bytes();
    let start = match bytes.iter().position(|b| b.is_ascii_digit()) {
        Some(pos) => pos,
        None => return 0,
    };
    let mut end = start;
    while end < bytes.len()
        && (bytes[end].is_ascii_digit() || bytes[end] == b'.' || bytes[end] == b',')
    {
        end += 1;
    }
    let number_text = &raw[start..end];
    let rest = raw[end..].trim_start().to_lowercase();

    const SUFFIXES: [(&str, u64); 7] = [
        ("tỷ", 1_000_000_000),
        ("triệu", 1_000_000),
        ("tr", 1_000_000),
        ("nghìn", 1_000),
        ("n", 1_000),
        ("k", 1_000),
        ("t", 1_000_000_000),
    ];

    for (suffix, multiplier) in SUFFIXES {
        if let Some(rest_after) = rest.strip_prefix(suffix) {
            if rest_after
                .chars()
                .next()
                .map(|c| c.is_alphabetic())
                .unwrap_or(false)
            {
                continue;
            }
            let normalized = if number_text.contains(',') {
                number_text.replace('.', "").replace(',', ".")
            } else if looks_like_grouped(number_text) {
                number_text.replace('.', "")
            } else {
                number_text.to_owned()
            };
            return normalized
                .parse::<f64>()
                .map(|n| (n * multiplier as f64) as u64)
                .unwrap_or(0);
        }
    }

    raw.chars()
        .filter(|c| c.is_ascii_digit())
        .collect::<String>()
        .parse::<u64>()
        .unwrap_or(0)
}

fn looks_like_grouped(value: &str) -> bool {
    let mut parts = value.split('.');
    let first = parts.next().unwrap_or("");
    if first.is_empty() || first.len() > 3 || !first.chars().all(|c| c.is_ascii_digit()) {
        return false;
    }
    let mut count = 0;
    for part in parts {
        count += 1;
        if part.len() != 3 || !part.chars().all(|c| c.is_ascii_digit()) {
            return false;
        }
    }
    count > 0
}

/// `1:02:03` / `4:05` → giây.
pub fn duration_seconds(text: Option<&str>) -> i64 {
    let Some(text) = text else { return 0 };
    let parts: Vec<&str> = text.trim().split(':').collect();
    if parts.is_empty() || parts.len() > 3 {
        return 0;
    }
    let mut total = 0i64;
    for part in parts {
        let Ok(value) = part.parse::<i64>() else {
            return 0;
        };
        total = total.saturating_mul(60).saturating_add(value);
    }
    total
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn text_reads_runs_content_and_simple() {
        let raw = r#"{"runs":[{"text":"Hello "},{"text":"world"}]}"#;
        let root = parse_object(Some(raw)).unwrap();
        assert_eq!(text(Some(&root)).as_deref(), Some("Hello world"));

        let raw = r#"{"content":"New renderer"}"#;
        let root = parse_object(Some(raw)).unwrap();
        assert_eq!(text(Some(&root)).as_deref(), Some("New renderer"));
    }

    #[test]
    fn parses_vietnamese_counts() {
        assert_eq!(parse_count(Some("1.834.597.073")), 1_834_597_073);
        assert_eq!(parse_count(Some("1,8 T")), 1_800_000_000);
        assert_eq!(parse_count(Some("671 N")), 671_000);
        assert_eq!(parse_count(Some("2,4 triệu")), 2_400_000);
        assert_eq!(parse_count(Some("không có số")), 0);
    }

    #[test]
    fn duration_and_mime_helpers() {
        assert_eq!(duration_seconds(Some("1:02:03")), 3723);
        assert_eq!(duration_seconds(Some("4:05")), 245);
        assert_eq!(mime_base("video/mp4; codecs=\"avc1.42E01E\""), "video/mp4");
        assert_eq!(
            mime_codec("video/mp4; codecs=\"avc1.42E01E\""),
            "avc1.42E01E"
        );
    }
}
