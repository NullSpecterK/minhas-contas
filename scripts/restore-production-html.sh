#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
PARTS="$ROOT/source-backup"
OUT="$ROOT/index.html"
TMP="$(mktemp "${TMPDIR:-/tmp}/minhas-contas.XXXXXX.html")"
trap 'rm -f "$TMP"' EXIT

cat "$PARTS"/index.html.gz.b64.part-* | base64 --decode | gzip --decompress --stdout > "$TMP"
echo "4e5ad2e08308b7e7b00f2cf9051636aabf583a8a59c805a8863274ab13f26fac  $TMP" | sha256sum --check --status
mv "$TMP" "$OUT"
trap - EXIT

echo "HTML restaurado e verificado: $OUT (168155 bytes)"
