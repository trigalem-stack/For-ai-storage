# Chessis Pro 22.5 — разблокированная сборка

- Файл: `Chessis-Pro-22.5-unlocked.apk` (пакет `com.chessimprovement.chessis`, versionCode 225, versionName 22.5, minSdk 21, targetSdk 36)
- Название приложения: **Chessis Pro**
- SHA-256: `9283d18b8b730dbc598ba7ddeb8eb7400f06167112edbbcca8629d7bd99acf4e`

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
