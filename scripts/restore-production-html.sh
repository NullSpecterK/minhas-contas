#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
PARTS="$ROOT/source-backup"
OUT="$ROOT/index.html"
cat "$PARTS"/index.html.gz.b64.part-* | base64 --decode | gzip --decompress --stdout > "$OUT"
echo "HTML restaurado em $OUT"
