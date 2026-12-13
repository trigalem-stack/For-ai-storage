#!/data/data/com.termux/files/usr/bin/bash
set -eu

ROOT="$(cd "$(dirname "$0")" && pwd)"
DATA="$ROOT/chessbot_data"
ENGINE="$DATA/engine_lite/stockfish-19-lite.js"

choose_value() {
  local title="$1" options="$2"
  termux-dialog radio -t "$title" -v "$options" | python -c 'import json,sys; d=json.load(sys.stdin); vals=sys.argv[1].split(","); s=d.get("text") or d.get("value") or ""; i=d.get("index"); print(s if s else (vals[int(i)] if i is not None and str(i).isdigit() and int(i)<len(vals) else ""))' "$options"
}

if ! command -v termux-dialog >/dev/null 2>&1; then
  echo "Не найдена termux-dialog. Установи/обнови Termux:API." >&2
  exit 1
fi

case "${1:-menu}" in
  menu|new|white|black)
    MODE="${1:-menu}"
    if [ "$MODE" = "white" ] || [ "$MODE" = "black" ]; then
      COLOR="$MODE"
    else
      PICK="$(choose_value "За кого играешь?" "Белые,Черные")"
      case "$PICK" in
        Белые|белые|White|white|0) COLOR=white ;;
        Черные|черные|чёрные|Black|black|1) COLOR=black ;;
        *) echo "Выбор стороны отменен."; exit 0 ;;
      esac
    fi
    if ! command -v adb >/dev/null 2>&1 || ! adb get-state >/dev/null 2>&1; then
      echo "ADB не подключен. Сначала запусти: bash ./adb_pair.sh" >&2
      exit 1
    fi
    mkdir -p "$DATA"
    if pgrep -f "$ROOT/termux_chess_bot.py" >/dev/null 2>&1; then
      echo "Бот уже работает. Останови сессию: bash ./chess_popup.sh stop" >&2
      exit 1
    fi
    NEW_ARGS=()
    if [ "$MODE" = "new" ] || [ -f "$DATA/finished.flag" ]; then NEW_ARGS+=(--new); fi
    termux-wake-lock >/dev/null 2>&1 || true
    if [ -f "$ENGINE" ]; then
      exec python "$ROOT/termux_chess_bot.py" --color "$COLOR" --popup --capture adb --engine "$ENGINE" --threads 4 "${NEW_ARGS[@]}"
    else
      exec python "$ROOT/termux_chess_bot.py" --color "$COLOR" --popup --capture adb --threads 4 "${NEW_ARGS[@]}"
    fi
    ;;
  result)
    if ! pgrep -f "$ROOT/termux_chess_bot.py" >/dev/null 2>&1; then
      echo "Сейчас бот не запущен." >&2
      exit 1
    fi
    RESULT="$(choose_value "Чем закончилась партия?" "Победа,Поражение,Ничья")"
    case "$RESULT" in
      Победа|победа|Win|win|0) printf 'win\n' > "$DATA/manual_result.txt" ;;
      Поражение|поражение|Loss|loss|1) printf 'loss\n' > "$DATA/manual_result.txt" ;;
      Ничья|ничья|Draw|draw|2) printf 'draw\n' > "$DATA/manual_result.txt" ;;
      *) echo "Результат не выбран." ;;
    esac
    ;;
  stop)
    pkill -INT -f "$ROOT/termux_chess_bot.py" || true
    termux-wake-unlock >/dev/null 2>&1 || true
    echo "Остановка отправлена."
    ;;
  *)
    echo "Использование: $0 [menu|new|white|black|result|stop]" >&2
    exit 2
    ;;
esac
