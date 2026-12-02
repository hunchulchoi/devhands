#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
PLUGIN_JAR=$(ls "$ROOT"/libs/com.deveye.plugin_*.jar | head -1)
OUT="$ROOT/libs/extracted"
# keep user-supplied Oracle driver (not part of the DevEye plugin)
KEEP="$(mktemp -d)"
cp "$OUT"/ojdbc*.jar "$KEEP"/ 2>/dev/null || true
rm -rf "$OUT"
mkdir -p "$OUT/tmp"
unzip -qo "$PLUGIN_JAR" "lib/*" -d "$OUT/tmp"
mv "$OUT"/tmp/lib/*.jar "$OUT/"
rm -rf "$OUT/tmp"
cp "$KEEP"/ojdbc*.jar "$OUT"/ 2>/dev/null || true
rm -rf "$KEEP"
ls "$OUT"
