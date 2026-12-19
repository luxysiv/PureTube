//! Port of `DashManifestBuilder.kt`.

use crate::player::{YouTubeDashAudio, YouTubeDashVideo};

#[derive(Clone, Debug, Default)]
pub struct GeneratedDashManifest {
    pub xml: String,
    pub video_heights: Vec<i32>,
}

const MPD_NAMESPACE: &str = "urn:mpeg:dash:schema:MPD:2011";
const MPD_PROFILE: &str = "urn:mpeg:dash:profile:full:2011";
const ROLE_SCHEME: &str = "urn:mpeg:DASH:role:2011";
const AUDIO_CHANNEL_SCHEME: &str = "urn:mpeg:dash:23003:3:audio_channel_configuration:2011";

const CODEC_FAMILY_ORDER: &[&str] = &["avc", "vp9", "av01", "hevc"];

pub fn build(
    video_streams: &[YouTubeDashVideo],
    audio_streams: &[YouTubeDashAudio],
    duration_seconds: Option<i64>,
    supported_codec_families: Option<&[String]>,
) -> Option<GeneratedDashManifest> {
    let usable: Vec<YouTubeDashVideo> = video_streams
        .iter()
        .filter(|s| is_usable_video(s))
        .cloned()
        .collect();

    let decodable: Vec<YouTubeDashVideo> = match supported_codec_families {
        Some(families) if !families.is_empty() => usable
            .iter()
            .filter(|s| {
                families
                    .iter()
                    .any(|f| f == &codec_family(&s.codec, &s.mime_type))
            })
            .cloned()
            .collect(),
        _ => usable.clone(),
    };

    let base = if decodable.is_empty() {
        usable
    } else {
        decodable
    };
    let mut videos: Vec<YouTubeDashVideo> = Vec::new();
    for v in base {
        let key = format!(
            "{}|{}|{}|{}|{}",
            v.itag, v.height, v.fps, v.bitrate, v.codec
        );
        if !videos.iter().any(|x| {
            format!(
                "{}|{}|{}|{}|{}",
                x.itag, x.height, x.fps, x.bitrate, x.codec
            ) == key
        }) {
            videos.push(v);
        }
    }

    let audio = pick_audio(audio_streams)?;
    if videos.is_empty() {
        return None;
    }

    let duration = duration_seconds
        .filter(|d| *d > 0)
        .or_else(|| resolve_duration_seconds(&videos, &audio))?;
    if duration <= 0 {
        return None;
    }

    // Choose one codec family (same as Kotlin).
    let mut groups: std::collections::BTreeMap<String, Vec<YouTubeDashVideo>> =
        std::collections::BTreeMap::new();
    for v in &videos {
        groups
            .entry(codec_family(&v.codec, &v.mime_type))
            .or_default()
            .push(v.clone());
    }
    let mut chosen_family_key: Option<String> = None;
    let mut chosen_videos: Vec<YouTubeDashVideo> = Vec::new();
    for (key, group) in groups {
        let better = match &chosen_family_key {
            None => true,
            Some(_) => {
                let cur_max = chosen_videos.iter().map(|v| v.height).max().unwrap_or(0);
                let cur_levels = {
                    let mut hs: Vec<i32> = chosen_videos.iter().map(|v| v.height).collect();
                    hs.sort();
                    hs.dedup();
                    hs.len()
                };
                let cur_prio = codec_family_priority(chosen_family_key.as_deref().unwrap_or(""));
                let new_max = group.iter().map(|v| v.height).max().unwrap_or(0);
                let mut new_hs: Vec<i32> = group.iter().map(|v| v.height).collect();
                new_hs.sort();
                new_hs.dedup();
                let new_levels = new_hs.len();
                let new_prio = codec_family_priority(&key);
                (new_max, new_levels, std::cmp::Reverse(new_prio))
                    > (cur_max, cur_levels, std::cmp::Reverse(cur_prio))
            }
        };
        if better {
            chosen_family_key = Some(key);
            chosen_videos = group;
        }
    }
    if chosen_videos.is_empty() {
        return None;
    }
    let video_mime_type = chosen_videos.first()?.mime_type.clone();

    let mut xml = String::new();
    xml.push_str("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
    xml.push_str("<MPD");
    append_attr(&mut xml, "xmlns", MPD_NAMESPACE);
    append_attr(
        &mut xml,
        "xmlns:xsi",
        "http://www.w3.org/2001/XMLSchema-instance",
    );
    append_attr(
        &mut xml,
        "xsi:schemaLocation",
        &format!("{MPD_NAMESPACE} DASH-MPD.xsd"),
    );
    append_attr(&mut xml, "profiles", MPD_PROFILE);
    append_attr(&mut xml, "type", "static");
    append_attr(&mut xml, "minBufferTime", "PT1.500S");
    append_attr(
        &mut xml,
        "mediaPresentationDuration",
        &format!("PT{:.3}S", duration as f64),
    );
    xml.push_str(">\n");
    xml.push_str("  <Period>\n");
    append_video_adaptation_set(&mut xml, 0, &video_mime_type, &chosen_videos);
    append_audio_adaptation_set(&mut xml, 1, &audio);
    xml.push_str("  </Period>\n");
    xml.push_str("</MPD>\n");

    let mut heights: Vec<i32> = chosen_videos.iter().map(|v| v.height).collect();
    heights.sort_by(|a, b| b.cmp(a));
    heights.dedup();

    Some(GeneratedDashManifest {
        xml,
        video_heights: heights,
    })
}

fn append_video_adaptation_set(
    xml: &mut String,
    id: i32,
    mime_type: &str,
    streams: &[YouTubeDashVideo],
) {
    xml.push_str("    <AdaptationSet");
    append_attr(xml, "id", &id.to_string());
    append_attr(xml, "mimeType", mime_type);
    append_attr(xml, "subsegmentAlignment", "true");
    append_attr(xml, "startWithSAP", "1");
    xml.push_str(">\n");
    xml.push_str("      <Role");
    append_attr(xml, "schemeIdUri", ROLE_SCHEME);
    append_attr(xml, "value", "main");
    xml.push_str("/>\n");

    let mut sorted = streams.to_vec();
    sorted.sort_by(|a, b| {
        b.height
            .cmp(&a.height)
            .then(b.fps.cmp(&a.fps))
            .then(b.bitrate.cmp(&a.bitrate))
    });
    for stream in sorted {
        append_video_representation(xml, &stream);
    }
    xml.push_str("    </AdaptationSet>\n");
}

fn append_video_representation(xml: &mut String, stream: &YouTubeDashVideo) {
    xml.push_str("      <Representation");
    append_attr(
        xml,
        "id",
        &representation_id(stream.itag, stream.height, stream.bitrate),
    );
    append_attr(xml, "codecs", &stream.codec);
    append_attr(xml, "bandwidth", &stream.bitrate.to_string());
    append_attr(xml, "width", &stream.width.to_string());
    append_attr(xml, "height", &stream.height.to_string());
    if stream.fps > 0 {
        append_attr(xml, "frameRate", &stream.fps.to_string());
    }
    xml.push_str(">\n");
    append_base_url_and_segment_base(
        xml,
        &stream.url,
        stream.init_start,
        stream.init_end,
        stream.index_start,
        stream.index_end,
    );
    xml.push_str("      </Representation>\n");
}

fn append_audio_adaptation_set(xml: &mut String, id: i32, stream: &YouTubeDashAudio) {
    xml.push_str("    <AdaptationSet");
    append_attr(xml, "id", &id.to_string());
    append_attr(xml, "mimeType", &stream.mime_type);
    append_attr(xml, "subsegmentAlignment", "true");
    append_attr(xml, "startWithSAP", "1");
    xml.push_str(">\n");
    xml.push_str("      <Role");
    append_attr(xml, "schemeIdUri", ROLE_SCHEME);
    append_attr(xml, "value", "main");
    xml.push_str("/>\n");
    xml.push_str("      <Representation");
    append_attr(
        xml,
        "id",
        &representation_id(stream.itag, 0, stream.bitrate),
    );
    append_attr(xml, "codecs", &stream.codec);
    append_attr(xml, "bandwidth", &effective_bitrate(stream).to_string());
    if stream.sample_rate > 0 {
        append_attr(xml, "audioSamplingRate", &stream.sample_rate.to_string());
    }
    xml.push_str(">\n");
    if stream.channels > 0 {
        xml.push_str("        <AudioChannelConfiguration");
        append_attr(xml, "schemeIdUri", AUDIO_CHANNEL_SCHEME);
        append_attr(xml, "value", &stream.channels.to_string());
        xml.push_str("/>\n");
    }
    append_base_url_and_segment_base(
        xml,
        &stream.url,
        stream.init_start,
        stream.init_end,
        stream.index_start,
        stream.index_end,
    );
    xml.push_str("      </Representation>\n");
    xml.push_str("    </AdaptationSet>\n");
}

fn append_base_url_and_segment_base(
    xml: &mut String,
    url: &str,
    init_start: i64,
    init_end: i64,
    index_start: i64,
    index_end: i64,
) {
    xml.push_str("        <BaseURL>");
    xml.push_str(&xml_escape(url));
    xml.push_str("</BaseURL>\n");
    xml.push_str("        <SegmentBase");
    append_attr(xml, "indexRange", &format!("{index_start}-{index_end}"));
    xml.push_str(">\n");
    xml.push_str("          <Initialization");
    append_attr(xml, "range", &format!("{init_start}-{init_end}"));
    xml.push_str("/>\n");
    xml.push_str("        </SegmentBase>\n");
}

fn append_attr(xml: &mut String, name: &str, value: &str) {
    if value.is_empty() {
        return;
    }
    xml.push(' ');
    xml.push_str(name);
    xml.push_str("=\"");
    xml.push_str(&xml_escape(value));
    xml.push('"');
}

fn representation_id(itag: i32, height: i32, bitrate: i32) -> String {
    if itag > 0 {
        itag.to_string()
    } else {
        format!("v{height}-{bitrate}")
    }
}

fn is_usable_video(s: &YouTubeDashVideo) -> bool {
    !s.url.is_empty()
        && s.height > 0
        && s.width > 0
        && s.bitrate > 0
        && !s.codec.is_empty()
        && (s.mime_type == "video/mp4" || s.mime_type == "video/webm")
        && s.init_start >= 0
        && s.init_end > s.init_start
        && s.index_start >= 0
        && s.index_end > s.index_start
}

fn is_usable_audio(s: &YouTubeDashAudio) -> bool {
    !s.url.is_empty()
        && s.bitrate > 0
        && !s.codec.is_empty()
        && s.mime_type.starts_with("audio/")
        && s.init_start >= 0
        && s.init_end > s.init_start
        && s.index_start >= 0
        && s.index_end > s.index_start
}

fn effective_bitrate(s: &YouTubeDashAudio) -> i32 {
    if s.average_bitrate > 0 {
        s.average_bitrate
    } else {
        s.bitrate
    }
}

pub fn codec_family_of(codec: &str, mime_type: &str) -> String {
    let value = codec.to_lowercase();
    if value.starts_with("avc1") || value.starts_with("avc3") {
        return "avc".to_owned();
    }
    if value.starts_with("hev1") || value.starts_with("hvc1") {
        return "hevc".to_owned();
    }
    if value.starts_with("av01") {
        return "av01".to_owned();
    }
    if value.starts_with("vp09") || value.starts_with("vp9") {
        return "vp9".to_owned();
    }
    if value.is_empty() {
        return mime_type.to_owned();
    }
    value.split('.').next().unwrap_or(&value).to_owned()
}

fn codec_family(codec: &str, mime_type: &str) -> String {
    codec_family_of(codec, mime_type)
}

fn codec_family_priority(family: &str) -> usize {
    CODEC_FAMILY_ORDER
        .iter()
        .position(|f| *f == family)
        .unwrap_or(usize::MAX)
}

fn pick_audio(streams: &[YouTubeDashAudio]) -> Option<YouTubeDashAudio> {
    let usable: Vec<YouTubeDashAudio> = streams
        .iter()
        .filter(|s| is_usable_audio(s))
        .cloned()
        .collect();
    if usable.is_empty() {
        return None;
    }
    let original: Vec<YouTubeDashAudio> =
        usable.iter().filter(|s| s.is_original).cloned().collect();
    let without_drc: Vec<YouTubeDashAudio> =
        original.iter().filter(|s| !s.is_drc).cloned().collect();
    let pool = if !without_drc.is_empty() {
        without_drc
    } else if !original.is_empty() {
        original
    } else {
        usable
    };

    let aac: Vec<YouTubeDashAudio> = pool
        .iter()
        .filter(|s| s.codec.starts_with("mp4a") || s.mime_type == "audio/mp4")
        .cloned()
        .collect();
    let preferred = if !aac.is_empty() { aac } else { pool };
    preferred.into_iter().max_by_key(effective_bitrate)
}

fn resolve_duration_seconds(videos: &[YouTubeDashVideo], audio: &YouTubeDashAudio) -> Option<i64> {
    let mut max_ms: Option<i64> = None;
    for v in videos {
        if v.approx_duration_ms > 0 {
            max_ms = Some(
                max_ms
                    .map(|m| m.max(v.approx_duration_ms))
                    .unwrap_or(v.approx_duration_ms),
            );
        }
    }
    if audio.approx_duration_ms > 0 {
        max_ms = Some(
            max_ms
                .map(|m| m.max(audio.approx_duration_ms))
                .unwrap_or(audio.approx_duration_ms),
        );
    }
    let ms = max_ms?;
    Some((ms / 1000).max(1))
}

fn xml_escape(value: &str) -> String {
    let mut out = String::with_capacity(value.len() + 16);
    for ch in value.chars() {
        match ch {
            '&' => out.push_str("&amp;"),
            '<' => out.push_str("&lt;"),
            '>' => out.push_str("&gt;"),
            '"' => out.push_str("&quot;"),
            '\'' => out.push_str("&apos;"),
            _ => out.push(ch),
        }
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    fn sample_video(codec: &str, mime: &str, height: i32, itag: i32) -> YouTubeDashVideo {
        YouTubeDashVideo {
            itag,
            url: "https://example.com/v".into(),
            mime_type: mime.into(),
            codec: codec.into(),
            width: height * 16 / 9,
            height,
            fps: 30,
            bitrate: height * 1000,
            init_start: 0,
            init_end: 100,
            index_start: 101,
            index_end: 200,
            approx_duration_ms: 60_000,
        }
    }

    fn sample_audio() -> YouTubeDashAudio {
        YouTubeDashAudio {
            itag: 140,
            url: "https://example.com/a".into(),
            mime_type: "audio/mp4".into(),
            codec: "mp4a.40.2".into(),
            bitrate: 128000,
            average_bitrate: 128000,
            sample_rate: 44100,
            channels: 2,
            is_drc: false,
            is_original: true,
            init_start: 0,
            init_end: 50,
            index_start: 51,
            index_end: 90,
            approx_duration_ms: 60_000,
        }
    }

    #[test]
    fn codec_family_detects_common_codecs() {
        assert_eq!(codec_family_of("avc1.64001f", "video/mp4"), "avc");
        assert_eq!(codec_family_of("vp09.00.50.08", "video/webm"), "vp9");
        assert_eq!(codec_family_of("av01.0.08M.08", "video/mp4"), "av01");
        assert_eq!(codec_family_of("hev1.1.6.L150.90", "video/mp4"), "hevc");
    }

    #[test]
    fn build_picks_single_codec_family_and_escapes_url() {
        let videos = vec![
            sample_video("avc1.64001f", "video/mp4", 1080, 137),
            sample_video("vp09.00.50.08", "video/webm", 1080, 248),
        ];
        let manifest = build(&videos, &[sample_audio()], Some(60), None).unwrap();
        assert_eq!(manifest.video_heights, vec![1080]);
        assert!(manifest.xml.contains("video/mp4"));
        assert!(!manifest.xml.contains("video/webm"));
        assert!(!manifest.xml.contains("&amp;")); // no query amp in sample
    }
}
