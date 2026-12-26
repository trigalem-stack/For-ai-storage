package ru.maiaoverlay.chess;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

import org.junit.BeforeClass;
import org.junit.Test;

import ru.maiaoverlay.chess.vision.BoardDetector;
import ru.maiaoverlay.chess.vision.BoardScanner;
import ru.maiaoverlay.chess.vision.BotBoardDetector;
import ru.maiaoverlay.chess.vision.PieceClassifier;
import ru.maiaoverlay.chess.vision.PureJavaCnn;

/**
 * Сквозные тесты чистой Java CNN (v1.3): тот самый инференс, что крутится на телефоне,
 * проверяется в JVM на реальных снимках — вашем скриншоте Lichess и фикстурах бота.
 * Никакого нативного кода: что зелёно здесь, то же работает на устройстве.
 */
public class PureJavaCnnTest {

    private static PureJavaCnn CNN;

    @BeforeClass
    public static void loadWeights() throws Exception {
        InputStream in = PureJavaCnnTest.class.getResourceAsStream("/cnn_weights.bin");
        assertNotNull("нет cnn_weights.bin в тестовых ресурсах", in);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        try (InputStream stream = in) {
            while ((n = stream.read(buf)) > 0) out.write(buf, 0, n);
        }
        CNN = new PureJavaCnn(out.toByteArray());
    }

    private static BoardScanner.Scan scanFixture(String resource) throws Exception {
        TestSupport.Img shot = TestSupport.load(resource);
        BotBoardDetector.Rect r = BotBoardDetector.locateBoard(shot.pixels, shot.w, shot.h);
        if (r == null) {
            // Фолбэк прежнего детектора — только чтобы тест диагностировал кроп.
            BoardDetector.Result d = BoardDetector.detectPixels(shot.pixels, shot.w, shot.h, null);
            assertNotNull("доска не найдена ни одним детектором: " + resource, d);
            r = new BotBoardDetector.Rect(
                    Math.round(d.left), Math.round(d.top), Math.round(d.right), Math.round(d.bottom));
        }
        TestSupport.Img crop = TestSupport.crop(shot, r.x0, r.y0, r.x1 - r.x0, r.y1 - r.y0);
        return BoardScanner.scanPixels(crop.pixels, crop.w, crop.h,
                PieceClassifier.STYLE_AUTO, BoardScanner.ORIENT_AUTO, BoardScanner.SIDE_AUTO, null, CNN);
    }

    @Test
    public void userScreenshotStartPositionScansExactly() throws Exception {
        BoardScanner.Scan scan = scanFixture("/testdata/user_startpos_lichess.png");
        assertTrue("должен использоваться CNN-путь", scan.usedCnn);
        assertTrue(scan.whitePerspective);
        assertTrue(scan.valid);
        assertEquals("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1", scan.fen);
    }

    @Test
    public void botStartposFixtureScansExactly() throws Exception {
        BoardScanner.Scan scan = scanFixture("/testdata/bot_fixture_startpos_cburnett.png");
        assertTrue(scan.usedCnn);
        assertTrue(scan.valid);
        assertEquals("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1", scan.fen);
    }

    @Test
    public void botMidgameMeridaScansExactly() throws Exception {
        BoardScanner.Scan scan = scanFixture("/testdata/bot_fixture_midgame_merida.png");
        assertTrue(scan.usedCnn);
        assertTrue(scan.whitePerspective);
        assertTrue(scan.valid);
        // Эталон бота: r1bq1rk1/pp2ppbp/2np1np1/8/3NP3/2N1BP2/PPPQ2PP/R3KB1R w KQ - 5 9
        assertTrue("FEN=" + scan.fen,
                scan.fen.startsWith("r1bq1rk1/pp2ppbp/2np1np1/8/3NP3/2N1BP2/PPPQ2PP/R3KB1R w KQ - "));
    }

    private static BoardScanner.Scan scanStrict(String resource,
                                                int ex0, int ey0, int ex1, int ey1) throws Exception {
        TestSupport.Img shot = TestSupport.load(resource);
        BotBoardDetector.Rect r = BotBoardDetector.locateBoard(shot.pixels, shot.w, shot.h);
        assertNotNull("детектор бота не нашёл доску: " + resource, r);
        assertTrue("x0=" + r.x0 + " ожид. " + ex0, Math.abs(r.x0 - ex0) <= 12);
        assertTrue("y0=" + r.y0 + " ожид. " + ey0, Math.abs(r.y0 - ey0) <= 12);
        assertTrue("x1=" + r.x1 + " ожид. " + ex1, Math.abs(r.x1 - ex1) <= 12);
        assertTrue("y1=" + r.y1 + " ожид. " + ey1, Math.abs(r.y1 - ey1) <= 12);
        TestSupport.Img crop = TestSupport.crop(shot, r.x0, r.y0, r.x1 - r.x0, r.y1 - r.y0);
        return BoardScanner.scanPixels(crop.pixels, crop.w, crop.h,
                PieceClassifier.STYLE_AUTO, BoardScanner.ORIENT_AUTO, BoardScanner.SIDE_AUTO, null, CNN);
    }

    // --- Неидеальные условия: поля/UI, координаты, темы, JPEG, размытие, маленькая доска ---

    @Test
    public void stressMarginsLabelsBrownStart() throws Exception {
        BoardScanner.Scan scan = scanStrict("/testdata/stress1_margins_labels.png", 36, 260, 684, 908);
        assertTrue(scan.usedCnn);
        assertTrue(scan.valid);
        assertEquals("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1", scan.fen);
    }

    @Test
    public void stressBlueBlurJpegBlackBottomStart() throws Exception {
        BoardScanner.Scan scan = scanStrict("/testdata/stress2_blue_blur.png", 0, 190, 720, 910);
        assertTrue(scan.usedCnn);
        assertTrue(!scan.whitePerspective);
        assertTrue(scan.valid);
        assertEquals("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR b KQkq - 0 1", scan.fen);
    }

    @Test
    public void stressSmallGreenAfterE4() throws Exception {
        BoardScanner.Scan scan = scanStrict("/testdata/stress3_small_green.png", 100, 420, 620, 940);
        assertTrue(scan.usedCnn);
        assertTrue(!scan.whitePerspective);
        assertTrue(scan.valid);
        assertEquals("rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1", scan.fen);
    }

    @Test
    public void botEndgameAlphaScansExactlyBlackBottom() throws Exception {
        BoardScanner.Scan scan = scanFixture("/testdata/bot_fixture_endgame_alpha.png");
        assertTrue(scan.usedCnn);
        assertTrue(!scan.whitePerspective);
        assertTrue(scan.valid);
        // Эталон бота: 8/5pk1/6p1/8/3K4/8/5PP1/8 b - - 0 40 (чёрные внизу, ход чёрных по правилу низа)
        assertTrue("FEN=" + scan.fen,
                scan.fen.startsWith("8/5pk1/6p1/8/3K4/8/5PP1/8 b - - "));
    }
}
