# Horizon Android 1.0.1 + Ely Tech Mechanics — готовый APK

**Файл:** `bin/Horizon-Android-1.0.1-ely_tech_mechanics.apk` (40.8 МБ, arm64-v8a)
**SHA-256:** `facc2584c30316e43a68d9e95dcc51469e38e6424fdc9f5f85466465f5174a91`

Это официальный релиз **Horizon Android v1.0.1 (GoyDevv)** с одной заменой:
`lib/arm64-v8a/libhorizon_android.so` собран из исходников тега `v1.0.1` с модом
`ely_tech_mechanics` внутри. Больше в APK ничего не менялось — те же assets
(`engine-data.zip`), те же Java-классы, тот же `versionName = 1.0.1`
(поэтому мод, собранный под другую версию, «не для этого Horizon» не будет).

## Почему APK, а не .hnmod

В Horizon Android нативный мод — это **не файл, который игра читает и исполняет**.
Файл `.hnmod` — исходники; когда игрок импортирует его и жмёт **Compile**, приложение
отправляет их на свой build-сервер и получает обратно *всю библиотеку игры* с модом
внутри, а потом грузит её вместо своей (`NativeMods.java`, `files/native/<build>/`).
У ванильного 1.0.1 кнопки Compile нет (ветка 0.2.x её отключает), а сервер собирает
только версии из своего `versions.json`. Поэтому компиляция сделана здесь, в CI,
и сразу вклеена в APK: на телефоне компилировать нечего.

## Установка (Android)

1. Скачайте APK из `horizon-mods/bin/`.
2. Удалите официальный Horizon Android 1.0.1 (подпись другая — поверх не встанет;
   миры/аккаунт лежат в Android/data и обычно переживают переустановку, но бэкап не помешает).
3. Установите APK, разрешите установку из этого источника.
4. Зайдите в мир (лучше в одиночную игру, читы/OP не нужны).

## Команды в чате

| Команда | Что делает |
|---|---|
| `/elytech status` | состояние всех механик |
| `/elytech carpets on\|off` | дупер на коврах (carpet dupe) |
| `/elytech tnt on\|off` | TNT-дупер |
| `/elytech headless on\|off` | headless-пистон, ломающий бедрок |
| `/elytech verbose on\|off` | подробный лог |

Плюс `elytech hud` — плашка в углу.

## Что внутри мода

* **carpet dupe** — ковёр/слизь/мёд/tnt на поршне, дублирование по ванильной механике.
* **TNT duper** — дублирование TNT тем же апдейт-порядком, что в ваниле.
* **headless piston** — поршень без головы, который ломает бедрок.
* заодно: коралловые фермы (dead coral fans) и апдейт-порядок поршней.

## Пересборка

`.github/workflows/build-android-mod.yml` собирает `libhorizon_android.so`
(ветка `ci-bin/ely_tech_mechanics-android`), `.github/workflows/build-android-apk.yml`
вклеивает её в официальный APK и подписывает debug-ключом
(ветка `ci-bin/horizon-apk`). Обе — GitHub Actions, локально ничего не нужно.
