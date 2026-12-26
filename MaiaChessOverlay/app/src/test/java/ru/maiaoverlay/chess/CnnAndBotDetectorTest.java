package ru.maiaoverlay.chess;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import ru.maiaoverlay.chess.chess.Board;
import ru.maiaoverlay.chess.vision.BoardScanner;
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
        assertEquals(Board.W_KING, readings[0][0].piece);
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
        int[] backWhite = {Board.W_ROOK, Board.W_KNIGHT, Board.W_BISHOP, Board.W_QUEEN,
                Board.W_KING, Board.W_BISHOP, Board.W_KNIGHT, Board.W_ROOK};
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
            g[3] = Board.W_KING;
            g[4] = Board.W_QUEEN;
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

    private CnnAndBotDetectorTest() {
    }
}
