#!/data/data/com.termux/files/usr/bin/bash
set -eu

if ! command -v adb >/dev/null 2>&1; then
  pkg install -y android-tools
fi

echo "Включи Android Settings → Developer options → Wireless debugging."
echo "Открой Pair device with pairing code; используй адрес/порт с этого экрана."
read -r -p "Pair address HOST:PORT (например 127.0.0.1:37123): " PAIR_ADDRESS
read -r -p "Одноразовый pairing code: " PAIR_CODE
adb pair "$PAIR_ADDRESS" "$PAIR_CODE"

echo
echo "Теперь вернись на страницу Wireless debugging и найди основной адрес/порт (он может отличаться от pairing port)."
read -r -p "Connect address HOST:PORT: " CONNECT_ADDRESS
adb connect "$CONNECT_ADDRESS"
echo
echo "ADB devices:"
adb devices -l
printf '\nПроверь, что устройство отображается как device (не unauthorized/offline).\n'
