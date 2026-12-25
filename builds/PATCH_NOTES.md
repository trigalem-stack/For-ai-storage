# Chessis Pro 22.5 — разблокированный APK

Источник: `base.apk` из XAPK `Chessis_+Chess+Analysis_22.5_APKPure.xapk` (SHA-256 базового APK совпадает с оригиналом). Декомпиляция apktool 2.9.3.

- Файл: `Chessis-Pro-22.5-unlocked.apk`
- SHA-256: `4d99f076a42acdfbda3f0b3ca657de09348eb704f585eda5330e07fb2876602f`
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
- Скрипт сборки: `restore_null_selectors.py`.

## Версия 3: русский язык
- Добавлен `values-ru` (3338 строк) и `raw-ru` из `split_config.ru.apk` (ветка main). Раньше проверка языка (`N3/h.a`, сравнение `app_ui_language_code` = `ru` в локали ru) не проходила, и приложение пыталось скачать язык через Google Play (ошибка -100). Теперь проверка проходит без Play.

## Версия 4: ресурсы плотности mdpi
- В `config.mdpi.apk` есть ресурсы, которых нет в базе (например `abc_btn_switch_to_on_mtrl_00012`, ID `0x7f080037`). Из-за них селектор переключателя падал с `Unable to find resource ID`. Добавлены 38 записей из `public.xml` и файлы `drawable-mdpi`/`drawable-hdpi`/`drawable-ldrtl-mdpi` из `config.mdpi`.
