#!/usr/bin/env python3
"""Крошечный фейковый UCI-движок — только чтобы проверить обвязку annotate_pgn.py
без настоящего Stockfish. Оценка = материал + псевдослучайный шум от FEN."""
import hashlib
import sys

import chess

board = chess.Board()
VALS = {chess.PAWN: 100, chess.KNIGHT: 320, chess.BISHOP: 330,
        chess.ROOK: 500, chess.QUEEN: 900, chess.KING: 0}


def evaluate(b: chess.Board) -> int:
    s = 0
    for sq, piece in b.piece_map().items():
        v = VALS[piece.piece_type]
        s += v if piece.color == chess.WHITE else -v
    noise = int(hashlib.md5(b.fen().encode()).hexdigest()[:4], 16) % 61 - 30
    return s + noise


def main() -> None:
    global board
    for raw in sys.stdin:
        line = raw.strip()
        if line == "uci":
            print("id name FakeEval", flush=True)
            print("uciok", flush=True)
        elif line == "isready":
            print("readyok", flush=True)
        elif line == "ucinewgame":
            board = chess.Board()
        elif line.startswith("position"):
            parts = line.split()
            if "startpos" in parts:
                board = chess.Board()
                if "moves" in parts:
                    for mv in parts[parts.index("moves") + 1:]:
                        board.push_uci(mv)
            elif "fen" in parts:
                i = parts.index("fen")
                j = parts.index("moves") if "moves" in parts else len(parts)
                board = chess.Board(" ".join(parts[i + 1:j]))
                if "moves" in parts:
                    for mv in parts[parts.index("moves") + 1:]:
                        board.push_uci(mv)
        elif line.startswith("go"):
            score = evaluate(board)
            if board.turn == chess.BLACK:
                score = -score
            best = next(iter(board.legal_moves), None)
            if best is None:
                print("info depth 10 score cp 0 nodes 0", flush=True)
                print("bestmove (none)", flush=True)
            else:
                print(f"info depth 10 score cp {score} nodes 1000 pv {best}", flush=True)
                print(f"bestmove {best}", flush=True)
        elif line == "quit":
            break


if __name__ == "__main__":
    main()
