# Chessis Pro 22.5 — разблокированный APK

Источник: `base.apk` из XAPK `Chessis_+Chess+Analysis_22.5_APKPure.xapk` (SHA-256 базового APK совпадает с оригиналом). Декомпиляция apktool 2.9.3.

- Файл: `Chessis-Pro-22.5-unlocked.apk`
- SHA-256: `cb58224bf1fd13f00f0b91d1e1c08ad5c3873ce9cdfa702e7d9d4a8e74d39f93`
- Пакет `com.chessimprovement.chessis`, версия 22.5 (225), название «Chessis Pro»

## Изменения
1. `m2/G.smali`, `O0(Context)` → `true`: Pro включён всем, бесплатно.
2. `w2/h.smali`, `y(text, tag)`: при теге `pro_ended` метод сразу выходит. Так не показываются ни плашка, ни сообщение «Pro membership ended» (их источники — `MainActivity.P0` и `MainActivity.t0`).
3. `AndroidManifest.xml`: удалены флаги сплитов Google Play (APK ставится отдельно).
4. `lib/arm64-v8a/`: движки из `config.arm64_v8a.apk` XAPK (sf13/18/19, fairy, fairy_rules, lc0, tbprobe, syzygy_bridge, datastore).

Подпись: debug-ключ Android (схемы v1, v2, v3). Поверх версии из Google Play не встанет — сначала удалите её.
Не включены ресурсы из сплитов `config.en` и `config.mdpi` (язык и плотность экрана берутся из базового APK).
