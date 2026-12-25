# tools/annotate_pgn.py

Бесплатная оценка **каждого хода** в шахматной партии — то же, что «Game Report» в платных
приложениях, только локально и без рекламы. Движок — Stockfish (бесплатный, GPLv3).

## Что даёт

- оценка позиции после каждого хода (`+0.34`, `-1.20`, `+M3`);
- потеря в пешках (сколько «стоил» ход);
- accuracy хода и средняя accuracy по игроку;
- ярлыки: `?!` Inaccuracy, `?` Mistake, `??` Blunder;
- новый PGN с комментариями `{[%eval ...]}`, который открывается в Lichess / ChessBase / Chessis;
- худший ход каждого игрока в итоговой сводке.

## Установка

**Android (Termux, всё на телефоне):**

```bash
pkg install python stockfish
pip install python-chess
```

**ПК (Debian/Ubuntu):**

```bash
sudo apt install stockfish && pip install python-chess
```

**Windows/macOS:** движок с https://stockfishchess.org/download/ , затем
`pip install python-chess`.

## Запуск

```bash
# партия из chess.com / lichess (экспорт PGN), глубина 16
python3 tools/annotate_pgn.py game.pgn

# быстрее: фиксированное время на ход
python3 tools/annotate_pgn.py game.pgn --movetime 0.5 --threads 4 --hash 512

# явный путь к движку (Termux)
python3 tools/annotate_pgn.py game.pgn --engine $PREFIX/bin/stockfish
```

Результат: таблица в терминале + файл `game-annotated.pgn`.

## Проверка без Stockfish

`tools/_fake_uci_engine.py` — заглушка UCI-движка, нужна только для теста обвязки:

```bash
python3 tools/annotate_pgn.py game.pgn --engine tools/_fake_uci_engine.py
```

## Легальная альтернатива без установки

- **Lichess** (lichess.org/analysis или приложение): импорт PGN → бесплатный разбор с
  оценкой каждого хода, accuracy и blunder-ами, без лимитов.
- **DroidFish** (F-Droid / Play, open-source): открыть PGN и листать ходы — движок
  показывает оценку каждого хода и стрелки.
