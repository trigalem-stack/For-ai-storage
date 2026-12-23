#!/usr/bin/env bash
# Сборка APK без Gradle: только инструменты Android SDK (aapt2, javac, d8, zipalign, apksigner).
# Нужен JDK 11+ и установленный Android SDK (ANDROID_HOME).
#
#   bash android/build_apk.sh
#
# Результат: dist/maia1900-chess.apk
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(dirname "$HERE")"
OUT_DIR="$ROOT/dist"
OUT="$OUT_DIR/maia1900-chess.apk"

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$SDK" ] || [ ! -d "$SDK" ]; then
  echo "не найден Android SDK (ANDROID_HOME)" >&2
  exit 1
fi

pick() { ls -d "$1"/* 2>/dev/null | sort -V | tail -1; }
BT="$(pick "$SDK/build-tools")"
PLAT="$(pick "$SDK/platforms")"
if [ -z "${BT:-}" ] || [ ! -x "$BT/aapt2" ] || [ -z "${PLAT:-}" ]; then
  echo "нет build-tools или platforms в $SDK" >&2
  exit 1
fi
echo "build-tools: $BT"
echo "platform:    $PLAT"

WORK="$HERE/build"
rm -rf "$WORK"
mkdir -p "$WORK/gen" "$WORK/classes" "$WORK/dex" "$OUT_DIR"

cd "$HERE"

# 1. ресурсы и манифест -> базовый APK (там же assets/index.html)
"$BT/aapt2" compile --dir res -o "$WORK/res.zip"
"$BT/aapt2" link \
  -o "$WORK/app-unsigned.apk" \
  -I "$PLAT/android.jar" \
  --manifest AndroidManifest.xml \
  --version-code "${VERSION_CODE:-1}" \
  --version-name "${VERSION_NAME:-1.0}" \
  -R "$WORK/res.zip" \
  -A assets \
  --java "$WORK/gen" \
  --min-sdk-version 21 \
  --target-sdk-version 34 \
  --auto-add-overlay

# 2. java -> class -> dex
find java -name '*.java' > "$WORK/sources.txt"
javac -source 8 -target 8 -Xlint:-options -encoding UTF-8 \
  -classpath "$PLAT/android.jar" -d "$WORK/classes" @"$WORK/sources.txt"
find "$WORK/classes" -name '*.class' > "$WORK/classes.txt"
"$BT/d8" --lib "$PLAT/android.jar" --min-api 21 --output "$WORK/dex" @"$WORK/classes.txt"

# 3. classes.dex и нативный движок внутрь APK
cp "$WORK/app-unsigned.apk" "$WORK/app.apk"
(cd "$WORK/dex" && zip -q -X "$WORK/app.apk" classes.dex)

# Нативный Stockfish (собран под arm64 в CI): кладём как нативную библиотеку,
# чтобы система распаковала его с правом на запуск.
HERE="$(cd "$(dirname "$0")" && pwd)"
# ищем библиотеку по нескольким местам: переменная может быть относительной,
# а сборка идёт из другой папки — раньше из-за этого .so молча не попадал в APK
if [ -z "${MAIA_SO:-}" ] || [ ! -f "${MAIA_SO:-}" ]; then
  for cand in "$HERE/libs/arm64-v8a/libmaia.so" \
              "$HERE/../android/libs/arm64-v8a/libmaia.so" \
              "$HERE/../rust/target/aarch64-linux-android/release/libmaia_core.so"; do
    if [ -f "$cand" ]; then MAIA_SO="$cand"; break; fi
  done
fi
if [ -n "${MAIA_SO:-}" ] && [ -f "$MAIA_SO" ]; then
  mkdir -p "$WORK/lib/arm64-v8a"
  cp "$MAIA_SO" "$WORK/lib/arm64-v8a/libmaia.so"
  (cd "$WORK" && zip -q -X "app.apk" lib/arm64-v8a/libmaia.so)
  echo "нативная Maia в APK: $(du -h "$MAIA_SO" | cut -f1)"
  W_BIN="$HERE/../rust/assets/maia1900.bin"
  if [ -f "$W_BIN" ]; then
    mkdir -p "$WORK/assets"
    cp "$W_BIN" "$WORK/assets/maia1900.bin"
    (cd "$WORK" && zip -q -X "app.apk" assets/maia1900.bin)
    echo "веса Maia в APK: $(du -h "$W_BIN" | cut -f1)"
  fi
fi
if [ -n "${STOCKFISH_ARM64:-}" ] && [ -f "$STOCKFISH_ARM64" ]; then
  mkdir -p "$WORK/lib/arm64-v8a"
  cp "$STOCKFISH_ARM64" "$WORK/lib/arm64-v8a/libstockfish.so"
  (cd "$WORK" && zip -q -X "app.apk" lib/arm64-v8a/libstockfish.so)
  echo "нативный движок в APK: $(du -h "$STOCKFISH_ARM64" | cut -f1)"
else
  echo "нативного движка нет — приложение будет считать встроенным asm.js"
fi

# 4. выравнивание и подпись
"$BT/zipalign" -f -p 4 "$WORK/app.apk" "$WORK/app-aligned.apk"

# Ключ подписи живёт в репозитории (android/keystore.jks) и передаётся снаружи.
# Раньше он создавался заново при каждой сборке: у каждой версии была своя
# подпись, и Android отказывался обновлять приложение — приходилось удалять
# старое и ставить заново. С постоянным ключом работает обычное «Обновить».
KS="${MAIA_KEYSTORE:-$HERE/keystore.jks}"
if [ ! -f "$KS" ]; then
  keytool -genkeypair -v -keystore "$KS" -storepass android -keypass android \
    -alias maia -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Maia 1900 Chess, OU=Offline, O=Maia, L=, S=, C=RU" >/dev/null 2>&1
fi

"$BT/apksigner" sign \
  --ks "$KS" --ks-pass pass:android --key-pass pass:android \
  --v1-signing-enabled true --v2-signing-enabled true \
  --out "$OUT" "$WORK/app-aligned.apk"
"$BT/apksigner" verify "$OUT"

echo "готово: $OUT ($(du -h "$OUT" | cut -f1))"
