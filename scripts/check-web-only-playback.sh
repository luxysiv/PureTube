#!/usr/bin/env bash
# Reproduce the playback sourcing policy enforced by CI: only the WEB client
# may produce playable URLs; SABR-only sessions must go through rust-core/src/sabr.rs.
set -euo pipefail

status=0
sources=(
  rust-core/src/extractor.rs
  rust-core/src/http.rs
  rust-core/src/sabr.rs
  app/src/main/java/com/luxysiv/puretube/data/repository/InnerTubeSupport.kt
)

if grep -nE \
  'clientName[^]]*ANDROID|"ANDROID"|ANDROID_USER_AGENT|IOS_USER_AGENT|VISIONOS_USER_AGENT|android_direct_playback|android_player_payload' \
  "${sources[@]}"; then
  echo "Playback sourcing must not reference a non-WEB client." >&2
  status=1
fi

checks=(
  'rust-core/src/extractor.rs:"clientName": "WEB"'
  'rust-core/src/extractor.rs:crate::sabr::resolve_playback'
  'rust-core/src/sabr.rs:pb_bytes_field(&mut context, 2, token)'
  'rust-core/src/sabr.rs:application/vnd.yt-ump'
  'rust-core/src/lib.rs:mod sabr;'
)

for check in "${checks[@]}"; do
  file=${check%%:*}
  needle=${check#*:}
  if ! grep -Fq "$needle" "$file"; then
    echo "Missing WEB/SABR guard in $file: $needle" >&2
    status=1
  fi
done

exit "$status"
