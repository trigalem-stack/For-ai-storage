#!/usr/bin/env python3
"""Проверка готовой CNN-модели фигур (assets/models/piece_classifier.onnx) на тестовых досках.

Модель и препроцессинг — из готового проекта OpenCV-Chess-Bot (7dpk):
вход 48x48, INTER_AREA, каналы BGR, выход logits по 13 классам
(empty, wP, wN, wB, wR, wQ, wK, bP, bN, bB, bR, bQ, bK).
Запуск в CI: pip install onnxruntime opencv-python-headless numpy && python3 tools/eval_cnn_model.py
"""
import os
import sys

import cv2
import numpy as np
import onnxruntime as ort

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
MODEL = os.path.join(ROOT, "app/src/main/assets/models/piece_classifier.onnx")
TESTDATA = os.path.join(ROOT, "app/src/test/resources/testdata")
CLASSES = ["empty", "wP", "wN", "wB", "wR", "wQ", "wK", "bP", "bN", "bB", "bR", "bQ", "bK"]
SIZE = 48


def classify_board(sess, board_bgr):
    h, w = board_bgr.shape[:2]
    batch = np.zeros((64, 3, SIZE, SIZE), dtype=np.float32)
    for r in range(8):
        for c in range(8):
            y0, y1 = int(r * h / 8), int((r + 1) * h / 8)
            x0, x1 = int(c * w / 8), int((c + 1) * w / 8)
            cell = cv2.resize(board_bgr[y0:y1, x0:x1], (SIZE, SIZE), interpolation=cv2.INTER_AREA)
            batch[r * 8 + c] = (cell.astype(np.float32) / 255.0).transpose(2, 0, 1)  # BGR, как в оригинале
    logits = sess.run(None, {"squares": batch})[0]
    idx = logits.argmax(axis=1)
    shifted = logits - logits.max(axis=1, keepdims=True)
    exp = np.exp(shifted)
    probs = exp / exp.sum(axis=1, keepdims=True)
    grid = [[CLASSES[idx[r * 8 + c]] for c in range(8)] for r in range(8)]
    return grid, float(probs.max(axis=1).min())


def grid_from_fen_screen(fen, white_bottom):
    placement = fen.split()[0]
    rows = placement.split("/")
    board = {}
    for ri, row in enumerate(rows):
        f = 0
        for ch in row:
            if ch.isdigit():
                f += int(ch)
            else:
                board[(ri, f)] = ("w" + ch.upper()) if ch.isupper() else ("b" + ch.upper())
                f += 1
    grid = []
    for r in range(8):
        line = []
        for c in range(8):
            if white_bottom:
                key = (r, c)
            else:
                key = (7 - r, 7 - c)
            line.append(board.get(key, "empty"))
        grid.append(line)
    return grid


CASES = [
    ("board_start_white_bottom.png",
     "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1", True, None),
    ("board_start_black_bottom.png",
     "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1", False, None),
    ("board_after_e4_black_bottom.png",
     "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1", False, None),
    # Реальный скриншот пользователя (Lichess, стартовая позиция, никто не ходил):
    # прямоугольник доски найден готовым locate_board бота на этой же картинке.
    ("user_startpos_lichess.png",
     "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1", True, (0, 439, 719, 1159)),
    # синтетический «скриншот» как у пользователя: доска с y=300, чёрные внизу, после 1.e4
    ("screenshot_after_e4.png",
     "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1", False, (0, 300, 720, 1020)),
]


def main():
    if not os.path.exists(MODEL):
        print(f"FAIL: нет модели {MODEL}")
        return 1
    sess = ort.InferenceSession(MODEL, providers=["CPUExecutionProvider"])
    failures = 0
    for filename, fen, white_bottom, crop in CASES:
        img = cv2.imread(os.path.join(TESTDATA, filename))
        if img is None:
            print(f"FAIL {filename}: не читается")
            failures += 1
            continue
        if crop is not None:
            x0, y0, x1, y1 = crop
            img = img[y0:y1, x0:x1]
        grid, min_conf = classify_board(sess, img)
        expected = grid_from_fen_screen(fen, white_bottom)
        if grid == expected:
            print(f"PASS {filename} (min confidence {min_conf:.3f})")
        else:
            failures += 1
            print(f"FAIL {filename} (min confidence {min_conf:.3f})")
            for r in range(8):
                for c in range(8):
                    if grid[r][c] != expected[r][c]:
                        print(f"  клетка ({r},{c}): получено {grid[r][c]}, ожидалось {expected[r][c]}")
    print("OK" if failures == 0 else f"{failures} CASE(S) FAILED")
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
