#!/usr/bin/env bash
# Скачивает все 9 официальных весов Maia (CSSLab, релиз v1.0) в assets приложения.
# Использование: bash scripts/download-maia-weights.sh
set -euo pipefail

cd "$(dirname "$0")/.."
DEST="app/src/main/assets/maia"
mkdir -p "$DEST"
BASE="https://github.com/CSSLab/maia-chess/releases/download/v1.0"

for rating in 1100 1200 1300 1400 1500 1600 1700 1800 1900; do
  file="maia-${rating}.pb.gz"
  echo "Downloading $file ..."
  curl -fL --retry 3 -o "$DEST/$file" "$BASE/$file"
done

echo "SHA256:" | tee "$DEST/weights-manifest.txt"
(cd "$DEST" && sha256sum maia-*.pb.gz | tee -a weights-manifest.txt)
echo "Done: $(ls "$DEST"/*.pb.gz | wc -l) weight files"
