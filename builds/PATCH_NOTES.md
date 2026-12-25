# Chessis Pro 22.5 — разблокированная сборка

- Файл: `Chessis-Pro-22.5-unlocked.apk` (пакет `com.chessimprovement.chessis`, versionCode 225, versionName 22.5, minSdk 21, targetSdk 36)
- Название приложения: **Chessis Pro**
- SHA-256: `30bf5cb9a4cfe090822b68e3f3c458bff22a9712fdf172cbf1fcb9d626b885e0`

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

## Тестовая сборка для диагностики вылета
`Chessis-TEST-without-pro-patch.apk` — то же самое, но `O0` возвращает оригинальное значение (без разблокировки Pro). Нужна только чтобы понять, из-за патча ли приложение закрывается сразу после запуска.
