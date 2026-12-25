#!/usr/bin/env python3
"""
annotate_pgn.py — бесплатный «Game Report» для шахмат.

Что делает: берёт PGN партии и прогоняет КАЖДЫЙ ход через Stockfish, считая
оценку позиции до и после хода, потерю в сантипешках, accuracy в процентах и
ярлык хода (Best / Good / Inaccuracy / Mistake / Blunder). Результат — новый
PGN с комментариями вида {[%eval 0.34]} и итоговая таблица в терминале.

Это открытая альтернатива платным функциям анализа в мобильных приложениях:
движок Stockfish бесплатный (GPLv3), скрипт — тоже.

Установка (ПК или Termux на Android):
    pip install python-chess
    # движок:
    #   Debian/Ubuntu: sudo apt install stockfish
    #   Arch:          sudo pacman -S stockfish
    #   Termux:        pkg install stockfish
    #   Windows/macOS: скачать с https://stockfishchess.org/download/

Примеры:
    python3 annotate_pgn.py game.pgn
    python3 annotate_pgn.py game.pgn -o report.pgn --depth 18
    python3 annotate_pgn.py game.pgn --engine /usr/games/stockfish --threads 4 --hash 512
"""

from __future__ import annotations

import argparse
import io
import math
import os
import shutil
import sys
from dataclasses import dataclass
from typing import Optional

import chess
import chess.engine
import chess.pgn


# --- пороги классификации (в процентных пунктах win-probability, как на Lichess) ---
THRESHOLDS = [
    (30.0, "??", "Blunder"),
    (20.0, "?", "Mistake"),
    (10.0, "?!", "Inaccuracy"),
    (0.0, "", "Good"),
]


def win_probability(cp: float) -> float:
    """Перевод оценки (сантипешки, со стороны белых) в win-prob 0..100."""
    cp = max(-2000.0, min(2000.0, cp))
    return 50.0 + 50.0 * (2.0 / (1.0 + math.exp(-0.00368208 * cp)) - 1.0)


def accuracy_from_drop(before: float, after: float) -> float:
    """Accuracy хода по падению win-probability (формула Lichess)."""
    drop = max(0.0, before - after)
    acc = 103.1668 * math.exp(-0.04354 * drop) - 3.1669
    return max(0.0, min(100.0, acc))


def classify(drop: float) -> tuple[str, str]:
    for limit, nag, name in THRESHOLDS:
        if drop > limit:
            return nag, name
    return "", "Good"


def fmt_eval(cp: Optional[float], mate: Optional[int], pov_white: bool = True) -> str:
    if mate is not None:
        sign = "+" if mate > 0 else "-"
        return f"{sign}M{abs(mate)}"
    if cp is None:
        return "?"
    val = cp / 100.0
    return f"{val:+.2f}"


@dataclass
class MoveEval:
    ply: int
    move: chess.Move
    san: str
    eval_before: float  # cp, со стороны белых
    eval_after: float
    mate_before: Optional[int]
    mate_after: Optional[int]
    lost: float
    accuracy: float
    nag: str
    label: str


def score_to_cp(score: chess.engine.PovScore, board_turn: chess.Color) -> tuple[Optional[float], Optional[int]]:
    """PovScore (со стороны ходящего) -> (cp со стороны белых, mate со стороны белых)."""
    white = score.white()
    cp = white.score(mate_score=None)
    mate = white.mate()
    if cp is not None:
        return float(cp), None
    if mate is not None:
        # мат -> огромная, но конечная оценка, чтобы win-prob считался корректно
        return (10000.0 if mate > 0 else -10000.0), mate
    return 0.0, None


def find_engine(explicit: Optional[str]) -> str:
    if explicit:
        if not (os.path.isfile(explicit) or shutil.which(explicit)):
            sys.exit(f"Движок не найден: {explicit}")
        return explicit
    for name in ("stockfish", "stockfish16", "stockfish17", "/usr/games/stockfish"):
        path = shutil.which(name)
        if path:
            return path
    sys.exit(
        "Stockfish не найден в PATH. Установи его (apt/pacman/pkg install stockfish) "
        "или укажи путь через --engine /path/to/stockfish"
    )


def analyse_game(
    game: chess.pgn.Game,
    engine: chess.engine.SimpleEngine,
    depth: int,
    movetime: Optional[float],
    quiet: bool,
) -> list[MoveEval]:
    limit = chess.engine.Limit(depth=depth, time=movetime)
    results: list[MoveEval] = []

    board = game.board()
    # оценка стартовой позиции
    info = engine.analyse(board, limit)
    prev_cp, prev_mate = score_to_cp(info["score"], board.turn)
    prev_wp_white = win_probability(prev_cp if prev_cp is not None else 0.0)

    moves = list(game.mainline_moves())
    for ply, move in enumerate(moves, start=1):
        san = board.san(move)

        # оценка позиции после хода, глазами того, кто только что сходил
        board.push(move)
        info = engine.analyse(board, limit)
        cp, mate = score_to_cp(info["score"], board.turn)

        # win-prob с точки зрения ходившего (для accuracy важна именно она)
        mover_is_white = not board.turn  # после push ход у соперника
        before_cp_white = prev_cp or 0.0
        before_wp_mover = (
            win_probability(before_cp_white) if mover_is_white else 100.0 - win_probability(before_cp_white)
        )
        after_wp_white = win_probability(cp or 0.0)
        after_wp_mover = after_wp_white if mover_is_white else 100.0 - after_wp_white

        drop = max(0.0, before_wp_mover - after_wp_mover)
        nag, label = classify(drop)
        acc = accuracy_from_drop(before_wp_mover, after_wp_mover)

        results.append(
            MoveEval(
                ply=ply,
                move=move,
                san=san,
                eval_before=before_cp_white,
                eval_after=cp or 0.0,
                mate_before=prev_mate,
                mate_after=mate,
                lost=max(0.0, (before_cp_white if mover_is_white else -before_cp_white)
                         - (cp if mover_is_white else -(cp or 0.0))),
                accuracy=acc,
                nag=nag,
                label=label,
            )
        )

        if not quiet:
            shown = fmt_eval(cp, mate)
            print(f"{ply:>4}. {san:<8} {shown:>8}   {label:<11} acc {acc:5.1f}")

        prev_cp, prev_mate = cp, mate
        prev_wp_white = after_wp_white

    return results


def build_report(game: chess.pgn.Game, evals: list[MoveEval]) -> str:
    node = game
    by_ply = {e.ply: e for e in evals}
    ply = 0
    while node.variations:
        ply += 1
        node = node.variations[0]
        e = by_ply.get(ply)
        if e:
            node.comment = (
                f"[%eval {e.eval_after / 100.0:+.2f}] {e.label} · потеря "
                f"{max(0.0, e.lost) / 100.0:.2f} · accuracy {e.accuracy:.1f}%"
            )
            if e.nag:
                node.nags.add(chess.pgn.NAG_MISTAKE if e.nag == "?" else
                              chess.pgn.NAG_BLUNDER if e.nag == "??" else
                              chess.pgn.NAG_DUBIOUS_MOVE)
    exporter = chess.pgn.StringExporter(headers=True, variations=False, comments=True)
    return game.accept(exporter)


def summary(evals: list[MoveEval], game: chess.pgn.Game) -> str:
    lines = []
    lines.append("=" * 62)
    lines.append(f"{game.headers.get('White', '?')} vs {game.headers.get('Black', '?')}"
                 f"  {game.headers.get('Result', '')}")
    lines.append("=" * 62)
    for color, name in ((chess.WHITE, "White"), (chess.BLACK, "Black")):
        mine = [e for e in evals if (e.ply % 2 == 1) == (color == chess.WHITE)]
        if not mine:
            continue
        avg_acc = sum(e.accuracy for e in mine) / len(mine)
        counts = {}
        for e in mine:
            counts[e.label] = counts.get(e.label, 0) + 1
        worst = min(mine, key=lambda e: e.accuracy)
        lines.append(
            f"{name:<6} accuracy {avg_acc:5.1f}%  |  "
            f"Blunder {counts.get('Blunder', 0)}, Mistake {counts.get('Mistake', 0)}, "
            f"Inaccuracy {counts.get('Inaccuracy', 0)}"
        )
        lines.append(f"       худший ход: {worst.ply}. {worst.san} (acc {worst.accuracy:.1f}%)")
    lines.append("=" * 62)
    return "\n".join(lines)


def main() -> None:
    ap = argparse.ArgumentParser(description="Оценка каждого хода через Stockfish + отчёт по PGN.")
    ap.add_argument("pgn", help="файл с партией (.pgn) или '-' для stdin")
    ap.add_argument("-o", "--output", help="куда сохранить размеченный PGN")
    ap.add_argument("--engine", help="путь к бинарю Stockfish (по умолчанию — из PATH)")
    ap.add_argument("--depth", type=int, default=16, help="глубина анализа (по умолчанию 16)")
    ap.add_argument("--movetime", type=float, help="время на ход в секундах (вместо глубины)")
    ap.add_argument("--threads", type=int, default=1, help="потоки движка")
    ap.add_argument("--hash", type=int, default=128, help="хеш движка, МБ")
    ap.add_argument("--quiet", action="store_true", help="не печатать каждый ход")
    args = ap.parse_args()

    if args.pgn == "-":
        text = sys.stdin.read()
    else:
        with open(args.pgn, encoding="utf-8", errors="replace") as fh:
            text = fh.read()

    game = chess.pgn.read_game(io.StringIO(text))
    if game is None:
        sys.exit("Не удалось прочитать PGN.")
    if game.errors:
        print(f"Предупреждения PGN: {game.errors}", file=sys.stderr)

    engine_path = find_engine(args.engine)
    print(f"Движок: {engine_path}", file=sys.stderr)

    with chess.engine.SimpleEngine.popen_uci(engine_path) as engine:
        wanted = {"Threads": max(1, args.threads), "Hash": max(16, args.hash)}
        supported = {name.lower(): name for name in engine.options}
        engine.configure({supported[k.lower()]: v for k, v in wanted.items() if k.lower() in supported})
        evals = analyse_game(game, engine, args.depth, args.movetime, args.quiet)

    report = summary(evals, game)
    print(report)

    annotated = build_report(game, evals)
    out_path = args.output or (os.path.splitext(args.pgn)[0] + "-annotated.pgn" if args.pgn != "-" else None)
    if out_path:
        with open(out_path, "w", encoding="utf-8") as fh:
            fh.write(annotated)
        print(f"\nРазмеченный PGN сохранён: {out_path}")
    else:
        print("\n" + annotated)


if __name__ == "__main__":
    main()
