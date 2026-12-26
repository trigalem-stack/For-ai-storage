package ru.maiaoverlay.chess.vision;

import android.graphics.Bitmap;

import java.util.Arrays;

import ru.maiaoverlay.chess.chess.Board;

/**
 * Классификация фигур по клетке.
 *
 * Основной путь (v1.2) — готовая CNN-модель из проекта OpenCV-Chess-Bot:
 * {@link #classifyCnn} готовит тензор 48×48 (BGR, INTER_AREA-подобный ресайз,
 * значения /255, порядок каналов как в оригинале на OpenCV) и скармливает
 * {@link CnnRunner} (реализация на ONNX Runtime — OnnxCnnRunner).
 * 13 классов: empty, wP wN wB wR wQ wK, bP bN bB bR bQ bK.
 *
 * Фолбэк — шаблонное сопоставление силуэтов (v1.1): на случай, если ONNX Runtime
 * не загрузился на конкретном устройстве.
 *
 * Шаблонный путь работает так:
 * 1) Фон клетки — медиана рамки клетки; фигура — пиксели, сильно отличающиеся от фона
 *    (порог по RGB-дистанции), во внутренней области 8..92% (не режем корону ферзя и края ладьи).
 * 2) Маску фигуры нормализуем по её bounding box к сетке 20×20 и сравниваем с битовыми
 *    шаблонами: набор STD — силуэты cburnett (Chess.com/Lichess, рендер оригинальных SVG),
 *    набор UNI — Unicode-глифы ♟ (залитые и контурные). Для коня шаблоны есть в обоих
 *    направлениях (белый/чёрный конь смотрят в разные стороны). Метрика — IoU-масок
 *    плюс штраф за соотношение сторон.
 * 3) Цвет: средняя яркость пикселей фигуры с порогом, зависящим от распознанного типа
 *    (у белого ферзя много чёрной обводки — его средняя яркость ~110 против ~50 у чёрного),
 *    рядом с порогом — доля светлых/тёмных пикселей «интерьера» маски (эрозия).
 *
 * На синтетических тестах (cburnett на 6 цветах досок × масштабы × сдвиги × размытие):
 * 864/864 клеток; Unicode-глифы DejaVu — 48/48. Юнит-тесты на тех же картинках лежат
 * в src/test (PieceClassifierTest, BoardDetectorTest) и гоняются в CI.
 *
 * Ядро работает с int[] ARGB-пикселями (без Android Bitmap), поэтому тестируется на JVM.
 */
public final class PieceClassifier {

    public static final int STYLE_AUTO = 0;
    public static final int STYLE_STANDARD = 1;
    public static final int STYLE_UNICODE = 2;

    public static class Reading {
        /** Фигура со знаком (как в Board) или EMPTY. */
        public int piece = Board.EMPTY;
        public double confidence = 1.0;
        public double coverage = 0.0;
    }

    private static final double DIST_THRESHOLD = 34.0;
    private static final int NORM = 20;

    // Битовые шаблоны 20×20 (20 строк × 20 бит), сгенерированы из рендеров cburnett SVG
    // и Unicode-глифов DejaVu (scripts/tools в репозитории, см. README). Порядок: P,N,B,R,Q,K,
    // для каждого типа — нормальный и зеркальный варианты белых и чёрных фигур.
    private static final int[] STD_TYPE = {1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 6, 6, 6, 6};
    private static final float[] STD_ASPECT = {1.3148f, 1.3148f, 1.3148f, 1.3148f, 1.0000f, 1.0000f, 1.0000f, 1.0000f, 1.0065f, 1.0065f, 1.0065f, 1.0065f, 1.1111f, 1.1111f, 1.1111f, 1.1111f, 0.9235f, 0.9235f, 0.9412f, 0.9412f, 1.0130f, 1.0130f, 1.0130f, 1.0130f};
    private static final int[][] STD_ROWS = {
            {8064, 16320, 16320, 16320, 16320, 32736, 65520, 65520, 65520, 65520, 32736, 65520, 131064, 262140, 524286, 524286, 1048575, 1048575, 1048575, 1048575}, // wP
            {8064, 16320, 16320, 16320, 16320, 32736, 65520, 65520, 65520, 65520, 32736, 65520, 131064, 262140, 524286, 524286, 1048575, 1048575, 1048575, 1048575}, // wP-mirror
            {8064, 16320, 16320, 16320, 16320, 32736, 65520, 65520, 65520, 65520, 32736, 65520, 131064, 262140, 524286, 524286, 1048575, 1048575, 1048575, 1048575}, // bP
            {8064, 16320, 16320, 16320, 16320, 32736, 65520, 65520, 65520, 65520, 32736, 65520, 131064, 262140, 524286, 524286, 1048575, 1048575, 1048575, 1048575}, // bP-mirror
            {800, 2032, 16352, 32752, 131064, 131064, 262140, 262140, 524286, 524286, 524287, 1048063, 1048191, 1048127, 1048350, 1048448, 1048512, 1048512, 1048544, 1048544}, // wN
            {19456, 65024, 32704, 65504, 131064, 131064, 262140, 262140, 524286, 524286, 1048574, 1047551, 1042431, 1034239, 495615, 8191, 16383, 16383, 32767, 32767}, // wN-mirror
            {800, 2032, 16352, 32752, 131064, 131064, 262140, 262140, 524286, 524286, 524287, 1048063, 1048191, 1048127, 1048350, 1048448, 1048512, 1048512, 1048544, 1048544}, // bN
            {19456, 65024, 32704, 65504, 131064, 131064, 262140, 262140, 524286, 524286, 1048574, 1047551, 1042431, 1034239, 495615, 8191, 16383, 16383, 32767, 32767}, // bN-mirror
            {1536, 3840, 3840, 3840, 8064, 16320, 32736, 32736, 65520, 65520, 32736, 32736, 16320, 32736, 32736, 32736, 16320, 262140, 1048575, 1048575}, // wB
            {1536, 3840, 3840, 3840, 8064, 16320, 32736, 32736, 65520, 65520, 32736, 32736, 16320, 32736, 32736, 32736, 16320, 262140, 1048575, 1048575}, // wB-mirror
            {1536, 3840, 3840, 3840, 8064, 16320, 32736, 32736, 65520, 65520, 32736, 32736, 16320, 32736, 32736, 32736, 16320, 262140, 1048575, 1048575}, // bB
            {1536, 3840, 3840, 3840, 8064, 16320, 32736, 32736, 65520, 65520, 32736, 32736, 16320, 32736, 32736, 32736, 16320, 262140, 1048575, 1048575}, // bB-mirror
            {495390, 524286, 524286, 524286, 262140, 131064, 131064, 131064, 131064, 131064, 131064, 131064, 131064, 131064, 262140, 262140, 262140, 1048575, 1048575, 1048575}, // wR
            {495390, 524286, 524286, 524286, 262140, 131064, 131064, 131064, 131064, 131064, 131064, 131064, 131064, 131064, 262140, 262140, 262140, 1048575, 1048575, 1048575}, // wR-mirror
            {495390, 524286, 524286, 524286, 262140, 131064, 131064, 131064, 131064, 131064, 131064, 131064, 131064, 131064, 262140, 262140, 262140, 1048575, 1048575, 1048575}, // bR
            {495390, 524286, 524286, 524286, 262140, 131064, 131064, 131064, 131064, 131064, 131064, 131064, 131064, 131064, 262140, 262140, 262140, 1048575, 1048575, 1048575}, // bR-mirror
            {1568, 61296, 321138, 976487, 935527, 419430, 157284, 227052, 229356, 262140, 262140, 262140, 262140, 131064, 65520, 65520, 65520, 131064, 131064, 65520}, // wQ
            {17920, 61296, 321138, 943735, 943655, 419430, 157284, 227052, 229356, 262140, 262140, 262140, 262140, 131064, 65520, 65520, 65520, 131064, 131064, 65520}, // wQ-mirror
            {17952, 61296, 845427, 943719, 943719, 419430, 423654, 229356, 262140, 262140, 262140, 262140, 131064, 131064, 65520, 65520, 131064, 131064, 131064, 32736}, // bQ
            {17952, 61296, 845427, 943719, 943719, 419430, 423654, 229356, 262140, 262140, 262140, 262140, 131064, 131064, 65520, 65520, 131064, 131064, 131064, 32736}, // bQ-mirror
            {0, 3840, 1536, 1536, 3840, 3840, 262142, 524287, 1048575, 1048575, 1048575, 1048575, 524286, 262140, 131064, 65528, 65528, 65528, 65528, 16352}, // wK
            {0, 3840, 1536, 1536, 3840, 3840, 524284, 1048574, 1048575, 1048575, 1048575, 1048575, 524286, 262140, 131064, 131056, 131056, 131056, 131056, 32704}, // wK-mirror
            {0, 3840, 1536, 1536, 3840, 3840, 262142, 524287, 1048575, 1048575, 1048575, 1048575, 524286, 262140, 131064, 65528, 65528, 65528, 65528, 16352}, // bK
            {0, 3840, 1536, 1536, 3840, 3840, 524284, 1048574, 1048575, 1048575, 1048575, 1048575, 524286, 262140, 131064, 131056, 131056, 131056, 131056, 32704}, // bK-mirror
    };

    private static final int[] UNI_TYPE = {1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 6, 6, 6, 6};
    private static final float[] UNI_ASPECT = {1.2111f, 1.2111f, 1.2111f, 1.2111f, 1.2674f, 1.2674f, 1.2824f, 1.2824f, 1.5714f, 1.5714f, 1.5714f, 1.5714f, 1.2976f, 1.2976f, 1.2976f, 1.2976f, 1.0891f, 1.0891f, 1.0891f, 1.0891f, 1.0476f, 1.0476f, 1.0476f, 1.0476f};
    private static final int[][] UNI_ROWS = {
            {3840, 8064, 8064, 3840, 16256, 16320, 32736, 32736, 32736, 32736, 16320, 65520, 131064, 262140, 524286, 1048574, 1048575, 1048575, 1048575, 1048575}, // uP
            {3840, 8064, 8064, 3840, 8128, 16320, 32736, 32736, 32736, 32736, 16320, 65520, 131064, 262140, 524286, 524287, 1048575, 1048575, 1048575, 1048575}, // uP-m
            {3840, 8064, 8064, 3840, 16256, 12480, 24672, 24672, 24672, 24800, 14784, 65520, 114744, 196636, 393230, 917510, 786435, 786435, 1048575, 1048575}, // uoP
            {3840, 8064, 8064, 3840, 8128, 12480, 24672, 24672, 24672, 28768, 14784, 65520, 114744, 229388, 458758, 393223, 786435, 786435, 1048575, 1048575}, // uoP-m
            {768, 1816, 1848, 2032, 8184, 16380, 32748, 65534, 131070, 131070, 262142, 196606, 524283, 393087, 393214, 917472, 917488, 1048568, 786424, 1048568}, // uN
            {3072, 101888, 118272, 65024, 130944, 262080, 229344, 524272, 524280, 524280, 524284, 524276, 917502, 1044474, 524282, 32763, 65531, 131071, 131069, 131071}, // uN-m
            {768, 1032, 1064, 1032, 6152, 12292, 16402, 49178, 98306, 65538, 196610, 131587, 393989, 262599, 262398, 786480, 786432, 524296, 524296, 786440}, // uoN
            {3072, 66048, 82432, 66048, 65920, 131264, 294944, 360496, 262168, 262152, 262156, 787460, 658438, 931842, 520194, 49155, 3, 65537, 65537, 65539}, // uoN-m
            {3840, 8064, 16320, 8064, 16320, 65520, 129520, 114744, 127480, 63984, 32736, 16320, 32736, 32736, 32736, 32736, 65520, 262140, 524286, 1048575}, // uB
            {3840, 8064, 16320, 8064, 16320, 65520, 63992, 114744, 129272, 63984, 32736, 16320, 32736, 32736, 32736, 32736, 65520, 262140, 524286, 1048575}, // uB-m
            {3840, 4224, 12480, 8064, 16320, 65520, 129520, 114744, 127480, 63984, 32736, 12480, 24672, 24672, 28896, 24672, 49200, 98332, 458766, 1048575}, // uoB
            {3840, 4224, 12480, 8064, 16320, 65520, 63992, 114744, 129272, 63984, 32736, 12480, 24672, 24672, 28896, 24672, 49200, 229400, 458766, 1048575}, // uoB-m
            {1023903, 1023903, 262140, 229404, 262140, 131064, 131064, 131064, 131064, 131064, 131064, 131064, 131064, 131064, 131064, 262140, 131076, 524286, 1048575, 1048575}, // uR
            {1023903, 1023903, 262140, 229404, 262140, 131064, 131064, 131064, 131064, 131064, 131064, 131064, 131064, 131064, 131064, 262140, 131076, 524286, 1048575, 1048575}, // uR-m
            {1023903, 1023903, 262140, 131076, 196620, 65560, 131064, 98328, 98328, 98328, 98328, 98328, 98328, 98328, 131064, 196620, 131076, 458766, 1048575, 1048575}, // uoR
            {1023903, 1023903, 262140, 131076, 196620, 98312, 131064, 98328, 98328, 98328, 98328, 98328, 98328, 98328, 131064, 196620, 131076, 458766, 1048575, 1048575}, // uoR-m
            {1536, 53040, 124536, 58928, 943655, 943719, 419430, 157284, 227052, 79596, 112376, 131064, 65528, 65528, 32792, 65528, 65528, 65528, 32792, 65528}, // uQ
            {1536, 53040, 124536, 50800, 935527, 943719, 419430, 157284, 227052, 227016, 128728, 131064, 131056, 131056, 98320, 131056, 131056, 131056, 98320, 131056}, // uQ-m
            {1024, 51504, 75336, 50736, 680997, 681573, 419426, 157284, 87204, 70316, 46744, 19896, 59704, 65528, 32792, 32792, 65528, 32792, 32792, 65528}, // uoQ
            {512, 51504, 75336, 50736, 672357, 681573, 288358, 157284, 152232, 218248, 104144, 121632, 117104, 131056, 98320, 98320, 131056, 98320, 98320, 131056}, // uoQ-m
            {1536, 3840, 1536, 3840, 63992, 260604, 454518, 915195, 1046271, 1046271, 1046271, 915195, 456438, 524286, 262140, 32784, 65520, 65520, 32784, 65520}, // uK
            {1536, 3840, 1536, 3840, 129520, 260604, 454518, 915195, 1046271, 1046271, 1046271, 915195, 456438, 524286, 262140, 32784, 65520, 65520, 32784, 65520}, // uK-m
            {1536, 3840, 1536, 3840, 63992, 260604, 397062, 787971, 787971, 787971, 787971, 787971, 394758, 524286, 262140, 32784, 32784, 32784, 32784, 65520}, // uoK
            {1536, 3840, 1536, 3840, 129520, 260604, 397062, 787971, 787971, 787971, 787971, 787971, 394758, 524286, 262140, 32784, 32784, 32784, 32784, 65520}, // uoK-m
    };

    // ---------------- Готовая CNN-модель (OpenCV-Chess-Bot) ----------------

    /** Интерфейс инференса CNN; на устройстве — OnnxCnnRunner, в тестах — фейк. */
    public interface CnnRunner {
        /** inputNchw: float[64*3*48*48] (NCHW). Возврат: logits[64][13]. */
        float[][] predict(float[] inputNchw) throws Exception;
    }

    /** Классы модели по индексам выхода: 0=empty, 1..6 = wP wN wB wR wQ wK, 7..12 = bP bN bB bR bQ bK. */
    public static final int[] CNN_CLASS_PIECE = {
            Board.EMPTY,
            Board.W_PAWN, Board.W_KNIGHT, Board.W_BISHOP, Board.W_ROOK, Board.W_QUEEN, Board.W_KING,
            Board.B_PAWN, Board.B_KNIGHT, Board.B_BISHOP, Board.B_ROOK, Board.B_QUEEN, Board.B_KING
    };

    private static final int CNN_SIZE = 48;

    /**
     * Готовит тензор для CNN: каждая клетка ресайзится в 48×48 area-усреднением
     * (аналог cv2.INTER_AREA), каналы — BGR (как в оригинальном проекте на OpenCV),
     * значения делятся на 255. Возвращает float[64*3*48*48] в порядке NCHW.
     */
    public static float[] buildCnnInput(int[] pixels, int imgW, int imgH) {
        float[] out = new float[64 * 3 * CNN_SIZE * CNN_SIZE];
        for (int row = 0; row < 8; row++) {
            for (int col = 0; col < 8; col++) {
                // Границы клеток — int(i*size/8) с усечением, как split_board в оригинале.
                int x0 = col * imgW / 8;
                int y0 = row * imgH / 8;
                int x1 = Math.max(x0 + 1, (col + 1) * imgW / 8);
                int y1 = Math.max(y0 + 1, (row + 1) * imgH / 8);
                int cell = row * 8 + col;
                // AREA-ресайз: выходная пиксельная ячейка усредняется по своей области.
                for (int oy = 0; oy < CNN_SIZE; oy++) {
                    int sy0 = y0 + oy * (y1 - y0) / CNN_SIZE;
                    int sy1 = Math.max(sy0 + 1, y0 + (oy + 1) * (y1 - y0) / CNN_SIZE);
                    for (int ox = 0; ox < CNN_SIZE; ox++) {
                        int sx0 = x0 + ox * (x1 - x0) / CNN_SIZE;
                        int sx1 = Math.max(sx0 + 1, x0 + (ox + 1) * (x1 - x0) / CNN_SIZE);
                        int sb = 0, sg = 0, sr = 0, n = 0;
                        for (int y = sy0; y < sy1; y++) {
                            int base = y * imgW;
                            for (int x = sx0; x < sx1; x++) {
                                int px = pixels[base + x];
                                sb += px & 0xff;
                                sg += (px >> 8) & 0xff;
                                sr += (px >> 16) & 0xff;
                                n++;
                            }
                        }
                        int idx = (cell * 3) * CNN_SIZE * CNN_SIZE + oy * CNN_SIZE + ox;
                        out[idx] = (sb / (float) n) / 255f;                       // B
                        out[idx + CNN_SIZE * CNN_SIZE] = (sg / (float) n) / 255f; // G
                        out[idx + 2 * CNN_SIZE * CNN_SIZE] = (sr / (float) n) / 255f; // R
                    }
                }
            }
        }
        return out;
    }

    /**
     * Классификация всех 64 клеток готовый CNN-моделью. pixels — ARGB, crop строго доски,
     * [0] — верхняя строка экрана. Confidence — softmax-вероятность победившего класса.
     */
    public static Reading[][] classifyCnn(int[] pixels, int imgW, int imgH, CnnRunner runner) throws Exception {
        float[] input = buildCnnInput(pixels, imgW, imgH);
        float[][] logits = runner.predict(input);
        Reading[][] out = new Reading[8][8];
        for (int cell = 0; cell < 64; cell++) {
            float[] row = logits[cell];
            int best = 0;
            float max = row[0];
            for (int k = 1; k < row.length; k++) {
                if (row[k] > max) {
                    max = row[k];
                    best = k;
                }
            }
            double sum = 0;
            for (float v : row) {
                sum += Math.exp(v - max);
            }
            double confidence = 1.0 / sum;
            Reading reading = new Reading();
            reading.piece = CNN_CLASS_PIECE[best];
            reading.confidence = confidence;
            reading.coverage = best == 0 ? 0.0 : 1.0;
            out[cell / 8][cell % 8] = reading;
        }
        return out;
    }

    /** Классифицирует все 64 клетки изображения доски (crop строго доски). [rowFromTop][col]. */
    public static Reading[][] classifyGrid(Bitmap boardCrop, int style) {
        int w = boardCrop.getWidth();
        int h = boardCrop.getHeight();
        int[] pixels = new int[w * h];
        boardCrop.getPixels(pixels, 0, w, 0, 0, w, h);
        return classifyGridPixels(pixels, w, h, style);
    }

    public static Reading[][] classifyGridPixels(int[] pixels, int imgW, int imgH, int style) {
        Reading[][] out = new Reading[8][8];
        double cw = imgW / 8.0;
        double ch = imgH / 8.0;
        for (int row = 0; row < 8; row++) {
            for (int col = 0; col < 8; col++) {
                int x0 = (int) Math.round(col * cw);
                int y0 = (int) Math.round(row * ch);
                int x1 = (int) Math.round((col + 1) * cw);
                int y1 = (int) Math.round((row + 1) * ch);
                out[row][col] = classifyCell(pixels, imgW, imgH, x0, y0, x1, y1, style);
            }
        }
        return out;
    }

    private static Reading classifyCell(int[] pixels, int imgW, int imgH,
                                        int cx0, int cy0, int cx1, int cy1, int style) {
        Reading reading = new Reading();
        int cellW = cx1 - cx0;
        int cellH = cy1 - cy0;
        if (cellW < 8 || cellH < 8) {
            reading.confidence = 0.1;
            return reading;
        }

        // --- Фон клетки по рамке (медиана по каналам) ---
        int border = Math.max(1, cellW / 10);
        int[] rs = new int[cellW * cellH];
        int[] gs = new int[cellW * cellH];
        int[] bs = new int[cellW * cellH];
        int ring = 0;
        for (int y = cy0; y < cy1; y++) {
            for (int x = cx0; x < cx1; x++) {
                boolean onBorder = x - cx0 < border || x - cx0 >= cellW - border
                        || y - cy0 < border || y - cy0 >= cellH - border;
                if (!onBorder) continue;
                int px = pixels[y * imgW + x];
                rs[ring] = (px >> 16) & 0xff;
                gs[ring] = (px >> 8) & 0xff;
                bs[ring] = px & 0xff;
                ring++;
            }
        }
        double bgR = median(rs, ring);
        double bgG = median(gs, ring);
        double bgB = median(bs, ring);

        // --- Внутренняя область 8..92% и маска фигуры ---
        int inX0 = cx0 + (int) (cellW * 0.08);
        int inX1 = cx0 + (int) (cellW * 0.92);
        int inY0 = cy0 + (int) (cellH * 0.08);
        int inY1 = cy0 + (int) (cellH * 0.92);
        int inW = Math.max(1, inX1 - inX0);
        int inH = Math.max(1, inY1 - inY0);
        byte[] mask = new byte[inW * inH];
        int piecePixels = 0;
        int innerPixels = 0;
        double lumSum = 0;
        int minX = inW, maxX = -1, minY = inH, maxY = -1;
        for (int y = inY0; y < inY1; y++) {
            int my = y - inY0;
            for (int x = inX0; x < inX1; x++) {
                int mx = x - inX0;
                int px = pixels[y * imgW + x];
                int pr = (px >> 16) & 0xff;
                int pg = (px >> 8) & 0xff;
                int pb = px & 0xff;
                double dr = pr - bgR;
                double dg = pg - bgG;
                double db = pb - bgB;
                double dist = Math.sqrt(dr * dr + dg * dg + db * db);
                innerPixels++;
                if (dist > DIST_THRESHOLD) {
                    mask[my * inW + mx] = 1;
                    piecePixels++;
                    lumSum += 0.299 * pr + 0.587 * pg + 0.114 * pb;
                    if (mx < minX) minX = mx;
                    if (mx > maxX) maxX = mx;
                    if (my < minY) minY = my;
                    if (my > maxY) maxY = my;
                }
            }
        }
        double coverage = innerPixels == 0 ? 0 : (double) piecePixels / innerPixels;
        reading.coverage = coverage;

        if (coverage < 0.035 || piecePixels < 12 || maxX < minX) {
            reading.piece = Board.EMPTY;
            reading.confidence = coverage < 0.01 ? 0.97 : 0.85;
            return reading;
        }
        double meanLum = lumSum / Math.max(1, piecePixels);

        // --- Интерьер маски (эрозия): светлые/тёмные доли внутри фигуры, без обводки ---
        int radius = Math.max(1, Math.min(cellW, cellH) / 45);
        int intBright = 0;
        int intDark = 0;
        int intCnt = 0;
        for (int y = minY; y <= maxY; y++) {
            for (int x = minX; x <= maxX; x++) {
                if (mask[y * inW + x] == 0) continue;
                if (x - radius < 0 || x + radius >= inW || y - radius < 0 || y + radius >= inH) continue;
                if (mask[y * inW + (x - radius)] == 0 || mask[y * inW + (x + radius)] == 0
                        || mask[(y - radius) * inW + x] == 0 || mask[(y + radius) * inW + x] == 0) {
                    continue;
                }
                int px = pixels[(inY0 + y) * imgW + (inX0 + x)];
                double lum = 0.299 * ((px >> 16) & 0xff) + 0.587 * ((px >> 8) & 0xff) + 0.114 * (px & 0xff);
                intCnt++;
                if (lum > 175) intBright++;
                else if (lum < 95) intDark++;
            }
        }
        double intBrightFrac = intCnt == 0 ? 0 : (double) intBright / intCnt;
        double intDarkFrac = intCnt == 0 ? 0 : (double) intDark / intCnt;

        // --- Нормализация маски по bbox к 20×20 ---
        int bboxW = maxX - minX + 1;
        int bboxH = maxY - minY + 1;
        double aspect = (double) bboxH / Math.max(1, bboxW);
        int[] norm = new int[NORM];
        for (int oy = 0; oy < NORM; oy++) {
            double sy0 = minY + oy * bboxH / (double) NORM;
            double sy1 = minY + (oy + 1) * bboxH / (double) NORM;
            int fromY = Math.max(minY, (int) Math.floor(sy0));
            int toY = Math.min(maxY, (int) Math.ceil(sy1) - 1);
            int bits = 0;
            for (int ox = 0; ox < NORM; ox++) {
                double sx0 = minX + ox * bboxW / (double) NORM;
                double sx1 = minX + (ox + 1) * bboxW / (double) NORM;
                int fromX = Math.max(minX, (int) Math.floor(sx0));
                int toX = Math.min(maxX, (int) Math.ceil(sx1) - 1);
                int cnt = 0;
                int tot = 0;
                for (int y = fromY; y <= toY; y++) {
                    for (int x = fromX; x <= toX; x++) {
                        tot++;
                        if (mask[y * inW + x] != 0) cnt++;
                    }
                }
                if (tot > 0 && (double) cnt / tot > 0.35) {
                    bits |= (1 << ox);
                }
            }
            norm[oy] = bits;
        }

        // --- Сравнение с шаблонами ---
        double bestDist = Double.MAX_VALUE;
        double secondDist = Double.MAX_VALUE;
        int bestType = Board.PAWN;
        boolean useStd = style == STYLE_AUTO || style == STYLE_STANDARD;
        boolean useUni = style == STYLE_AUTO || style == STYLE_UNICODE;
        if (useStd) {
            double[] r = matchSet(norm, aspect, STD_ROWS, STD_TYPE, STD_ASPECT, bestDist, secondDist, bestType);
            bestDist = r[0]; secondDist = r[1]; bestType = (int) r[2];
        }
        if (useUni) {
            double[] r = matchSet(norm, aspect, UNI_ROWS, UNI_TYPE, UNI_ASPECT, bestDist, secondDist, bestType);
            bestDist = r[0]; secondDist = r[1]; bestType = (int) r[2];
        }

        // --- Цвет фигуры по типу ---
        double thr;
        switch (bestType) {
            case Board.PAWN: thr = 92; break;
            case Board.KNIGHT: thr = 105; break;
            case Board.BISHOP: thr = 80; break;
            case Board.ROOK: thr = 90; break;
            case Board.QUEEN: thr = 80; break;
            case Board.KING: thr = 111; break;
            default: thr = 95; break;
        }
        int colorSign;
        double colorCertainty;
        if (Math.abs(meanLum - thr) < 20) {
            colorSign = intBrightFrac >= intDarkFrac ? Board.WHITE : Board.BLACK;
            colorCertainty = 0.55;
        } else {
            colorSign = meanLum >= thr ? Board.WHITE : Board.BLACK;
            colorCertainty = Math.min(1.0, Math.abs(meanLum - thr) / 60.0 + 0.45);
        }

        double margin = secondDist == Double.MAX_VALUE ? 0.3 : (secondDist - bestDist);
        double confidence = clamp01(1.02 - bestDist * 1.25 + Math.min(0.25, margin * 0.6));
        if (bestDist > 0.7) confidence = Math.min(confidence, 0.45);
        confidence = clamp01(confidence * (0.8 + 0.2 * colorCertainty));

        reading.piece = colorSign * bestType;
        reading.confidence = confidence;
        return reading;
    }

    /** @return {bestDist, secondDist, bestType} после матчинга одного набора шаблонов. */
    private static double[] matchSet(int[] norm, double aspect, int[][] rowsArr, int[] types,
                                     float[] aspects, double bestDist, double secondDist, int bestType) {
        for (int i = 0; i < types.length; i++) {
            int[] t = rowsArr[i];
            int inter = 0;
            int union = 0;
            for (int y = 0; y < NORM; y++) {
                inter += Integer.bitCount(norm[y] & t[y]);
                union += Integer.bitCount(norm[y] | t[y]);
            }
            double dist = (union == 0 ? 1.0 : 1.0 - (double) inter / union);
            dist += 0.35 * Math.abs(Math.log(aspect / aspects[i]));
            if (dist < bestDist) {
                secondDist = bestDist;
                bestDist = dist;
                bestType = types[i];
            } else if (dist < secondDist) {
                secondDist = dist;
            }
        }
        return new double[]{bestDist, secondDist, bestType};
    }

    private static double median(int[] values, int count) {
        if (count == 0) return 0;
        int[] copy = Arrays.copyOf(values, count);
        Arrays.sort(copy);
        return copy[count / 2];
    }

    private static double clamp01(double v) {
        return v < 0.05 ? 0.05 : (v > 1 ? 1 : v);
    }

    private PieceClassifier() {
    }
}
