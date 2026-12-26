package ru.maiaoverlay.chess;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import ru.maiaoverlay.chess.chess.Board;
import ru.maiaoverlay.chess.chess.ChessEngine;
import ru.maiaoverlay.chess.chess.MaiaLevels;
import ru.maiaoverlay.chess.ui.ArrowOverlayView;
import ai.onnxruntime.OrtException;
import ru.maiaoverlay.chess.vision.BoardScanner;
import ru.maiaoverlay.chess.vision.OnnxCnnRunner;
import ru.maiaoverlay.chess.vision.BotBoardDetector;
import ru.maiaoverlay.chess.vision.PieceClassifier;

/**
 * Тесты готового стека распознавания OpenCV-Chess-Bot (v1.2):
 *  — порт их градиент/Hough-детектора доски на синтетике и на фикстуре самого бота;
 *  — подготовка CNN-тензора (48×48, BGR, /255) и маппинг logits → фигуры;
 *  — правило старта: без прошлого скана ход принадлежит цвету внизу;
 *  — валидация бота: пешка на крайней горизонтали бракует позицию;
 *  — фолбэк: недоступный CNN-раннер → шаблонный классификатор v1.1.
 *
 * Сама ONNX-модель на JVM не запускается (нет нативных либ) — её точность
 * проверяется в CI отдельным скриптом tools/eval_cnn_model.py на тех же тестовых досках.
 */
public class CnnAndBotDetectorTest {

    // ---------------------------------------------------------- детектор бота

    @Test
    public void botDetectorFindsBoardInScreenshotLikeImage() throws Exception {
        TestSupport.Img shot = TestSupport.load("/testdata/screenshot_after_e4.png");
        BotBoardDetector.Rect r = BotBoardDetector.locateBoard(shot.pixels, shot.w, shot.h);
        assertNotNull("детектор бота не нашёл доску", r);
        assertTrue("x0=" + r.x0, Math.abs(r.x0 - 0) <= 15);
        assertTrue("y0=" + r.y0, Math.abs(r.y0 - 300) <= 15);
        assertTrue("x1=" + r.x1, Math.abs(r.x1 - 720) <= 15);
        assertTrue("y1=" + r.y1, Math.abs(r.y1 - 1020) <= 15);
    }

    @Test
    public void botDetectorFindsFullFrameBoard() throws Exception {
        TestSupport.Img board = TestSupport.load("/testdata/board_start_white_bottom.png");
        BotBoardDetector.Rect r = BotBoardDetector.locateBoard(board.pixels, board.w, board.h);
        assertNotNull(r);
        assertTrue("x0=" + r.x0, Math.abs(r.x0 - 0) <= 15);
        assertTrue("y0=" + r.y0, Math.abs(r.y0 - 0) <= 15);
        assertTrue("x1=" + r.x1, Math.abs(r.x1 - 800) <= 15);
        assertTrue("y1=" + r.y1, Math.abs(r.y1 - 800) <= 15);
    }

    @Test
    public void botDetectorOnOriginalBotFixture() throws Exception {
        // Фикстура из репозитория OpenCV-Chess-Bot (tests/fixtures/board_startpos_cburnett.png):
        // в оригинале locate_board возвращает ровно (0, 0, 512, 512).
        TestSupport.Img board = TestSupport.load("/testdata/bot_fixture_startpos_cburnett.png");
        BotBoardDetector.Rect r = BotBoardDetector.locateBoard(board.pixels, board.w, board.h);
        assertNotNull(r);
        assertTrue("x0=" + r.x0, Math.abs(r.x0 - 0) <= 15);
        assertTrue("y0=" + r.y0, Math.abs(r.y0 - 0) <= 15);
        assertTrue("x1=" + r.x1, Math.abs(r.x1 - 512) <= 15);
        assertTrue("y1=" + r.y1, Math.abs(r.y1 - 512) <= 15);
    }

    // ---------------------------------------------------------- CNN-тензор

    @Test
    public void cnnInputTensorShapeAndChannelOrder() {
        // Картинка 16×16: клетка (0,0) чисто красная (ARGB 0xFFFF0000) → канал B в тензоре = 0,
        // канал R = 1.0. Порядок BGR — как в оригинале (blobFromImages на BGR-кадре).
        int[] pixels = new int[16 * 16];
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                pixels[y * 16 + x] = 0xFF000000;
            }
        }
        pixels[0] = 0xFFFF0000; // клетка (0,0) при 16x16 — 2x2 пикселя; заливаем все 4 для надёжности
        pixels[1] = 0xFFFF0000;
        pixels[16] = 0xFFFF0000;
        pixels[17] = 0xFFFF0000;
        float[] input = PieceClassifier.buildCnnInput(pixels, 16, 16);
        assertEquals(64 * 3 * 48 * 48, input.length);
        // Клетка 0, канал B (offset 0), первый пиксель:
        assertEquals(0.0f, input[0], 1e-6);
        // Канал G:
        assertEquals(0.0f, input[48 * 48], 1e-6);
        // Канал R:
        assertEquals(1.0f, input[2 * 48 * 48], 1e-6);
    }

    @Test
    public void cnnClassMappingAndSoftmax() throws Exception {
        // Фейковый раннер: клетка 0 → класс wK (индекс 6), клетка 1 → empty (0).
        PieceClassifier.CnnRunner fake = input -> {
            float[][] logits = new float[64][13];
            logits[0][6] = 10f;
            for (int cell = 1; cell < 64; cell++) {
                logits[cell][0] = 10f;
            }
            return logits;
        };
        int[] pixels = new int[800 * 800];
        PieceClassifier.Reading[][] readings = PieceClassifier.classifyCnn(pixels, 800, 800, fake);
        assertEquals(Board.KING, readings[0][0].piece);
        assertTrue(readings[0][0].confidence > 0.99);
        assertEquals(Board.EMPTY, readings[0][1].piece);
        assertEquals(Board.EMPTY, readings[7][7].piece);
    }

    // ---------------------------------------------------------- сканнер и правило старта

    /** Логиты фейковой CNN, повторяющей заданную сетку фигур [64] кодами Board. */
    private static PieceClassifier.CnnRunner fakeRunnerForGrid(int[] gridByCell) {
        return input -> {
            float[][] logits = new float[64][13];
            for (int cell = 0; cell < 64; cell++) {
                int piece = gridByCell[cell];
                int cls = -1;
                for (int k = 0; k < PieceClassifier.CNN_CLASS_PIECE.length; k++) {
                    if (PieceClassifier.CNN_CLASS_PIECE[k] == piece) {
                        cls = k;
                        break;
                    }
                }
                if (cls < 0) fail("нет класса CNN для фигуры " + piece);
                logits[cell][cls] = 10f;
            }
            return logits;
        };
    }

    private static int[] startGridScreen(boolean whiteBottom) {
        int e = Board.EMPTY;
        int[] backWhite = {Board.ROOK, Board.KNIGHT, Board.BISHOP, Board.QUEEN,
                Board.KING, Board.BISHOP, Board.KNIGHT, Board.ROOK};
        int[] backBlackScreen = {-Board.ROOK, -Board.KNIGHT, -Board.BISHOP, -Board.KING,
                -Board.QUEEN, -Board.BISHOP, -Board.KNIGHT, -Board.ROOK}; // чёрные внизу: K на d
        int[] backBlack = {-Board.ROOK, -Board.KNIGHT, -Board.BISHOP, -Board.QUEEN,
                -Board.KING, -Board.BISHOP, -Board.KNIGHT, -Board.ROOK};
        int[] g = new int[64];
        if (whiteBottom) {
            int[] top = backBlack.clone();
            System.arraycopy(top, 0, g, 0, 8);
            for (int c = 0; c < 8; c++) g[8 + c] = -Board.PAWN;
            for (int c = 0; c < 8; c++) g[48 + c] = Board.PAWN;
            System.arraycopy(backWhite, 0, g, 56, 8);
        } else {
            System.arraycopy(backWhite, 0, g, 0, 8); // ой: для black-bottom сверху белые, K на d8
            // белый бэк-ранк на экране сверху при чёрных внизу = перевёрнутый: K на d, Q на e
            g[3] = Board.KING;
            g[4] = Board.QUEEN;
            for (int c = 0; c < 8; c++) g[8 + c] = Board.PAWN;
            for (int c = 0; c < 8; c++) g[48 + c] = -Board.PAWN;
            System.arraycopy(backBlackScreen, 0, g, 56, 8);
        }
        for (int i = 16; i < 48; i++) {
            if (g[i] == 0) g[i] = e;
        }
        return g;
    }

    @Test
    public void startOfGameSideIsBottomColorWhiteBottom() {
        int[] pixels = new int[800 * 800];
        BoardScanner.Scan scan = BoardScanner.scanPixels(pixels, 800, 800,
                PieceClassifier.STYLE_AUTO, BoardScanner.ORIENT_AUTO, BoardScanner.SIDE_AUTO, null,
                fakeRunnerForGrid(startGridScreen(true)));
        assertTrue(scan.usedCnn);
        assertTrue(scan.whitePerspective);
        assertTrue(scan.valid);
        assertEquals(Board.WHITE, scan.board.sideToMove);
        assertEquals("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1", scan.fen);
    }

    @Test
    public void startOfGameSideIsBottomColorBlackBottom() {
        int[] pixels = new int[800 * 800];
        BoardScanner.Scan scan = BoardScanner.scanPixels(pixels, 800, 800,
                PieceClassifier.STYLE_AUTO, BoardScanner.ORIENT_AUTO, BoardScanner.SIDE_AUTO, null,
                fakeRunnerForGrid(startGridScreen(false)));
        assertTrue(scan.usedCnn);
        assertFalse(scan.whitePerspective);
        assertTrue(scan.valid);
        assertEquals(Board.BLACK, scan.board.sideToMove);
        assertEquals("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR b KQkq - 0 1", scan.fen);
    }

    @Test
    public void pawnOnBackRankInvalidatesPosition() {
        int[] grid = startGridScreen(true);
        grid[0] = -Board.PAWN; // чёрная пешка на крайней горизонтали — брак по валидации бота
        int[] pixels = new int[800 * 800];
        BoardScanner.Scan scan = BoardScanner.scanPixels(pixels, 800, 800,
                PieceClassifier.STYLE_AUTO, BoardScanner.ORIENT_WHITE_BOTTOM, BoardScanner.SIDE_AUTO, null,
                fakeRunnerForGrid(grid));
        assertTrue(scan.pawnOnBackRank);
        assertFalse(scan.valid);
    }

    @Test
    public void botDetectorOnRealUserScreenshot() throws Exception {
        // Реальный снимок телефона пользователя: Lichess, стартовая позиция, никто не ходил.
        // Готовый locate_board бота на этой картинке (720x1600) даёт (0, 439, 719, 1159).
        TestSupport.Img shot = TestSupport.load("/testdata/user_startpos_lichess.png");
        assertEquals(720, shot.w);
        assertEquals(1600, shot.h);
        BotBoardDetector.Rect r = BotBoardDetector.locateBoard(shot.pixels, shot.w, shot.h);
        assertNotNull("детектор не нашёл доску на реальном скриншоте", r);
        assertTrue("x0=" + r.x0, Math.abs(r.x0 - 0) <= 12);
        assertTrue("y0=" + r.y0, Math.abs(r.y0 - 439) <= 12);
        assertTrue("x1=" + r.x1, Math.abs(r.x1 - 719) <= 12);
        assertTrue("y1=" + r.y1, Math.abs(r.y1 - 1159) <= 12);
    }

    @Test
    public void cnnOutputConversionHandlesAllFormats() throws Exception {
        float[][] m = new float[64][13];
        m[3][5] = 7f;
        assertEquals(7f, OnnxCnnRunner.toLogits(m)[3][5], 0f);

        float[] flat = new float[64 * 13];
        flat[3 * 13 + 5] = 9f;
        assertEquals(9f, OnnxCnnRunner.toLogits(flat)[3][5], 0f);

        Object[] rows = new Object[64];
        for (int i = 0; i < 64; i++) rows[i] = new float[13];
        ((float[]) rows[3])[5] = 11f;
        assertEquals(11f, OnnxCnnRunner.toLogits(rows)[3][5], 0f);

        Float[][] boxed = new Float[64][13];
        for (int i = 0; i < 64; i++) java.util.Arrays.fill(boxed[i], 0f);
        boxed[3][5] = 13f;
        Object[] boxedRows = boxed;
        assertEquals(13f, OnnxCnnRunner.toLogits(boxedRows)[3][5], 0f);

        try {
            OnnxCnnRunner.toLogits("junk");
            fail("мусорный выход CNN обязан отклоняться");
        } catch (OrtException expected) {
            // ожидаемо
        }
        try {
            OnnxCnnRunner.toLogits(new float[10][13]);
            fail("не 64 строки обязаны отклоняться");
        } catch (OrtException expected) {
            // ожидаемо
        }
    }

    @Test
    public void cellCentersMatchBoardCornersBothPerspectives() {
        // board.w=800 → клетка 100 px, центр клетки (0,0) = (50,50) и т.д.
        float[] c = ArrowOverlayView.cellCenterPx(0, true, 0f, 0f, 800f, 800f); // a8, белые внизу
        assertEquals(50f, c[0], 0.01f);
        assertEquals(50f, c[1], 0.01f);
        c = ArrowOverlayView.cellCenterPx(63, true, 0f, 0f, 800f, 800f); // h1
        assertEquals(750f, c[0], 0.01f);
        assertEquals(750f, c[1], 0.01f);
        c = ArrowOverlayView.cellCenterPx(52, true, 0f, 0f, 800f, 800f); // e2
        assertEquals(450f, c[0], 0.01f);
        assertEquals(650f, c[1], 0.01f);
        // Чёрные внизу: a8 уходит в правый нижний угол экрана, e2 — в (col3,row1).
        c = ArrowOverlayView.cellCenterPx(0, false, 0f, 0f, 800f, 800f);
        assertEquals(750f, c[0], 0.01f);
        assertEquals(750f, c[1], 0.01f);
        c = ArrowOverlayView.cellCenterPx(52, false, 0f, 0f, 800f, 800f);
        assertEquals(350f, c[0], 0.01f);
        assertEquals(150f, c[1], 0.01f);
    }

    @Test
    public void opponentKingInCheckIsInvalidPosition() {
        // Белые внизу (ход белых по правилу старта), но свой ферзь уже держит
        // чёрного короля e8 под шахом — в легальной партии так быть не может:
        // предыдущий ход не мог оставить короля соперника под ударом.
        int[] grid = new int[64];
        grid[0 * 8 + 4] = -Board.KING;   // e8
        grid[1 * 8 + 4] = Board.QUEEN; // e7 — шах по файлу
        grid[7 * 8 + 4] = Board.KING;  // e1
        int[] pixels = new int[800 * 800];
        BoardScanner.Scan scan = BoardScanner.scanPixels(pixels, 800, 800,
                PieceClassifier.STYLE_AUTO, BoardScanner.ORIENT_WHITE_BOTTOM, BoardScanner.SIDE_AUTO, null,
                fakeRunnerForGrid(grid));
        assertEquals(Board.WHITE, scan.board.sideToMove);
        assertTrue(scan.opponentKingInCheck);
        assertFalse(scan.valid);
    }

    @Test
    public void adjacentKingsIsInvalidPosition() {
        int[] grid = new int[64];
        grid[7 * 8 + 4] = Board.KING;  // e1
        grid[6 * 8 + 4] = -Board.KING;   // e2 — короли вплотную: недостижимо
        int[] pixels = new int[800 * 800];
        BoardScanner.Scan scan = BoardScanner.scanPixels(pixels, 800, 800,
                PieceClassifier.STYLE_AUTO, BoardScanner.ORIENT_WHITE_BOTTOM, BoardScanner.SIDE_AUTO, null,
                fakeRunnerForGrid(grid));
        assertTrue(scan.kingsAdjacent);
        assertFalse(scan.valid);
    }

    @Test
    public void suggestedMoveStartsExactlyOnMovingPieceCell() throws Exception {
        // Сквозная проверка жалобы пользователя «стрелка идёт не от той фигуры / между фигурами»:
        // клетка кружка (экранная клетка from-квадрата хода) в распознанной сетке обязана
        // содержать именно ходящую фигуру стороны хода, а центр кружка — точно центр этой клетки.
        TestSupport.Img board = TestSupport.load("/testdata/board_start_black_bottom.png");
        BoardScanner.Scan scan = BoardScanner.scanPixels(board.pixels, board.w, board.h,
                PieceClassifier.STYLE_AUTO, BoardScanner.ORIENT_AUTO, BoardScanner.SIDE_AUTO, null);
        assertFalse(scan.whitePerspective);
        assertEquals(Board.BLACK, scan.board.sideToMove); // правило старта: ход цвета внизу
        assertTrue(scan.valid);

        ChessEngine.AnalysisResult result = new ChessEngine().analyze(scan.board, MaiaLevels.byRating(1100));
        assertNotNull(result.bestMove);
        int from = result.bestMove.from;
        int piece = scan.board.sq[from];
        assertEquals(Board.BLACK, Integer.signum(piece));

        int[] cell = ArrowOverlayView.screenCellOf(from, scan.whitePerspective);
        assertEquals("в клетке кружка должна быть именно ходящая фигура",
                piece, scan.readings[cell[1]][cell[0]].piece);

        float[] center = ArrowOverlayView.cellCenterPx(from, scan.whitePerspective,
                0f, 0f, board.w, board.h);
        assertEquals((cell[0] + 0.5f) * board.w / 8f, center[0], 0.01f);
        assertEquals((cell[1] + 0.5f) * board.h / 8f, center[1], 0.01f);
        assertTrue(OverlayService.isLegalMove(scan.board, result.bestMove));
    }

    @Test
    public void brokenCnnFallsBackToTemplateClassifier() throws Exception {
        TestSupport.Img board = TestSupport.load("/testdata/board_start_white_bottom.png");
        PieceClassifier.CnnRunner broken = input -> {
            throw new RuntimeException("ONNX unavailable");
        };
        BoardScanner.Scan scan = BoardScanner.scanPixels(board.pixels, board.w, board.h,
                PieceClassifier.STYLE_AUTO, BoardScanner.ORIENT_WHITE_BOTTOM, BoardScanner.SIDE_AUTO, null,
                broken);
        assertFalse(scan.usedCnn);
        assertEquals("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1", scan.fen);
    }

}
