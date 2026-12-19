//! Giải mã link play bằng JS engine nhúng (Boa).
//!
//! player.js của YouTube là một file minified khổng lồ, không thể eval trực tiếp
//! trong engine nhúng vì nó phụ thuộc DOM/window. Thay vào đó ta:
//!   1. Tìm tên hàm decipher (`s`) / throttle (`n`) bằng pattern giống yt-dlp.
//!   2. Cắt nguyên thân hàm bằng cân bằng ngoặc (`{...}`).
//!   3. Gom các object helper mà thân hàm gọi (`var Ap={...}`).
//!   4. Dựng script nhỏ gồm helper + hàm + một lần gọi rồi chạy bằng Boa.
//!
//! Cách này giữ nguyên thuật toán thật của YouTube thay vì tự đoán thứ tự
//! slice/swap/reverse trong Rust.

use boa_engine::{Context, Source};
use once_cell::sync::Lazy;
use regex::Regex;

static IDENT_CALL: Lazy<Regex> = Lazy::new(|| {
    Regex::new(r"([A-Za-z_$][A-Za-z0-9_$]*)\s*\.\s*[A-Za-z_$][A-Za-z0-9_$]*\s*\(").unwrap()
});
static DIRECT_CALL: Lazy<Regex> =
    Lazy::new(|| Regex::new(r"\b([A-Za-z_$][A-Za-z0-9_$]*)\s*\(").unwrap());

const BUILTIN_OBJECTS: &[&str] = &[
    "String",
    "Array",
    "Math",
    "Object",
    "JSON",
    "Number",
    "Boolean",
    "Date",
    "RegExp",
    "encodeURIComponent",
    "decodeURIComponent",
    "parseInt",
    "parseFloat",
];

/// Tìm tên hàm decipher chữ ký `s` trong player.js.
pub fn sig_function_name(js: &str) -> Option<String> {
    const PATTERNS: &[&str] = &[
        r"\b[cs]\s*&&\s*[adf]\.set\([^,]+\s*,\s*encodeURIComponent\s*\(\s*([a-zA-Z0-9$]+)\(",
        r"\bm=([a-zA-Z0-9$]{2,})\(decodeURIComponent\(h\.s\)\)",
        r"\bc&&\(c=([a-zA-Z0-9$]{2,})\(decodeURIComponent\(c\)\)",
        r#"(?:\b|[^a-zA-Z0-9$])([a-zA-Z0-9$]{2,})\s*=\s*function\(\s*a\s*\)\s*\{\s*a\s*=\s*a\.split\(\s*""\s*\)"#,
        r#"([a-zA-Z0-9$]+)\s*=\s*function\(\s*a\s*\)\s*\{\s*a\s*=\s*a\.split\(\s*""\s*\)"#,
        r#"["']signature["']\s*,\s*([a-zA-Z0-9$]+)\("#,
        r"\.sig\|\|([a-zA-Z0-9$]+)\(",
    ];
    for pattern in PATTERNS {
        if let Ok(re) = Regex::new(pattern) {
            if let Some(name) = re.captures(js).and_then(|c| c.get(1)) {
                let name = name.as_str().trim();
                if !name.is_empty() {
                    return Some(name.to_owned());
                }
            }
        }
    }
    None
}

/// Tìm tên hàm throttle `n`. Một số bản player gọi hàm qua phần tử của mảng;
/// khi đó ta resolve phần tử tương ứng luôn ở đây.
pub fn n_function_name(js: &str) -> Option<String> {
    // .get("n"))&&(b=nfunc(b) / b=narray[0](b)
    if let Ok(re) = Regex::new(r#"\.get\("n"\)\)&&\(b=([a-zA-Z0-9_$]+)(?:\[(\d+)\])?\([a-zA-Z]\)"#)
    {
        if let Some(caps) = re.captures(js) {
            if let Some(result) = resolve_candidate(js, &caps) {
                return Some(result);
            }
        }
    }

    // a.D&&(b=...,c=a.get(b))&&(c=narray[idx](c),a.set("n",c),...)
    if let Ok(re) = Regex::new(
        r#"\b[a-zA-Z0-9_$]+=([a-zA-Z0-9_$]+)(?:\[(\d+)\])?\([a-zA-Z]\),[a-zA-Z0-9_$]+\.set\("n","#,
    ) {
        if let Some(caps) = re.captures(js) {
            if let Some(result) = resolve_candidate(js, &caps) {
                return Some(result);
            }
        }
    }

    // Fallback: hàm n thường chứa chuỗi "enhanced_except_".
    if let Ok(re) =
        Regex::new(r";\s*([a-zA-Z0-9_$]+)\s*=\s*function\([^)]*\)\s*\{[^}]*enhanced_except_")
    {
        if let Some(name) = re.captures(js).and_then(|c| c.get(1)) {
            return Some(name.as_str().to_owned());
        }
    }
    None
}

fn resolve_candidate(js: &str, caps: &regex::Captures<'_>) -> Option<String> {
    let name = caps.get(1)?.as_str();
    match caps.get(2) {
        Some(idx) => array_function_name(js, name, idx.as_str().parse::<usize>().ok()?),
        None => Some(name.to_owned()),
    }
}

fn array_function_name(js: &str, array_name: &str, index: usize) -> Option<String> {
    let pattern = format!(
        r"(?:var|const|let)?\s*{}\s*=\s*\[",
        regex::escape(array_name)
    );
    let re = Regex::new(&pattern).ok()?;
    let m = re.find(js)?;
    let open = m.end() - 1;
    let end = balanced_end(js, open)?;
    let inner = &js[open + 1..end - 1];
    inner
        .split(',')
        .nth(index)
        .map(|item| {
            item.trim()
                .trim_matches(|c| c == '"' || c == '\'')
                .to_owned()
        })
        .filter(|s| !s.is_empty())
}

/// Gọi hàm JS đã trích xuất với một chuỗi đầu vào, trả về chuỗi kết quả.
pub fn call_function(js: &str, name: &str, input: &str) -> Option<String> {
    let (position, args, body) = function_source(js, name)?;
    let mut script = String::new();

    for dependency in collect_dependencies(js, &body, position, name, &args) {
        script.push_str(&dependency);
        script.push_str(";\n");
    }

    script.push_str("function __pt_run(");
    script.push_str(&args.join(","));
    script.push_str("){");
    script.push_str(&body);
    script.push_str("}\n");
    script.push_str("__pt_run(");
    script.push_str(&js_literal(input));
    script.push_str(");");

    let mut context = Context::default();
    let value = context.eval(Source::from_bytes(&script)).ok()?;
    let text = value.to_string(&mut context).ok()?.to_std_string_escaped();
    if text.is_empty() || text == "undefined" || text == "null" {
        None
    } else {
        Some(text)
    }
}

/// Gom các định nghĩa mà thân hàm cần: object helper (`Ap={...}`) và cả
/// function helper đứng riêng (`function X(a,b){...}` / `var X=function...`).
fn collect_dependencies(
    js: &str,
    body: &str,
    position: usize,
    target: &str,
    args: &[String],
) -> Vec<String> {
    let mut result: Vec<String> = Vec::new();
    let mut seen: Vec<String> = Vec::new();

    let mut push = |ident: &str, source: String, seen: &mut Vec<String>| {
        if seen.iter().any(|name| name == ident) {
            return;
        }
        seen.push(ident.to_owned());
        result.push(source);
    };

    for caps in IDENT_CALL.captures_iter(body) {
        let Some(helper) = caps.get(1) else {
            continue;
        };
        let helper = helper.as_str();
        if BUILTIN_OBJECTS.contains(&helper)
            || helper == target
            || args.iter().any(|a| a.as_str() == helper)
        {
            continue;
        }
        if let Some(source) = object_source(js, helper, position) {
            push(helper, format!("var {helper}={source}"), &mut seen);
        }
    }

    for caps in DIRECT_CALL.captures_iter(body) {
        let Some(helper) = caps.get(1) else {
            continue;
        };
        let helper = helper.as_str();
        if BUILTIN_OBJECTS.contains(&helper)
            || helper == target
            || args.iter().any(|a| a.as_str() == helper)
        {
            continue;
        }
        if let Some((_, helper_args, helper_body)) = function_source(js, helper) {
            push(
                helper,
                format!(
                    "function {helper}({}){{{helper_body}}}",
                    helper_args.join(",")
                ),
                &mut seen,
            );
        }
    }

    result
}

fn js_literal(input: &str) -> String {
    serde_json::to_string(input).unwrap_or_else(|_| "\"\"".to_owned())
}

/// Trích `(vị trí, danh sách tham số, thân hàm)` của một function declaration.
fn function_source(js: &str, name: &str) -> Option<(usize, Vec<String>, String)> {
    let pattern = format!(
        r"(?:function\s+{n}|[{{;,]\s*{n}\s*=\s*function|(?:var|const|let)\s+{n}\s*=\s*function)\s*\((?P<args>[^)]*)\)\s*\{{",
        n = regex::escape(name),
    );
    let re = Regex::new(&pattern).ok()?;
    let caps = re.captures(js)?;
    let m = caps.get(0)?;
    let open = m.end() - 1;
    let end = balanced_end(js, open)?;
    let args = caps
        .name("args")
        .map(|a| {
            a.as_str()
                .split(',')
                .map(str::trim)
                .filter(|s| !s.is_empty())
                .map(str::to_owned)
                .collect()
        })
        .unwrap_or_default();
    Some((m.start(), args, js[open + 1..end - 1].to_owned()))
}

/// Lấy object literal `{...}` gần nhất trước `before` (hoặc object đầu tiên).
fn object_source(js: &str, name: &str, before: usize) -> Option<String> {
    let pattern = format!(r"(?:var|const|let)?\s*{}\s*=\s*\{{", regex::escape(name));
    let re = Regex::new(&pattern).ok()?;
    let mut best: Option<(usize, String)> = None;
    for m in re.find_iter(js) {
        let open = m.end() - 1;
        let Some(end) = balanced_end(js, open) else {
            continue;
        };
        if m.start() > before {
            continue;
        }
        best = Some((m.start(), js[open..end].to_owned()));
    }
    if best.is_none() {
        if let Some(m) = re.find(js) {
            let open = m.end() - 1;
            if let Some(end) = balanced_end(js, open) {
                best = Some((m.start(), js[open..end].to_owned()));
            }
        }
    }
    best.map(|(_, source)| source)
}

/// Tìm vị trí đóng của ngoặc mở tại `open`, bỏ qua chuỗi/literal bên trong.
fn balanced_end(src: &str, open: usize) -> Option<usize> {
    let bytes = src.as_bytes();
    let opener = *bytes.get(open)?;
    let closer = match opener {
        b'{' => b'}',
        b'[' => b']',
        b'(' => b')',
        _ => return None,
    };
    let mut depth = 0i32;
    let mut quote: Option<u8> = None;
    let mut escaped = false;
    let mut index = open;
    while index < bytes.len() {
        let byte = bytes[index];
        if let Some(q) = quote {
            if escaped {
                escaped = false;
            } else if byte == b'\\' {
                escaped = true;
            } else if byte == q {
                quote = None;
            }
            index += 1;
            continue;
        }
        match byte {
            b'\'' | b'"' | b'`' => quote = Some(byte),
            b if b == opener => depth += 1,
            b if b == closer => {
                depth -= 1;
                if depth == 0 {
                    return Some(index + 1);
                }
            }
            _ => {}
        }
        index += 1;
    }
    None
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn finds_sig_and_n_function_names() {
        let js = r#"...c&&(c=Ab3(decodeURIComponent(c)),a.set("sig",c))...a.get("n"))&&(b=Qf4(b),a.set("n",b))..."#;
        assert_eq!(sig_function_name(js).as_deref(), Some("Ab3"));
        assert_eq!(n_function_name(js).as_deref(), Some("Qf4"));
    }

    #[test]
    fn resolves_n_function_from_array() {
        let js = r#"var $L=[Zx,Cv];a.get("n"))&&(b=$L[1](b),a.set("n",b))"#;
        assert_eq!(n_function_name(js).as_deref(), Some("Cv"));
    }

    #[test]
    fn runs_extracted_decipher_with_helper_object() {
        let js = r#"
var Hp={Y:function(a,b){a.splice(0,b)},R:function(a,b){var c=a[0];a[0]=a[b%a.length];a[b%a.length]=c}};
function Ab3(a){a=a.split("");Hp.Y(a,1);Hp.R(a,2);return a.join("")}
"#;
        let result = call_function(js, "Ab3", "abcd").expect("decipher should run");
        assert_eq!(result, "dcb");
    }

    #[test]
    fn runs_decipher_with_standalone_function_helper() {
        let js = r#"
function Rotate(a,b){return a.slice(b).concat(a.slice(0,b))}
function Sig(a){a=a.split("");a=Rotate(a,1);return a.join("")}
"#;
        let result = call_function(js, "Sig", "abcd").expect("decipher should run");
        assert_eq!(result, "bcda");
    }

    #[test]
    fn balanced_end_ignores_braces_in_strings() {
        let src = r#"function f(){ return "}{"; }"#;
        let open = src.find('{').unwrap();
        let end = balanced_end(src, open).unwrap();
        assert_eq!(&src[open..end], r#"{ return "}{"; }"#);
    }
}
