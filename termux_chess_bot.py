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


def send_notification(text: str, interactive: bool = True) -> None:
    exe = shutil.which("termux-notification")
    if not exe:
        print("Уведомления недоступны: установи Termux:API (pkg install termux-api).")
        return
    command = [exe, "--id", "73502", "--title", "Шахматный помощник", "--content", text]
    if interactive:
        action_script = shlex.quote(str(Path(__file__).resolve().parent / "chess_notifications.sh"))
        command.extend([
            "--button1", "Ввести ход", "--button1-action", f"bash {action_script} input",
            "--button2", "Победа", "--button2-action", f"bash {action_script} win",
            "--button3", "Поражение", "--button3-action", f"bash {action_script} loss",
        ])
    try:
        subprocess.run(command, check=False, timeout=10, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    except (OSError, subprocess.TimeoutExpired):
        print("Не удалось отправить уведомление через Termux:API.")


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
    # Default assumes the chessboard is the largest centered square on screen.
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


def square_diffs(old: list[list[int]], new: list[list[int]]) -> list[int]:
    return [sum(abs(a - b) for a, b in zip(old[i], new[i])) // len(old[i]) for i in range(64)]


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


def infer_move(board: chess.Board, old: list[list[int]], new: list[list[int]]) -> tuple[Optional[chess.Move], int, int]:
    diffs = square_diffs(old, new)
    # The values are mean RGB changes per coarse image cell. Ignore slight
    # rendering noise, then favor legal moves explaining the changed squares.
    if max(diffs, default=0) < 5:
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
    if best_score < 180 or changed_inside < 2 or best_score - second_score < 35:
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


def write_state(path: Path, board: chess.Board, color: chess.Color, box: tuple[int, int, int], baseline: list[list[int]], moves: list[str]) -> None:
    data = {
        "version": 1,
        "user_color": "white" if color else "black",
        "board_box": list(box),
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
    parser.add_argument("--notify", action="store_true", help="Send move suggestions and input actions to Android notifications")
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
    manual_file = ROOT / "manual_move.txt"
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
        waiting_notice_sent = False
        while not board_is_visible(image, box):
            print("Шахматная доска не найдена в области снимка; этот кадр пропущен.")
            if args.notify and not waiting_notice_sent:
                send_notification("Пока не вижу шахматную доску; жду и игнорирую остальные снимки.")
                waiting_notice_sent = True
            time.sleep(args.interval)
            capture(latest, args.capture)
            image = Image.open(latest).convert("RGB")
            box = board_box(image, args.board)
    except Exception as exc:
        print(f"Ошибка снимка/области доски: {exc}", file=sys.stderr)
        return 1

    board = chess.Board()
    moves: list[str] = []
    baseline = sample_squares(image, box, color)
    resumed = False
    if state_file.exists() and not args.new:
        try:
            saved = json.loads(state_file.read_text(encoding="utf-8"))
            if saved.get("user_color") == ("white" if color else "black") and saved.get("board_box") == list(box):
                board = chess.Board(saved["fen"])
                moves = list(saved.get("moves_uci", []))
                baseline = saved["baseline"]
                resumed = True
        except (OSError, ValueError, KeyError, TypeError):
            pass
    if not resumed:
        append_log(log_file, "Новая партия; стандартная начальная позиция. Цвет пользователя: " + ("белые" if color else "черные"))
        write_state(state_file, board, color, box, baseline, moves)

    print(f"Снимок {image.width}x{image.height}; доска x={box[0]}, y={box[1]}, размер={box[2]}.")
    print("Сессия восстановлена." if resumed else "Новая партия готова.")
    print(f"Захват: {args.capture}; интервал {args.interval:g} сек.; данные: {ROOT}")

    try:
        engine, limit = load_engine(args.engine, args.engine_args, args.threads, args.seconds)
    except Exception as exc:
        print(f"Ошибка Stockfish: {exc}", file=sys.stderr)
        return 1

    pending: Optional[chess.Move] = None
    pending_count = 0
    was_missing = False

    def clear_game_images() -> None:
        for path in [latest, *moves_dir.glob("*.png")]:
            try:
                path.unlink(missing_ok=True)
            except OSError:
                pass
        for path in (state_file, manual_file, outcome_file):
            try:
                path.unlink(missing_ok=True)
            except OSError:
                pass

    def finish_game(message: str) -> None:
        append_log(log_file, "Завершение партии: " + message)
        print(message)
        if args.notify:
            send_notification(message, interactive=False)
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
            message = "Ход соперника. Введи его ход кнопкой «Ввести ход» или дождись распознавания доски."
            print(message)
            if args.notify:
                send_notification(message)
            return
        move = engine.play(board, limit).move
        san = board.san(move)
        message = f"Твой ход: {san} ({move.uci()}). Выполни его вручную."
        print(f"\n>>> {message}\n")
        if args.notify:
            send_notification(message)
        append_log(log_file, f"Рекомендация: {san} ({move.uci()}); FEN {board.fen()}")

    def parse_user_move(text: str) -> chess.Move:
        text = text.strip()
        try:
            move = board.parse_uci(text)
        except ValueError:
            move = board.parse_san(text)
        if move not in board.legal_moves:
            raise ValueError("Этот ход сейчас нелегален.")
        return move

    try:
        if automatic_result():
            finish_game(automatic_result() or "Партия завершена.")
            return 0
        recommend()
        while True:
            time.sleep(args.interval)

            if outcome_file.exists():
                result = outcome_file.read_text(encoding="utf-8").strip().lower()
                if result in {"win", "loss"}:
                    outcome_file.unlink(missing_ok=True)
                    finish_game("Результат отмечен: " + ("победа." if result == "win" else "поражение."))
                    return 0

            try:
                capture(latest, args.capture)
                current_image = Image.open(latest).convert("RGB")
                if board_box(current_image, args.board) != box:
                    raise ValueError("Размер экрана изменился; перезапусти бота с правильным --board.")
                visible = board_is_visible(current_image, box)
                current = sample_squares(current_image, box, color) if visible else None
            except Exception as exc:
                print(f"Снимок пропущен: {exc}")
                continue

            if not visible:
                if not was_missing:
                    print("Доска пропала из кадра — не анализирую этот и следующие снимки до ее возвращения.")
                    if args.notify:
                        send_notification("Доска не видна. Снимки пропускаю до ее появления.")
                was_missing = True
                pending = None
                pending_count = 0

            # A notification action opens termux-dialog and writes the typed
            # SAN/UCI move here; this works even while the board is off-screen.
            if manual_file.exists():
                manual_text = manual_file.read_text(encoding="utf-8").strip()
                manual_file.unlink(missing_ok=True)
                if manual_text:
                    try:
                        manual = parse_user_move(manual_text)
                        san = board.san(manual)
                        board.push(manual)
                        moves.append(manual.uci())
                        if visible and current is not None:
                            baseline = current
                        append_log(log_file, f"Ход введен вручную: {san} ({manual.uci()}); FEN {board.fen()}")
                        write_state(state_file, board, color, box, baseline, moves)
                        print(f"Введен ход: {san} ({manual.uci()})")
                        result = automatic_result()
                        if result:
                            finish_game(result)
                            return 0
                        recommend()
                    except (ValueError, chess.InvalidMoveError, chess.IllegalMoveError) as exc:
                        message = f"Ход «{manual_text}» не принят: {exc}. Введи SAN (например Nf3) или UCI (e2e4)."
                        print(message)
                        if args.notify:
                            send_notification(message)

            if not visible:
                continue

            if was_missing:
                # Do not infer a move spanning a period with no board in view.
                # Let the user enter a missed move through the notification.
                was_missing = False
                baseline = current  # type: ignore[assignment]
                write_state(state_file, board, color, box, baseline, moves)
                message = "Доска снова видна. Пропущенные во время скрытия ходы не угадываю; при необходимости введи их кнопкой уведомления."
                print(message)
                if args.notify:
                    send_notification(message)
                continue

            if board.is_game_over(claim_draw=True):
                result = automatic_result()
                if result:
                    finish_game(result)
                    return 0
            found, _score, _margin = infer_move(board, baseline, current)  # type: ignore[arg-type]
            if found is None:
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
            board.push(found)
            moves.append(found.uci())
            baseline = current  # type: ignore[assignment]
            snapshot = moves_dir / f"{len(moves):03d}_{found.uci()}.png"
            current_image.save(snapshot)
            append_log(log_file, f"Засечен ход: {san} ({found.uci()}); FEN {board.fen()}")
            write_state(state_file, board, color, box, baseline, moves)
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
        write_state(state_file, board, color, box, baseline, moves)
    finally:
        engine.quit()
        if args.notify:
            unlock = shutil.which("termux-wake-unlock")
            if unlock:
                subprocess.run([unlock], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, check=False)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
