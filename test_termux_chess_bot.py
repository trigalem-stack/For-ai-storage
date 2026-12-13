import unittest
from unittest.mock import patch

import chess

from PIL import Image, ImageDraw

from termux_chess_bot import ask_yes_no, board_is_visible, describe_piece_move, find_board_box, infer_move


class MoveInferenceTests(unittest.TestCase):
    def test_yes_no_confirmation_accepts_russian_and_english(self):
        with patch("builtins.input", side_effect=["да"]):
            self.assertTrue(ask_yes_no("Ход уже сделан?"))
        with patch("builtins.input", side_effect=["n"]):
            self.assertFalse(ask_yes_no("Ход уже сделан?"))

    def test_tracks_piece_identity_from_standard_position(self):
        board = chess.Board()
        move = chess.Move.from_uci("g1f3")
        self.assertIn("конь белых", describe_piece_move(board, move))

    def test_auto_finds_offset_board_bounds(self):
        image = Image.new("RGB", (480, 800), "#222222")
        draw = ImageDraw.Draw(image)
        x, y, size = 42, 190, 390
        colors = ("#eeeeee", "#668855")
        for row in range(8):
            for col in range(8):
                left = x + col * size // 8
                top = y + row * size // 8
                right = x + (col + 1) * size // 8 - 1
                bottom = y + (row + 1) * size // 8 - 1
                draw.rectangle((left, top, right, bottom), fill=colors[(row + col) % 2])
        found = find_board_box(image)
        self.assertIsNotNone(found)
        assert found is not None
        self.assertLess(abs(found[0] - x), 20)
        self.assertLess(abs(found[1] - y), 20)
        self.assertLess(abs(found[2] - size), 30)

    def test_board_presence_uses_checkerboard_pattern(self):
        board_image = Image.new("RGB", (800, 800), "white")
        draw = ImageDraw.Draw(board_image)
        colors = ("#eeeeee", "#668855")
        for row in range(8):
            for col in range(8):
                draw.rectangle((col * 100, row * 100, (col + 1) * 100, (row + 1) * 100), fill=colors[(row + col) % 2])
        self.assertTrue(board_is_visible(board_image, (0, 0, 800)))
        self.assertFalse(board_is_visible(Image.new("RGB", (800, 800), "#777777"), (0, 0, 800)))

    @staticmethod
    def board_samples():
        return [[30 + ((square * 7 + index * 11) % 100) for index in range(48)] for square in range(64)]

    @staticmethod
    def alter(samples, squares):
        result = [row[:] for row in samples]
        for square in squares:
            result[square] = [value + 45 for value in result[square]]
        return result

    def test_infers_a_simple_legal_move(self):
        board = chess.Board()
        before = self.board_samples()
        after = self.alter(before, (chess.E2, chess.E4))
        move, _, _ = infer_move(board, before, after)
        self.assertEqual(move, chess.Move.from_uci("e2e4"))

    def test_ignores_unchanged_board(self):
        before = self.board_samples()
        move, _, _ = infer_move(chess.Board(), before, [row[:] for row in before])
        self.assertIsNone(move)

    def test_infers_castling_with_four_changed_squares(self):
        board = chess.Board("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1")
        before = self.board_samples()
        after = self.alter(before, (chess.E1, chess.G1, chess.H1, chess.F1))
        move, _, _ = infer_move(board, before, after)
        self.assertEqual(move, chess.Move.from_uci("e1g1"))


if __name__ == "__main__":
    unittest.main()
