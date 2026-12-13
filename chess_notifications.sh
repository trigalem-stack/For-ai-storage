#!/data/data/com.termux/files/usr/bin/bash
set -eu

ROOT="$(cd "$(dirname "$0")" && pwd)"
DATA="$ROOT/chessbot_data"
NOTIFY_ID=73501

if ! command -v termux-notification >/dev/null 2>&1; then
  echo "Не найдена termux-notification. Установи Termux:API: pkg install termux-api" >&2
  exit 1
fi

case "${1:-menu}" in
  white|black)
    if ! command -v adb >/dev/null 2>&1; then
      echo "Не найден adb. Выполни: pkg install android-tools" >&2
      exit 1
    fi
    if ! adb get-state >/dev/null 2>&1; then
      termux-notification --id "$NOTIFY_ID" --title "Шахматный помощник" --content "ADB не подключен. Запусти bash adb_pair.sh и проверь adb devices."
      exit 1
    fi
    mkdir -p "$DATA"
    if pgrep -f "$ROOT/termux_chess_bot.py" >/dev/null 2>&1; then
      termux-notification --id "$NOTIFY_ID" --title "Шахматный помощник" --content "Бот уже запущен; останови текущую сессию перед выбором цвета."
      exit 0
    fi
    rm -f "$DATA/manual_move.txt" "$DATA/manual_result.txt"
    termux-wake-lock >/dev/null 2>&1 || true
    ENGINE="$DATA/engine_lite/stockfish-19-lite.js"
    NEW_ARGS=()
    if [ -f "$DATA/finished.flag" ]; then NEW_ARGS+=(--new); fi
    if [ -f "$ENGINE" ]; then
      nohup python "$ROOT/termux_chess_bot.py" --color "$1" --notify --capture adb --engine "$ENGINE" --threads 4 "${NEW_ARGS[@]}" >>"$DATA/bot.log" 2>&1 </dev/null &
    else
      nohup python "$ROOT/termux_chess_bot.py" --color "$1" --notify --capture adb --threads 4 "${NEW_ARGS[@]}" >>"$DATA/bot.log" 2>&1 </dev/null &
    fi
    termux-notification --id "$NOTIFY_ID" --title "Шахматный помощник" --content "Запускаю за $([ "$1" = white ] && echo белых || echo черных). Нужен подключенный Wireless debugging ADB."
    ;;
  input)
    if ! command -v termux-dialog >/dev/null 2>&1; then
      termux-notification --id "$NOTIFY_ID" --title "Шахматный помощник" --content "Не найдена termux-dialog; установи/обнови Termux:API."
      exit 1
    fi
    mkdir -p "$DATA"
    RESPONSE="$(termux-dialog text -t "Введи ход: e4, Nf3 или e2e4" -i "" || true)"
    MOVE="$(printf '%s' "$RESPONSE" | python -c 'import json,sys; d=json.load(sys.stdin); print(d.get("text", ""))' 2>/dev/null || true)"
    if [ -n "${MOVE//[[:space:]]/}" ]; then
      printf '%s\n' "$MOVE" > "$DATA/manual_move.txt"
      termux-notification --id "$NOTIFY_ID" --title "Шахматный помощник" --content "Ход принят к проверке: $MOVE"
    fi
    ;;
  win|loss)
    mkdir -p "$DATA"
    printf '%s\n' "$1" > "$DATA/manual_result.txt"
    termux-notification --id "$NOTIFY_ID" --title "Шахматный помощник" --content "Записал результат. Завершаю партию и удаляю изображения."
    ;;
  stop)
    pkill -INT -f "$ROOT/termux_chess_bot.py" || true
    termux-wake-unlock >/dev/null 2>&1 || true
    termux-notification --id "$NOTIFY_ID" --title "Шахматный помощник" --content "Бот остановлен."
    ;;
  menu)
    MENU_ACTION="bash $(printf '%q' "$ROOT/chess_notifications.sh")"
    termux-notification \
      --id "$NOTIFY_ID" \
      --title "Шахматный помощник" \
      --content "Выбери сторону. Сначала настрой ADB (Wireless debugging) в Termux." \
      --button1 "Белые" --button1-action "$MENU_ACTION white" \
      --button2 "Черные" --button2-action "$MENU_ACTION black" \
      --button3 "Стоп" --button3-action "$MENU_ACTION stop"
    ;;
  *)
    echo "Использование: $0 [white|black|input|win|loss|stop]" >&2
    exit 2
    ;;
esac
