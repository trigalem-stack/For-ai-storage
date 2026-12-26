package ru.maiaoverlay.chess;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import ru.maiaoverlay.chess.chess.Board;
import ru.maiaoverlay.chess.vision.PieceClassifier;

/**
 * Тесты классификатора фигур на сгенерированных картинках
 * (tools/gen_test_images.py: оригинальные SVG cburnett с Lichess + Unicode-глифы).
 */
public class PieceClassifierTest {

    private static int expectedPiece(String name) {
        // name вида "wP"/"bK": вторая буква — тип, регистр задаёт цвет в pieceFromChar.
        char type = name.charAt(1);
        return Board.pieceFromChar(name.charAt(0) == 'w' ? Character.toUpperCase(type) : Character.toLowerCase(type));
    }

    private static void assertCell(String resource, int style, int expected) throws Exception {
        TestSupport.Img tile = TestSupport.tile8x8(TestSupport.load(resource));
        PieceClassifier.Reading[][] readings =
                PieceClassifier.classifyGridPixels(tile.pixels, tile.w, tile.h, style);
        assertEquals(resource + " style=" + style, expected, readings[0][0].piece);
    }

    @Test
    public void standardPiecesOnBothSquareColors() throws Exception {
        String[] names = {"wP", "wN", "wB", "wR", "wQ", "wK", "bP", "bN", "bB", "bR", "bQ", "bK"};
        for (String name : names) {
            for (String bg : new String[]{"light", "dark"}) {
                assertCell("/testdata/cell_" + name + "_" + bg + ".png",
                        PieceClassifier.STYLE_STANDARD, expectedPiece(name));
                assertCell("/testdata/cell_" + name + "_" + bg + ".png",
                        PieceClassifier.STYLE_AUTO, expectedPiece(name));
            }
        }
    }

    @Test
    public void unicodePiecesOnBothSquareColors() throws Exception {
        String[] names = {"wP", "wN", "wB", "wR", "wQ", "wK", "bP", "bN", "bB", "bR", "bQ", "bK"};
        for (String name : names) {
            for (String bg : new String[]{"light", "dark"}) {
                assertCell("/testdata/ucell_" + name + "_" + bg + ".png",
                        PieceClassifier.STYLE_UNICODE, expectedPiece(name));
            }
        }
    }

    @Test
    public void emptyCenterCellsOfStartBoardAreEmpty() throws Exception {
        TestSupport.Img board = TestSupport.load("/testdata/board_start_white_bottom.png");
        PieceClassifier.Reading[][] readings =
                PieceClassifier.classifyGridPixels(board.pixels, board.w, board.h, PieceClassifier.STYLE_AUTO);
        for (int r = 2; r < 6; r++) {
            for (int c = 0; c < 8; c++) {
                assertEquals(Board.EMPTY, readings[r][c].piece);
            }
        }
    }

    /**
     * Регрессия по скриншоту пользователя (Lichess, чёрные внизу, после 1.e4):
     * приложение принимало ладью a8 за коня и рисовало стрелку «ладья ходит как конь».
     * Экранный правый нижний угол при чёрных внизу — это a8 (ладья), рядом b8 (конь).
     */
    @Test
    public void rookAndKnightNotSwappedOnScreenshotPosition() throws Exception {
        TestSupport.Img board = TestSupport.load("/testdata/board_after_e4_black_bottom.png");
        PieceClassifier.Reading[][] readings =
                PieceClassifier.classifyGridPixels(board.pixels, board.w, board.h, PieceClassifier.STYLE_AUTO);
        // screen row 7 (низ) слева направо при чёрных внизу: h8 g8 f8 e8 d8 c8 b8 a8
        assertEquals(-Board.ROOK, readings[7][0].piece);
        assertEquals(-Board.KNIGHT, readings[7][1].piece);
        assertEquals(-Board.BISHOP, readings[7][2].piece);
        assertEquals(-Board.KING, readings[7][3].piece);
        assertEquals(-Board.QUEEN, readings[7][4].piece);
        assertEquals(-Board.BISHOP, readings[7][5].piece);
        assertEquals(-Board.KNIGHT, readings[7][6].piece);
        assertEquals(-Board.ROOK, readings[7][7].piece);
    }

    @Test
    public void confidencesAreSaneOnStartBoard() throws Exception {
        TestSupport.Img board = TestSupport.load("/testdata/board_start_white_bottom.png");
        PieceClassifier.Reading[][] readings =
                PieceClassifier.classifyGridPixels(board.pixels, board.w, board.h, PieceClassifier.STYLE_AUTO);
        int occupied = 0;
        int lowConf = 0;
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                if (readings[r][c].piece != Board.EMPTY) {
                    occupied++;
                    if (readings[r][c].confidence < 0.5) lowConf++;
                }
            }
        }
        assertEquals(32, occupied);
        assertTrue("низкоуверенных клеток слишком много: " + lowConf, lowConf <= 2);
    }
}
