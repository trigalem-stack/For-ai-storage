# Chessis Pro 22.5 — разблокированный APK

Источник: `base.apk` из XAPK `Chessis_+Chess+Analysis_22.5_APKPure.xapk` (SHA-256 базового APK совпадает с оригиналом). Декомпиляция apktool 2.9.3.

- Файл: `Chessis-Pro-22.5-unlocked.apk`
- SHA-256: `aeb29c07be4fd60fa0bf3fb3c32689ceaa50d2b102a3bcbf56513561ac06630b`
- Пакет `com.chessimprovement.chessis`, версия 22.5 (225), название «Chessis Pro»

## Изменения
1. `m2/G.smali`, `O0(Context)` → `true`: Pro включён всем, бесплатно.
2. `w2/h.smali`, `y(text, tag)`: при теге `pro_ended` метод сразу выходит. Так не показываются ни плашка, ни сообщение «Pro membership ended» (их источники — `MainActivity.P0` и `MainActivity.t0`).
3. `AndroidManifest.xml`: удалены флаги сплитов Google Play (APK ставится отдельно).
4. `lib/arm64-v8a/`: движки из `config.arm64_v8a.apk` XAPK (sf13/18/19, fairy, fairy_rules, lc0, tbprobe, syzygy_bridge, datastore).

Подпись: debug-ключ Android (схемы v1, v2, v3). Поверх версии из Google Play не встанет — сначала удалите её.
Не включены ресурсы из сплитов `config.en` и `config.mdpi` (язык и плотность экрана берутся из базового APK).

## Версия 2 (исправления по логам)
- Вылет при открытии выбора движка и других экранов с переключателями (`SwitchCompat`, `abc_switch_thumb_material`): в пересобранных бинарных XML селекторов с `@null` (13 файлов AppCompat) значение кодировалось иначе. Эти 13 файлов взяты побайтно из оригинального `base.apk` (ID ресурсов совпадают с `public.xml`).
- «Your Pro membership has ended» (тост `pro_ended_toast`, `MainActivity.t0`): вызов `Z.N` убран. Плашка `pro_ended` по-прежнему глушится патчем `w2.h.y`.
- Выбор русского языка: в APK нет русских строк (`values-ru` отсутствует, перевод приходит языковым сплитом `config.ru`, которого нет в XAPK). Нужен `config.ru.apk` из установленного Chessis.
- Скрипт сборки: `restore_null_selectors.py`.
