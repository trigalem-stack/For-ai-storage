#!/data/data/com.termux/files/usr/bin/bash
set -e

ROOT="$(cd "$(dirname "$0")" && pwd)"
ENGINE_DIR="$ROOT/chessbot_data/engine_lite"
VERSION="v19.0.2"
RELEASE="https://github.com/nmrugg/stockfish.js/releases/download/$VERSION"

pkg update
pkg install -y python python-pillow termux-api nodejs-lts curl android-tools
python -m pip install -r "$ROOT/requirements.txt"
mkdir -p "$ENGINE_DIR"

# Stockfish.js Lite is a compact (~1.7 MB total) WASM engine. The JS launcher
# and its matching WASM file must stay together; don't download just one file.
curl -fL "$RELEASE/stockfish-19-lite.js" -o "$ENGINE_DIR/stockfish-19-lite.js"
curl -fL "$RELEASE/stockfish-19-lite.wasm" -o "$ENGINE_DIR/stockfish-19-lite.wasm"
chmod +x "$ROOT/chess_float.sh" "$ROOT/chess_popup.sh" "$ROOT/chess_notifications.sh" "$ROOT/adb_pair.sh"

echo
echo "Установка завершена: Stockfish.js Lite v19.0.2, 4 потока."
echo "Сначала подключи локальный ADB (Wireless debugging):"
printf 'bash %s/adb_pair.sh\n' "$ROOT"
echo "Установи Termux:Float из того же источника, открой его и в плавающем терминале выполни:"
printf 'cd %s && bash ./chess_float.sh\n' "$ROOT"
echo "Для выбора цвета в терминале запусти: python $ROOT/termux_chess_bot.py --capture adb --engine $ENGINE_DIR/stockfish-19-lite.js --threads 4"
