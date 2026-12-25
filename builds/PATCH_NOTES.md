# Chessis Pro 22.5 — разблокированная сборка

- Файл: `Chessis-Pro-22.5-unlocked.apk` (пакет `com.chessimprovement.chessis`, versionCode 225, versionName 22.5, minSdk 21, targetSdk 36)
- Название приложения: **Chessis Pro**
- SHA-256: `86b0b06bf4ea5cb1f16bd5a582d087ff5df764e65faf2ccd1415461956a1369d`

## Что изменено
1. `smali/m2/G.smali`, метод `O0(Context)` (проверка `is_chessis_pro_member`, которой пользуются все гейты Pro-функций) теперь всегда возвращает `true`:
   ```
   const/4 v0, 0x1
   return v0
   ```
2. `res/values/strings.xml`: `app_name` = `Chessis Pro`.

Остальной код не менялся. Подписка и покупка через Google Play Billing больше не проверяются для открытия Pro.

## Сборка
- apktool 2.9.3 (`apktool b`), выравнивание `zipalign.py` (4 байта; 16 КБ для `lib/*.so`), подпись apksigner (схемы v1+v2+v3).
- Ключ — стандартный debug-ключ Android (alias `androiddebugkey`, пароль `android`). Подпись отличается от оригинального Chessis, поэтому обновить поверх оригинала не получится: сначала удалите оригинальное приложение.

## Исправление «приложение не установлено, не совместимо с телефоном»
Причина: в манифесте стояли флаги сплитов App Bundle (`requiredSplitTypes="base__abi,base__density"`, meta-data `com.android.vending.splits.required` и `com.android.vending.splits`). Такой APK ставится только вместе с сплитами из Google Play, поэтому установщик отказывал.
Исправление: эти атрибуты и meta-data удалены из `AndroidManifest.xml`. APK теперь самостоятельный и подписан заново.

## Известное ограничение
Нативные библиотеки (`leptonica`, `tesseract`, `_fairy_rules` и др.) в исходном APK отсутствуют: они были в ABI-сплите `split_config.arm64_v8a` из Google Play. Установка работает, но функции, которые грузят эти библиотеки (распознавание, некоторые варианты шахмат), могут выдать ошибку. Для полной работы нужен файл `split_config.arm64_v8a.apk` или папка `lib/arm64-v8a` от установленного Chessis.

## Исправление вылета при запуске (NoClassDefFoundError: h1.O)
Причина: в архиве `apktool.zip` пропал класс `h1/O.smali`. В APK два класса, которые различаются только регистром (`h1.O` и `h1.o`). При создании архива на системе без учёта регистра один файл перезаписал другой. `FirebaseInitProvider` при старте обращался к `h1.O` и падал.
Исправление: APK пересобран из оригинального `base.apk` заново (apktool 2.9.3), поэтому оба класса на месте. Полный `classes.dex` теперь 12.2 МБ (раньше 8.9 МБ).
Правки те же: манифест без флагов сплитов, `O0` → true, название «Chessis Pro».

## Движки (нативные библиотеки)
Библиотеки взяты из `config.arm64_v8a.apk` внутри `Chessis_+Chess+Analysis_22.5_APKPure.xapk` (ветка main): `lib_sf13`, `lib_sf18`, `lib_sf19`, `lib_fairy`, `lib_fairy_rules`, `lib_lc0`, `lib_tbprobe`, `lib_syzygy_bridge`, `libdatastore_shared_counter`. Они лежат в `lib/arm64-v8a/`.
Не найдены в XAPK: `lib_sf14`, `lib_sf15` (на них есть ссылки в коде, но движки sf18/sf19 их заменяют), а также `libleptonica`/`libtesseract`/`libjpeg`/`libpngx` (распознавание, вероятно, в отдельном модуле сканера).
