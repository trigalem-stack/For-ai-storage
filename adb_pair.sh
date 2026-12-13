#!/data/data/com.termux/files/usr/bin/bash
set -eu

if ! command -v adb >/dev/null 2>&1; then
  pkg install -y android-tools
fi

adb kill-server >/dev/null 2>&1 || true
adb start-server

echo "Включи Android Settings → Developer options → Wireless debugging."
echo "Открой Pair device with pairing code и оставь это окно открытым."
echo "Если телефон закрывает окно при переключении приложений, включи split-screen: Settings + Termux."
read -r -p "Pair host:port из всплывающего окна (попробуй 127.0.0.1:PORT): " PAIR_ADDRESS
if ! adb pair "$PAIR_ADDRESS"; then
  echo >&2
  echo "Pairing не прошел. Не используй старый код: снова открой Pair device with pairing code и повтори сразу." >&2
  echo "Проверь, что это PORT из всплывающего окна, а не основной connect port." >&2
  echo "Для локального ADB попробуй 127.0.0.1:PAIR_PORT; если не сработает — IP телефона:PAIR_PORT." >&2
  exit 1
fi

echo
echo "Теперь вернись на главный экран Wireless debugging: основной connect port отличается от pairing port."
read -r -p "Connect host:port (например 127.0.0.1:PORT): " CONNECT_ADDRESS
adb connect "$CONNECT_ADDRESS"
echo
echo "ADB devices:"
adb devices -l
printf '\nУстройство должно отображаться как device (не unauthorized/offline).\n'
