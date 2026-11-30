#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
PLUGIN_JAR=$(ls "$ROOT"/libs/com.deveye.plugin_*.jar | head -1)
OUT="$ROOT/libs/extracted"
rm -rf "$OUT"
mkdir -p "$OUT/tmp"
unzip -qo "$PLUGIN_JAR" "lib/*" -d "$OUT/tmp"
mv "$OUT"/tmp/lib/*.jar "$OUT/"
rm -rf "$OUT/tmp"
ls "$OUT"
