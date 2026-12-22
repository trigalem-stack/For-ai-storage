# Шахматы · Maia 1900 — офлайн для телефона

Полностью автономные шахматы: **один html-файл** и **APK**, внутри которых весь
движок — нейросеть **Maia 1900** (CSSLab, 64x6-SE, 880 тыс. весов, 2,3 МБ).
Интернет не нужен ни при первом запуске, ни потом: нет ни одного внешнего запроса,
в APK вообще нет разрешения `INTERNET`.

## Скачать

* **APK**: [maia1900-chess.apk](https://github.com/trigalem-stack/For-ai-storage/releases/download/maia1900-chess-v1/maia1900-chess.apk)
* **ZIP с html**: [maia1900-chess.zip](https://github.com/trigalem-stack/For-ai-storage/releases/download/maia1900-chess-v1/maia1900-chess.zip)
* **Просто html**: [chess-maia/index.html](index.html) (2,3 МБ, открывается в любом браузере)

![доска](docs/board-preview.png)

## Что умеет

| | |
|---|---|
| Игра вдвоём на одном телефоне | да, подсказка даётся тому, чей ход |
| Стрелка-совет от Maia 1900 | один проход сети на ход, совет не «дрожит» |
| Новая партия / перевернуть доску / отменить ход | есть, отмена многократная |
| Правила | рокировка, взятие на проходе, превращение, мат, пат, ничья по 50 ходам, повторению, недостатку материала |
| Оценка позиции | полоса WDL (победа/ничья/поражение) |
| Офлайн | 0 сетевых запросов, всё внутри html |
| Телефон | адаптивная вёрстка, перетаскивание фигур пальцем и тап-тап, крупные кнопки |
| Вид | доска и фигуры в классическом стиле chess.com (зелёные поля, координаты, фигуры cburnett) |

## Как это работает

`src/model.js` — веса Maia 1900 (int16 + масштаб на канал, base64) из
официального `maia-1900.pb.gz` через ONNX-экспорт lc0 0.32.1.
`src/maia.js` — свой инференс сети на чистом JS: свёртки 3x3, SE-блоки,
политика 1858 ходов с температурой 1.359 и WDL-голова. Без ONNX Runtime/WASM.
`src/engine.js` — правила шахмат (perft-тесты: startpos до глубины 4, Kiwipete,
позиции 3–6 — все совпадают с эталоном).

Точность: на 30 эталонных позициях lc0 0.32.1 лучший ход совпадает **30/30**,
отклонение вероятностей < 0,001, WDL < 0,003 (`node tools/test_maia.js`).

## Сборка

```bash
node build.mjs                 # -> index.html (один файл) + dist/maia1900-chess.zip
bash android/build_apk.sh      # -> dist/maia1900-chess.apk (нужен Android SDK + JDK)
```

APK собирается и публикуется автоматически в GitHub Actions
(`.github/workflows/maia-chess-apk.yml`) без Gradle — только aapt2/javac/d8/apksigner.

## Проверки

```bash
node tools/perft.js                       # правила шахмат (perft)
node tools/test_maia.js /путь/к/evidence   # сеть против эталона lc0
npm i jsdom && node tools/test_ui.js      # интерфейс: ходы, стрелка, отмена, мат
```

## Лицензии

Maia 1900 — © CSSLab, University of Toronto, **GPL-3.0**.
Шахматные фигуры — Colin M.L. Burnett («cburnett»), **GPLv2+** (из lichess-org/lila).
Код приложения — GPL-3.0. См. `docs/LICENSE-Maia-GPL-3.0.txt` и `docs/LICENSE-chess.txt`.
