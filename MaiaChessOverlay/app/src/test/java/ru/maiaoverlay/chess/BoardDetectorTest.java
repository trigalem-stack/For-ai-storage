package ru.maiaoverlay.chess;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import ru.maiaoverlay.chess.chess.Board;
import ru.maiaoverlay.chess.chess.ChessEngine;
import ru.maiaoverlay.chess.chess.MaiaLevels;
import ru.maiaoverlay.chess.vision.BoardDetector;
import ru.maiaoverlay.chess.vision.BoardScanner;
import ru.maiaoverlay.chess.vision.PieceClassifier;

/**
 * Сквозные тесты: детектор доски на синтетическом «скриншоте» (как у пользователя:
 * Lichess, тёмный UI сверху/снизу, доска на всю ширину, чёрные внизу после 1.e4)
 * + полное сканирование стартовых позиций в обеих ориентациях.
 */
public class BoardDetectorTest {

    @Test
    public void detectsBoardInScreenshotLikeImage() throws Exception {
        TestSupport.Img shot = TestSupport.load("/testdata/screenshot_after_e4.png");
        BoardDetector.Result r = BoardDetector.detectPixels(shot.pixels, shot.w, shot.h, null);
        assertNotNull(r);
        assertEquals(720, shot.w);
        assertTrue("left=" + r.left, Math.abs(r.left - 0) <= 12);
        assertTrue("top=" + r.top, Math.abs(r.top - 300) <= 12);
        assertTrue("right=" + r.right, Math.abs(r.right - 720) <= 12);
        assertTrue("bottom=" + r.bottom, Math.abs(r.bottom - 1020) <= 12);
        assertTrue(r.confidence > 0.4);
    }

    @Test
    public void detectsBoardWithHintToo() throws Exception {
        TestSupport.Img shot = TestSupport.load("/testdata/screenshot_after_e4.png");
        float[] hint = {0f, 300f / 1280f, 1f, 1020f / 1280f};
        BoardDetector.Result r = BoardDetector.detectPixels(shot.pixels, shot.w, shot.h, hint);
        assertNotNull(r);
        assertTrue("top=" + r.top, Math.abs(r.top - 300) <= 12);
        assertTrue("bottom=" + r.bottom, Math.abs(r.bottom - 1020) <= 12);
    }

    @Test
    public void screenshotPositionScansToExpectedFenAndEngineDoesNotMoveRookLikeKnight() throws Exception {
        TestSupport.Img shot = TestSupport.load("/testdata/screenshot_after_e4.png");
        BoardDetector.Result r = BoardDetector.detectPixels(shot.pixels, shot.w, shot.h, null);
        assertNotNull(r);
        TestSupport.Img crop = TestSupport.crop(shot,
                Math.round(r.left), Math.round(r.top),
                Math.round(r.right - r.left), Math.round(r.bottom - r.top));
        BoardScanner.Scan scan = BoardScanner.scanPixels(crop.pixels, crop.w, crop.h,
                PieceClassifier.STYLE_AUTO, BoardScanner.ORIENT_BLACK_BOTTOM, BoardScanner.SIDE_AUTO, null);
        assertTrue(scan.kingsOk);
        assertEquals("rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1", scan.fen);

        ChessEngine.AnalysisResult result = new ChessEngine().analyze(scan.board, MaiaLevels.byRating(1500));
        assertNotNull(result.bestMove);
        int movingPiece = scan.board.sq[result.bestMove.from];
        // Регрессия: стрелка не должна идти от ладьи «как от коня».
        assertTrue("ход " + result.bestSan + " из " + Board.squareName(result.bestMove.from),
                Math.abs(movingPiece) != Board.ROOK);
        assertFalse(result.bestSan.startsWith("R"));
    }

    @Test
    public void startPositionWhiteBottomScansExactly() throws Exception {
        TestSupport.Img board = TestSupport.load("/testdata/board_start_white_bottom.png");
        BoardScanner.Scan scan = BoardScanner.scanPixels(board.pixels, board.w, board.h,
                PieceClassifier.STYLE_AUTO, BoardScanner.ORIENT_WHITE_BOTTOM, BoardScanner.SIDE_AUTO, null);
        assertTrue(scan.kingsOk);
        assertEquals("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1", scan.fen);
    }

    @Test
    public void startPositionBlackBottomScansExactly() throws Exception {
        TestSupport.Img board = TestSupport.load("/testdata/board_start_black_bottom.png");
        BoardScanner.Scan scan = BoardScanner.scanPixels(board.pixels, board.w, board.h,
                PieceClassifier.STYLE_AUTO, BoardScanner.ORIENT_BLACK_BOTTOM, BoardScanner.SIDE_AUTO, null);
        assertTrue(scan.kingsOk);
        assertEquals("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR b KQkq - 0 1", scan.fen);
    }

    @Test
    public void startPositionAutoOrientationWhiteBottom() throws Exception {
        TestSupport.Img board = TestSupport.load("/testdata/board_start_white_bottom.png");
        BoardScanner.Scan scan = BoardScanner.scanPixels(board.pixels, board.w, board.h,
                PieceClassifier.STYLE_AUTO, BoardScanner.ORIENT_AUTO, BoardScanner.SIDE_AUTO, null);
        assertTrue(scan.whitePerspective);
        assertEquals("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1", scan.fen);
    }
}
