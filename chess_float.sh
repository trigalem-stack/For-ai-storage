#!/data/data/com.termux/files/usr/bin/bash
set -eu

ROOT="$(cd "$(dirname "$0")" && pwd)"
DATA="$ROOT/chessbot_data"
ENGINE="$DATA/engine_lite/stockfish-19-lite.js"

case "${1:-menu}" in
  open)
    if ! /system/bin/pm list packages 2>/dev/null | grep -q '^package:com.termux.window$'; then
      echo "Установи Termux:Float из того же источника, что и Termux, и разреши показ поверх других приложений." >&2
      exit 1
    fi
    /system/bin/am start -n com.termux.window/.TermuxFloatActivity
    echo "В плавающем терминале запусти: chessbot"
    exit 0
    ;;
  stop)
    pkill -INT -f "$ROOT/termux_chess_bot.py" || true
    termux-wake-unlock >/dev/null 2>&1 || true
    echo "Остановка отправлена."
    exit 0
    ;;
  result)
    if ! pgrep -f "$ROOT/termux_chess_bot.py" >/dev/null 2>&1; then
      echo "Бот сейчас не запущен." >&2
      exit 1
    fi
    read -r -p "Результат (win/loss/draw): " RESULT
    case "${RESULT,,}" in
      win|loss|draw) printf '%s\n' "${RESULT,,}" > "$DATA/manual_result.txt" ;;
      *) echo "Введи win, loss или draw." >&2; exit 2 ;;
    esac
    exit 0
    ;;
esac

MODE="${1:-menu}"
NEW_ARGS=()
if [ "$MODE" = "new" ]; then
  NEW_ARGS+=(--new)
  MODE=menu
fi
case "$MODE" in
  white|black) COLOR="$MODE" ;;
  menu)
    read -r -p "Кто ты? Напиши white или black: " COLOR
    COLOR="${COLOR,,}"
    ;;
  *) echo "Использование: $0 [open|white|black|new|result|stop]" >&2; exit 2 ;;
esac
if [ "$COLOR" != white ] && [ "$COLOR" != black ]; then
  echo "Нужно указать white или black." >&2
  exit 2
fi
if ! command -v adb >/dev/null 2>&1 || ! adb get-state >/dev/null 2>&1; then
  echo "ADB не подключен. Сначала выполни: bash ./adb_pair.sh" >&2
  exit 1
fi
mkdir -p "$DATA"
if pgrep -f "$ROOT/termux_chess_bot.py" >/dev/null 2>&1; then
  echo "Бот уже работает. Останови его: bash ./chess_float.sh stop" >&2
  exit 1
fi
if [ "${#NEW_ARGS[@]}" -eq 0 ] && [ -f "$DATA/finished.flag" ]; then NEW_ARGS+=(--new); fi
termux-wake-lock >/dev/null 2>&1 || true
if [ -f "$ENGINE" ]; then
  exec python "$ROOT/termux_chess_bot.py" --color "$COLOR" --capture adb --engine "$ENGINE" --threads 4 --float --confirm-moves "${NEW_ARGS[@]}"
else
  exec python "$ROOT/termux_chess_bot.py" --color "$COLOR" --capture adb --threads 4 --float --confirm-moves "${NEW_ARGS[@]}"
fi
