#!/usr/bin/env python3
"""A small Termux chess move adviser driven by periodic Android screenshots.

It does not control the touchscreen. It tracks a standard starting position by
matching changed board squares against legal chess moves, then asks Stockfish.
"""
from __future__ import annotations

import argparse
import json
import os
import shutil
import shlex
import subprocess
import sys
import time
from datetime import datetime
from pathlib import Path
from typing import Optional

try:
    import chess
    import chess.engine
    from PIL import Image
except ImportError as exc:
    print(f"Missing Python package: {exc}. Install with: pip install -r requirements.txt", file=sys.stderr)
    raise SystemExit(2)

ROOT = Path(__file__).resolve().parent / "chessbot_data"


def now() -> str:
    return datetime.now().astimezone().isoformat(timespec="seconds")


def get_color(value: Optional[str] = None) -> chess.Color:
    if value:
        return chess.WHITE if value == "white" else chess.BLACK
    while True:
        value = input("Кто ты? Напиши белый или черный: ").strip().lower().replace("ё", "е")
        if value in {"белый", "белые", "white", "w"}:
            return chess.WHITE
        if value in {"черный", "черные", "black", "b"}:
            return chess.BLACK
        print("Введи «белый» или «черный».")


def ask_yes_no(prompt: str) -> bool:
    while True:
        answer = input(prompt + " [да/нет]: ").strip().lower().replace("ё", "е")
        if answer in {"да", "д", "y", "yes", "1"}:
            return True
        if answer in {"нет", "н", "n", "no", "0"}:
            return False
        print("Ответь «да» или «нет».")


def display_move(san: str, uci: str) -> None:
    print()
    print("═" * 34)
    print("   ТВОЯ ОЧЕРЕДЬ — СДЕЛАЙ ХОД")
    print(f"   {san}   ({uci})")
    print("═" * 34)
    print("Перенеси фигуру на доске вручную. Следующий ход бот увидит по скриншоту.", flush=True)


def capture(path: Path, source: str = "termux") -> None:
    if source == "adb":
        exe = shutil.which("adb")
        if not exe:
            raise RuntimeError("Не найден adb. В Termux выполни: pkg install android-tools; затем настрой Wireless debugging и подключи устройство.")
        result = subprocess.run([exe, "exec-out", "screencap", "-p"], capture_output=True, timeout=20)
        if result.returncode != 0 or not result.stdout.startswith(bytes.fromhex("89504e47")):
            detail = result.stderr.decode(errors="replace").strip()
            raise RuntimeError("ADB-снимок не получен. Проверь `adb devices` и Wireless debugging" + (f": {detail}" if detail else "."))
        path.write_bytes(result.stdout)
        return
    exe = shutil.which("termux-screenshot")
    if not exe:
        raise RuntimeError("Не найдена команда termux-screenshot. Установи Termux:API и выполни pkg install termux-api.")
    result = subprocess.run([exe, "-f", str(path)], capture_output=True, text=True, timeout=20)
    if result.returncode != 0 or not path.exists():
        detail = (result.stderr or result.stdout).strip()
        raise RuntimeError("Не удалось сделать скриншот. Проверь разрешение Termux:API" + (f": {detail}" if detail else "."))


def board_is_visible(image: Image.Image, box: tuple[int, int, int]) -> bool:
    """Reject non-chess screenshots by checking a checkerboard tile pattern."""
    x, y, size = box
    tile = size / 8
    colors: list[tuple[int, int, int]] = []
    for row in range(8):
        for col in range(8):
            # Near each tile's upper-left corner, away from most piece artwork.
            left = round(x + (col + 0.12) * tile)
            top = round(y + (row + 0.12) * tile)
            right = round(x + (col + 0.26) * tile)
            bottom = round(y + (row + 0.26) * tile)
            pixels = list(image.crop((left, top, right, bottom)).convert("RGB").getdata())
            colors.append(tuple(round(sum(pixel[c] for pixel in pixels) / len(pixels)) for c in range(3)))
    groups = [[], []]
    adjacent: list[int] = []
    for row in range(8):
        for col in range(8):
            color = colors[row * 8 + col]
            groups[(row + col) % 2].append(color)
            if col < 7:
                other = colors[row * 8 + col + 1]
                adjacent.append(sum(abs(a - b) for a, b in zip(color, other)))
    mean = [tuple(sum(color[c] for color in group) / len(group) for c in range(3)) for group in groups]
    tile_contrast = sum(abs(a - b) for a, b in zip(mean[0], mean[1]))
    contrast_fraction = sum(value >= 9 for value in adjacent) / max(1, len(adjacent))
    return tile_contrast >= 22 and contrast_fraction >= 0.68


def _checker_score(image: Image.Image, x: int, y: int, size: int) -> tuple[float, float]:
    tile = size / 8
    colors = []
    for row in range(8):
        for col in range(8):
            corner_samples = []
            for ox, oy in ((0.18, 0.18), (0.82, 0.82)):
                px = min(image.width - 1, round(x + (col + ox) * tile))
                py = min(image.height - 1, round(y + (row + oy) * tile))
                corner_samples.append(image.getpixel((px, py)))
            colors.append(tuple(round(sum(sample[c] for sample in corner_samples) / len(corner_samples)) for c in range(3)))
    groups = [[], []]
    neighbors = []
    for row in range(8):
        for col in range(8):
            color = colors[row * 8 + col]
            groups[(row + col) % 2].append(color)
            if col < 7:
                other = colors[row * 8 + col + 1]
                neighbors.append(sum(abs(a - b) for a, b in zip(color, other)))
            if row < 7:
                other = colors[(row + 1) * 8 + col]
                neighbors.append(sum(abs(a - b) for a, b in zip(color, other)))
    means = [tuple(sum(color[c] for color in group) / 32 for c in range(3)) for group in groups]
    contrast = sum(abs(a - b) for a, b in zip(means[0], means[1]))
    fraction = sum(value > 18 for value in neighbors) / max(1, len(neighbors))
    within = sum(sum(abs(color[c] - means[group_index][c]) for c in range(3)) for group_index, group in enumerate(groups) for color in group) / 64
    score = contrast * fraction / (1 + within / 24)
    return score, contrast


def find_board_box(image: Image.Image) -> Optional[tuple[int, int, int]]:
    """Find a large 8x8 checkerboard on screen; use a coarse search then refine."""
    small = image.convert("RGB")
    small.thumbnail((160, 360), Image.Resampling.BILINEAR)
    width, height = small.size
    max_size = min(width, height) - 1
    min_size = max(72, round(max_size * 0.56))
    best_score, best_contrast, best_x, best_y, best_size = 0.0, 0.0, 0, 0, 0

    def consider(score: float, contrast: float, x: int, y: int, size: int) -> None:
        nonlocal best_score, best_contrast, best_x, best_y, best_size
        center_distance = abs((x + size / 2) - width / 2) + 0.5 * abs((y + size / 2) - height / 2)
        old_distance = abs((best_x + best_size / 2) - width / 2) + 0.5 * abs((best_y + best_size / 2) - height / 2)
        if score > best_score + 1 or (abs(score - best_score) <= 1 and (size > best_size or (size == best_size and center_distance < old_distance))):
            best_score, best_contrast, best_x, best_y, best_size = score, contrast, x, y, size

    for size in range(min_size, max_size + 1, 4):
        for y in range(0, height - size + 1, 4):
            for x in range(0, width - size + 1, 4):
                score, contrast = _checker_score(small, x, y, size)
                consider(score, contrast, x, y, size)
    if best_contrast < 25 or best_score < 18:
        return None
    # Refine the coarse box at the downsampled resolution.
    coarse = (best_x, best_y, best_size)
    for size in range(max(70, coarse[2] - 3), min(max_size, coarse[2] + 3) + 1):
        for y in range(max(0, coarse[1] - 3), min(height - size, coarse[1] + 3) + 1):
            for x in range(max(0, coarse[0] - 3), min(width - size, coarse[0] + 3) + 1):
                score, contrast = _checker_score(small, x, y, size)
                consider(score, contrast, x, y, size)
    scale = image.width / small.width
    box = (round(best_x * scale), round(best_y * scale), round(best_size * scale))
    if box[0] + box[2] > image.width or box[1] + box[2] > image.height:
        return None
    return box


def board_box(image: Image.Image, spec: Optional[str]) -> tuple[int, int, int]:
    width, height = image.size
    if spec:
        try:
            x, y, size = (int(part.strip()) for part in spec.split(","))
        except (ValueError, TypeError):
            raise ValueError("--board должен иметь формат X,Y,SIZE, например --board 0,380,1080")
        if size < 160 or x < 0 or y < 0 or x + size > width or y + size > height:
            raise ValueError(f"Неверная область доски {x},{y},{size}; размер скриншота {width}x{height}.")
        return x, y, size
    detected = find_board_box(image)
    if detected:
        return detected
    size = min(width, height)
    return (width - size) // 2, (height - size) // 2, size


def sample_squares(image: Image.Image, box: tuple[int, int, int], user_color: chess.Color) -> list[list[list[int]]]:
    """Sample the inner part of each square; ignore borders and most highlights."""
    x, y, size = box
    result: list[list[list[int]]] = []
    for screen_row in range(8):
        row: list[list[int]] = []
        for screen_col in range(8):
            left = x + round((screen_col + 0.18) * size / 8)
            top = y + round((screen_row + 0.18) * size / 8)
            right = x + round((screen_col + 0.82) * size / 8)
            bottom = y + round((screen_row + 0.82) * size / 8)
            patch = image.crop((left, top, right, bottom)).resize((12, 12), Image.Resampling.BILINEAR)
            vals = list(patch.convert("RGB").getdata())
            # Reduce the influence of small cursor/animation artifacts by using a
            # coarse 4x4 grid of mean colors rather than every screenshot pixel.
            grid: list[int] = []
            for gy in range(4):
                for gx in range(4):
                    pixels = [vals[py * 12 + px] for py in range(gy * 3, gy * 3 + 3) for px in range(gx * 3, gx * 3 + 3)]
                    grid.extend(round(sum(p[channel] for p in pixels) / len(pixels)) for channel in range(3))
            row.append(grid)
        result.append(row)

    # Screen-cell coordinates to chess squares. Black at the bottom means the
    # board is rotated 180 degrees compared with the usual white-at-bottom view.
    flat: list[list[int]] = [[0] * 48 for _ in range(64)]
    for sr in range(8):
        for sc in range(8):
            if user_color == chess.WHITE:
                square = chess.square(sc, 7 - sr)
            else:
                square = chess.square(7 - sc, sr)
            flat[square] = result[sr][sc]
    return flat  # type: ignore[return-value]


def rotate_samples(samples: list[list[int]]) -> list[list[int]]:
    """Convert samples between the two 180-degree board orientations."""
    return [samples[chess.square_mirror(square)] for square in chess.SQUARES]


def square_diffs(old: list[list[int]], new: list[list[int]]) -> list[int]:
    return [sum(abs(a - b) for a, b in zip(old[i], new[i])) // len(old[i]) for i in range(64)]


def describe_piece_move(board: chess.Board, move: chess.Move) -> str:
    piece = board.piece_at(move.from_square)
    if piece is None:
        return f"{chess.square_name(move.from_square)}–{chess.square_name(move.to_square)}"
    names = {
        chess.PAWN: "пешка", chess.KNIGHT: "конь", chess.BISHOP: "слон",
        chess.ROOK: "ладья", chess.QUEEN: "ферзь", chess.KING: "король",
    }
    side = "белых" if piece.color else "чёрных"
    return f"{names[piece.piece_type]} {side}: {chess.square_name(move.from_square)}→{chess.square_name(move.to_square)}"


def affected_squares(board: chess.Board, move: chess.Move) -> set[int]:
    affected = {move.from_square, move.to_square}
    if board.is_castling(move):
        rank = chess.square_rank(move.from_square)
        if chess.square_file(move.to_square) > chess.square_file(move.from_square):
            affected.update({chess.square(7, rank), chess.square(5, rank)})
        else:
            affected.update({chess.square(0, rank), chess.square(3, rank)})
    if board.is_en_passant(move):
        captured_rank = chess.square_rank(move.from_square)
        affected.add(chess.square(chess.square_file(move.to_square), captured_rank))
    return affected


def infer_move(board: chess.Board, old: list[list[int]], new: list[list[int]], force_guess: bool = False) -> tuple[Optional[chess.Move], int, int]:
    diffs = square_diffs(old, new)
    # The values are mean RGB changes per coarse image cell. Ignore slight
    # rendering noise, then favor legal moves explaining the changed squares.
    if max(diffs, default=0) < (3 if force_guess else 5):
        return None, 0, 0
    candidates: list[tuple[int, chess.Move, int]] = []
    for move in board.legal_moves:
        affected = affected_squares(board, move)
        inside = sum(min(diffs[sq], 90) for sq in affected)
        outside = sum(min(diffs[sq], 90) for sq in range(64) if sq not in affected)
        changed_inside = sum(diffs[sq] >= 6 for sq in affected)
        # Two squares normally change; promotions and special moves are covered
        # by the same affected-square calculation.
        score = inside * 10 - outside * 14
        if changed_inside < 2:
            score -= (2 - changed_inside) * 500
        candidates.append((score, move, changed_inside))
    if not candidates:
        return None, 0, 0
    candidates.sort(key=lambda item: item[0], reverse=True)
    best_score, best_move, changed_inside = candidates[0]
    second_score = candidates[1][0] if len(candidates) > 1 else -10_000
    confident = best_score >= 180 and changed_inside >= 2 and best_score - second_score >= 35
    if not confident and (not force_guess or changed_inside < 1):
        return None, best_score, best_score - second_score
    # Select queen if four promotion moves share the same visual transition.
    if best_move.promotion:
        best_move = chess.Move(best_move.from_square, best_move.to_square, promotion=chess.QUEEN)
    return best_move, best_score, best_score - second_score


def load_engine(path: Optional[str], engine_args: str, threads: int, search_seconds: float):
    executable = path or shutil.which("stockfish")
    if not executable:
        raise RuntimeError("Stockfish не найден. Запусти install_termux.sh или укажи --engine /путь/к/движку.")
    command = shlex.split(executable) + shlex.split(engine_args)
    if command[0].lower().endswith(".js"):
        node = shutil.which("node")
        if not node:
            raise RuntimeError("Для движка Stockfish.js установи Node.js: pkg install nodejs-lts")
        command.insert(0, node)
    engine = chess.engine.SimpleEngine.popen_uci(command)
    options = engine.options
    config = {}
    if "Threads" in options:
        config["Threads"] = threads
    if "Hash" in options:
        config["Hash"] = 64
    if config:
        engine.configure(config)
    return engine, chess.engine.Limit(time=search_seconds)


def write_state(path: Path, board: chess.Board, color: chess.Color, box: tuple[int, int, int], baseline: list[list[int]], moves: list[str], board_orientation: chess.Color) -> None:
    data = {
        "version": 1,
        "user_color": "white" if color else "black",
        "board_box": list(box),
        "board_orientation_white_bottom": bool(board_orientation),
        "fen": board.fen(),
        "baseline": baseline,
        "moves_uci": moves,
        "updated": now(),
    }
    temp = path.with_suffix(".tmp")
    temp.write_text(json.dumps(data, separators=(",", ":")), encoding="utf-8")
    temp.replace(path)


def append_log(path: Path, text: str) -> None:
    with path.open("a", encoding="utf-8") as stream:
        stream.write(f"{now()}  {text}\n")


def main() -> int:
    parser = argparse.ArgumentParser(description="Termux chess adviser for offline analysis: screenshots + Stockfish.")
    parser.add_argument("--engine", help="Path to native Stockfish or Stockfish.js (default: Termux `stockfish`)")
    parser.add_argument("--engine-args", default="", help="Optional arguments for the engine command")
    parser.add_argument("--threads", type=int, default=4, help="Stockfish threads (default: 4)")
    parser.add_argument("--seconds", type=float, default=1.0, help="Engine search time per recommendation (default: 1 second)")
    parser.add_argument("--interval", type=float, default=3.0, help="Screenshot interval in seconds (default: 3)")
    parser.add_argument("--board", help="Board bounds in screenshot pixels: X,Y,SIZE (default: centered square)")
    parser.add_argument("--new", action="store_true", help="Start a new game from the standard initial position")
    parser.add_argument("--color", choices=("white", "black"), help="Set side without the terminal prompt")
    parser.add_argument("--float", action="store_true", help="Format move output for a movable Termux:Float terminal window")
    parser.add_argument("--confirm-moves", action="store_true", help="Ask yes/no in terminal before accepting each detected move")
    parser.add_argument("--capture", choices=("termux", "adb"), default="termux", help="Screenshot backend (default: Termux:API)")
    args = parser.parse_args()
    if args.threads < 1 or args.seconds <= 0 or args.interval <= 0:
        parser.error("threads, seconds, and interval must be positive")

    ROOT.mkdir(parents=True, exist_ok=True)
    shots = ROOT / "screenshots"
    moves_dir = ROOT / "moves"
    shots.mkdir(exist_ok=True)
    moves_dir.mkdir(exist_ok=True)
    latest = shots / "latest.png"
    state_file = ROOT / "state.json"
    log_file = ROOT / "moves.txt"
    outcome_file = ROOT / "manual_result.txt"
    finished_file = ROOT / "finished.flag"
    if finished_file.exists() and not args.new:
        print("Предыдущая партия завершена. Для новой партии запусти с --new.")
        return 0
    if args.new:
        finished_file.unlink(missing_ok=True)
        for old_image in [latest, *moves_dir.glob("*.png")]:
            old_image.unlink(missing_ok=True)
    color = get_color(args.color)

    # Ignore all non-board captures. Wait here until a valid checkerboard is
    # actually visible, rather than initializing a chess position from any app.
    try:
        capture(latest, args.capture)
        image = Image.open(latest).convert("RGB")
        box = board_box(image, args.board)
        waiting_for_board = not board_is_visible(image, box)
        if waiting_for_board:
            print("Шахматная доска не найдена; пропускаю кадры и жду ее появления.")
        while waiting_for_board:
            time.sleep(args.interval)
            capture(latest, args.capture)
            image = Image.open(latest).convert("RGB")
            box = board_box(image, args.board)
            waiting_for_board = not board_is_visible(image, box)
        print("Шахматная доска найдена.")
    except Exception as exc:
        print(f"Ошибка снимка/области доски: {exc}", file=sys.stderr)
        return 1

    board = chess.Board()
    moves: list[str] = []
    board_orientation = color
    baseline = sample_squares(image, box, board_orientation)
    resumed = False
    if state_file.exists() and not args.new:
        try:
            saved = json.loads(state_file.read_text(encoding="utf-8"))
            if saved.get("user_color") == ("white" if color else "black") and saved.get("board_box") == list(box):
                board = chess.Board(saved["fen"])
                moves = list(saved.get("moves_uci", []))
                board_orientation = bool(saved.get("board_orientation_white_bottom", color))
                baseline = saved["baseline"]
                resumed = True
        except (OSError, ValueError, KeyError, TypeError):
            pass
    if not resumed:
        append_log(log_file, "Новая партия; стандартная начальная позиция. Цвет пользователя: " + ("белые" if color else "черные"))
        write_state(state_file, board, color, box, baseline, moves, board_orientation)

    print(f"Снимок {image.width}x{image.height}; доска x={box[0]}, y={box[1]}, размер={box[2]}.")
    print("Сессия восстановлена." if resumed else "Новая партия готова.")
    print("Цвета и типы всех фигур веду из стандартной расстановки и подтвержденных ходов.")
    if args.confirm_moves:
        print("На каждое распознанное изменение спрошу подтверждение: да/нет.")
    print(f"Захват: {args.capture}; интервал {args.interval:g} сек.; данные: {ROOT}")

    try:
        engine, limit = load_engine(args.engine, args.engine_args, args.threads, args.seconds)
    except Exception as exc:
        print(f"Ошибка Stockfish: {exc}", file=sys.stderr)
        return 1

    pending: Optional[chess.Move] = None
    pending_count = 0
    was_missing = False
    last_unmatched: tuple[str, ...] = ()

    def clear_game_images() -> None:
        for path in [latest, *moves_dir.glob("*.png")]:
            try:
                path.unlink(missing_ok=True)
            except OSError:
                pass
        for path in (state_file, outcome_file):
            try:
                path.unlink(missing_ok=True)
            except OSError:
                pass

    def finish_game(message: str) -> None:
        append_log(log_file, "Завершение партии: " + message)
        print(message)
        clear_game_images()
        finished_file.write_text(message + "\n", encoding="utf-8")

    def automatic_result() -> Optional[str]:
        outcome = board.outcome(claim_draw=True)
        if outcome is None:
            return None
        if outcome.winner is None:
            return f"Партия завершена: ничья ({outcome.termination.name})."
        winner = "белые" if outcome.winner else "черные"
        personal = "ты выиграл" if outcome.winner == color else "ты проиграл"
        return f"Партия завершена: {winner} выиграли, {personal} ({outcome.termination.name})."

    def recommend() -> None:
        if board.turn != color:
            print("Ход соперника; жду изменения позиции.")
            return
        move = engine.play(board, limit).move
        san = board.san(move)
        uci = move.uci()
        if args.float:
            display_move(san, uci)
        else:
            print(f"\n>>> ТВОЙ ХОД: {san} ({uci})\n", flush=True)
        append_log(log_file, f"Рекомендация: {san} ({uci}); FEN {board.fen()}")

    try:
        if automatic_result():
            finish_game(automatic_result() or "Партия завершена.")
            return 0
        recommend()
        while True:
            time.sleep(args.interval)

            if outcome_file.exists():
                result = outcome_file.read_text(encoding="utf-8").strip().lower()
                if result in {"win", "loss", "draw"}:
                    outcome_file.unlink(missing_ok=True)
                    label = {"win": "победа", "loss": "поражение", "draw": "ничья"}[result]
                    finish_game(f"Результат отмечен: {label}.")
                    return 0

            try:
                capture(latest, args.capture)
                current_image = Image.open(latest).convert("RGB")
                if current_image.size != image.size:
                    raise ValueError("Размер экрана изменился; перезапусти бота.")
                visible = board_is_visible(current_image, box)
                current = sample_squares(current_image, box, board_orientation) if visible else None
            except Exception as exc:
                print(f"Снимок пропущен: {exc}")
                continue

            if not visible:
                if not was_missing:
                    print("Доска пропала из кадра — не анализирую этот и следующие снимки до ее возвращения.")
                was_missing = True
                pending = None
                pending_count = 0

            if not visible:
                continue

            if was_missing:
                # Keep the last confirmed baseline. If exactly one legal move
                # happened while the dialog covered the board, the ordinary
                # legal-move matcher can still recognize it after the dialog closes.
                was_missing = False

            if board.is_game_over(claim_draw=True):
                result = automatic_result()
                if result:
                    finish_game(result)
                    return 0
            found, score, margin = infer_move(board, baseline, current)  # type: ignore[arg-type]
            uncertain_confirmed = False
            if found is None:
                alternate_baseline = rotate_samples(baseline)
                alternate_current = rotate_samples(current)  # type: ignore[arg-type]
                alt_found, alt_score, alt_margin = infer_move(board, alternate_baseline, alternate_current)
                if alt_found is not None:
                    board_orientation = not board_orientation
                    baseline, current = alternate_baseline, alternate_current
                    found, score, margin = alt_found, alt_score, alt_margin
                    print("Автоматически исправил ориентацию доски (поворот 180°).")
                else:
                    diffs = square_diffs(baseline, current)  # type: ignore[arg-type]
                    signature = tuple(chess.square_name(sq) for sq, value in enumerate(diffs) if value >= 3)
                    guess, guess_score, _guess_margin = infer_move(board, baseline, current, force_guess=True)  # type: ignore[arg-type]
                    alt_guess, alt_guess_score, _ = infer_move(board, alternate_baseline, alternate_current, force_guess=True)
                    guess_is_alternate = alt_guess is not None and (guess is None or alt_guess_score > guess_score)
                    if guess_is_alternate:
                        guess = alt_guess
                    if signature and guess is not None and args.confirm_moves:
                        san_guess = board.san(guess)
                        print("Неуверенно распознал изменение клеток: " + ", ".join(signature))
                        piece_guess = describe_piece_move(board, guess)
                        if ask_yes_no(f"Распознан ход {piece_guess}, {san_guess}. Он действительно сделан?"):
                            if guess_is_alternate:
                                board_orientation = not board_orientation
                                baseline, current = alternate_baseline, alternate_current
                                print("Использую повёрнутую ориентацию доски.")
                            found = guess
                            pending = found
                            pending_count = 1
                            uncertain_confirmed = True
                            print("Принял подтверждение.")
                        else:
                            baseline = current  # type: ignore[assignment]
                            write_state(state_file, board, color, box, baseline, moves, board_orientation)
                            pending = None
                            pending_count = 0
                            last_unmatched = ()
                            print("Изменение отклонено; жду следующий ход.")
                            continue
                    elif signature and args.confirm_moves:
                        if ask_yes_no("Ход на доске уже сделан, но я не смог предложить фигуру/клетки?"):
                            print("Не удалось безопасно определить конкретный ход. Останавливаюсь, чтобы не считать позицию неверно.")
                            return 1
                        baseline = current  # type: ignore[assignment]
                        write_state(state_file, board, color, box, baseline, moves, board_orientation)
                        pending = None
                        pending_count = 0
                        last_unmatched = ()
                        print("Это не был ход; продолжаю наблюдение.")
                        continue
                    else:
                        if signature and signature != last_unmatched:
                            print("Изменились клетки " + ", ".join(signature) + ", но уверенного легального хода нет.")
                            print("Проверь, что окно не закрывает доску и доска целиком попадает в кадр.")
                        last_unmatched = signature
                        pending = None
                        pending_count = 0
                        continue
            if found == pending:
                pending_count += 1
            else:
                pending, pending_count = found, 1
            if pending_count < 2:
                continue  # confirm a stable board across two screenshots

            san = board.san(found)
            piece_description = describe_piece_move(board, found)
            if args.confirm_moves and not uncertain_confirmed:
                if not ask_yes_no(f"Распознал: {piece_description}; {san} ({found.uci()}). Этот ход сделан?"):
                    baseline = current  # type: ignore[assignment]
                    write_state(state_file, board, color, box, baseline, moves, board_orientation)
                    pending = None
                    pending_count = 0
                    print("Ход отклонен; продолжаю наблюдение.")
                    continue
            board.push(found)
            moves.append(found.uci())
            baseline = current  # type: ignore[assignment]
            snapshot = moves_dir / f"{len(moves):03d}_{found.uci()}.png"
            current_image.save(snapshot)
            append_log(log_file, f"Засечен ход: {san} ({found.uci()}); FEN {board.fen()}")
            write_state(state_file, board, color, box, baseline, moves, board_orientation)
            print(f"Ход на доске: {san} ({found.uci()})")
            pending = None
            pending_count = 0
            result = automatic_result()
            if result:
                finish_game(result)
                return 0
            recommend()
    except KeyboardInterrupt:
        print("\nОстановлено. Состояние партии сохранено.")
        write_state(state_file, board, color, box, baseline, moves, board_orientation)
    finally:
        engine.quit()
        unlock = shutil.which("termux-wake-unlock")
        if unlock:
            subprocess.run([unlock], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, check=False)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
