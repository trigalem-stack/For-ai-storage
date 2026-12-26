package ru.maiaoverlay.chess.vision;

import android.graphics.Bitmap;
import android.graphics.Color;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import ru.maiaoverlay.chess.chess.Board;

/**
 * Классификация фигур по одной клетке доски — без нейросети и привязки к шрифту:
 *
 * 1) Фон клетки оцениваем по её рамке (углы/края), фигура — всё, что сильно отличается от фона.
 * 2) Цвет фигуры: доля очень светлых и очень тёмных «пикселей фигуры» (белые фигуры в
 *    стандартных наборах и в Unicode светлые с тёмной обводкой, чёрные залиты тёмным).
 * 3) Тип фигуры: силуэт маски сводим к признакам (покрытие, высота/ширина, профили ширины
 *    по вертикальным полосам, симметрия, сдвиг центра масс верха — голова коня) и сравниваем
 *    с прототипами двух наборов: стандартного (Chess.com/Lichess cburnett-подобного) и Unicode.
 *
 * Классификатор эвристический: у каждого чтения есть уверенность, а в приложении есть
 * редактор доски, чтобы поправить клетку одним касанием.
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

    private static final int GRID = 24;
    private static final double DIST_THRESHOLD = 34.0;

    // Прототипы признаков: [покрытие, высота, ширина, верх, верх-сер., середина, низ-сер., основание,
    // |сдвиг центра верха|, симметрия]; индекс — тип фигуры 1..6.
    private static final double[][] PROTO_STANDARD = {
            null,
            // Pawn
            {0.20, 0.58, 0.46, 0.50, 0.82, 0.88, 0.68, 0.95, 0.02, 0.93},
            // Knight
            {0.30, 0.74, 0.56, 0.55, 0.88, 0.78, 0.72, 0.98, 0.16, 0.45},
            // Bishop
            {0.27, 0.80, 0.52, 0.16, 0.48, 0.82, 0.58, 0.98, 0.02, 0.90},
            // Rook
            {0.32, 0.70, 0.56, 0.98, 0.90, 0.78, 0.82, 0.98, 0.02, 0.96},
            // Queen
            {0.40, 0.82, 0.66, 1.00, 0.72, 0.68, 0.78, 0.98, 0.02, 0.94},
            // King
            {0.36, 0.86, 0.58, 0.28, 0.58, 0.78, 0.72, 0.98, 0.02, 0.95},
    };

    private static final double[][] PROTO_UNICODE = {
            null,
            {0.34, 0.66, 0.52, 0.55, 0.82, 0.80, 0.70, 0.92, 0.02, 0.95},
            {0.36, 0.78, 0.58, 0.50, 0.90, 0.72, 0.70, 0.94, 0.18, 0.42},
            {0.32, 0.84, 0.54, 0.18, 0.50, 0.84, 0.60, 0.96, 0.02, 0.90},
            {0.40, 0.74, 0.58, 0.95, 0.88, 0.76, 0.80, 0.96, 0.02, 0.96},
            {0.44, 0.84, 0.66, 0.95, 0.70, 0.66, 0.76, 0.96, 0.02, 0.94},
            {0.40, 0.88, 0.58, 0.24, 0.52, 0.76, 0.70, 0.96, 0.02, 0.95},
    };

    private static final double[] WEIGHTS = {2.0, 1.3, 1.1, 1.7, 1.2, 1.2, 1.3, 0.9, 1.5, 1.3};

    /** Классифицирует все 64 клетки изображения доски (crop строго доски). [rowFromTop][col]. */
    public static Reading[][] classifyGrid(Bitmap boardCrop, int style) {
        Reading[][] out = new Reading[8][8];
        int w = boardCrop.getWidth();
        int h = boardCrop.getHeight();
        int[] pixels = new int[w * h];
        boardCrop.getPixels(pixels, 0, w, 0, 0, w, h);
        double cw = w / 8.0;
        double ch = h / 8.0;
        for (int row = 0; row < 8; row++) {
            for (int col = 0; col < 8; col++) {
                out[row][col] = classifyCell(pixels, w, h,
                        col * cw, row * ch, (col + 1) * cw, (row + 1) * ch, style);
            }
        }
        return out;
    }

    private static double median(int[] values) {
        if (values.length == 0) return 0;
        int[] copy = Arrays.copyOf(values, values.length);
        Arrays.sort(copy);
        return copy[copy.length / 2];
    }

    private static Reading classifyCell(int[] pixels, int imgW, int imgH,
                                        double x0, double y0, double x1, double y1, int style) {
        Reading reading = new Reading();
        int cellW = (int) Math.round(x1 - x0);
        int cellH = (int) Math.round(y1 - y0);
        if (cellW < 8 || cellH < 8) {
            reading.confidence = 0.1;
            return reading;
        }

        // --- Фон клетки по рамке (медиана по каналам) ---
        List<Integer> rs = new ArrayList<>();
        List<Integer> gs = new ArrayList<>();
        List<Integer> bs = new ArrayList<>();
        int border = Math.max(1, cellW / 10);
        int ix0 = (int) x0, iy0 = (int) y0;
        int ix1 = Math.min(imgW, (int) x1), iy1 = Math.min(imgH, (int) y1);
        for (int y = iy0; y < iy1; y++) {
            for (int x = ix0; x < ix1; x++) {
                boolean onBorder = x - ix0 < border || x - ix0 >= cellW - border
                        || y - iy0 < border || y - iy0 >= cellH - border;
                if (!onBorder) continue;
                int px = pixels[y * imgW + x];
                rs.add(Color.red(px));
                gs.add(Color.green(px));
                bs.add(Color.blue(px));
            }
        }
        int[] rArr = toIntArray(rs), gArr = toIntArray(gs), bArr = toIntArray(bs);
        double bgR = median(rArr), bgG = median(gArr), bgB = median(bArr);

        // --- Внутренняя область и маска фигуры (GRID×GRID) ---
        int inX0 = ix0 + (int) (cellW * 0.14);
        int inX1 = ix0 + (int) (cellW * 0.86);
        int inY0 = iy0 + (int) (cellH * 0.14);
        int inY1 = iy0 + (int) (cellH * 0.86);
        int inW = Math.max(1, inX1 - inX0);
        int inH = Math.max(1, inY1 - inY0);

        boolean[][] mask = new boolean[GRID][GRID];
        int piecePixels = 0;
        int innerPixels = 0;
        int bright = 0;
        int dark = 0;
        double lumSum = 0;
        // подсчёт по субблокам сетки
        int[][] subPiece = new int[GRID][GRID];
        int[][] subTotal = new int[GRID][GRID];
        for (int y = inY0; y < inY1; y++) {
            int gy = (y - inY0) * GRID / inH;
            for (int x = inX0; x < inX1; x++) {
                int gx = (x - inX0) * GRID / inW;
                int px = pixels[y * imgW + x];
                int pr = Color.red(px), pg = Color.green(px), pb = Color.blue(px);
                double dr = pr - bgR, dg = pg - bgG, db = pb - bgB;
                double dist = Math.sqrt(dr * dr + dg * dg + db * db);
                innerPixels++;
                subTotal[gy][gx]++;
                if (dist > DIST_THRESHOLD) {
                    piecePixels++;
                    subPiece[gy][gx]++;
                    double lum = 0.299 * pr + 0.587 * pg + 0.114 * pb;
                    lumSum += lum;
                    if (lum > 175) bright++;
                    else if (lum < 95) dark++;
                }
            }
        }
        double coverage = innerPixels == 0 ? 0 : (double) piecePixels / innerPixels;
        reading.coverage = coverage;

        if (coverage < 0.035 || piecePixels < 12) {
            reading.piece = Board.EMPTY;
            reading.confidence = coverage < 0.01 ? 0.97 : 0.85;
            return reading;
        }

        for (int gy = 0; gy < GRID; gy++) {
            for (int gx = 0; gx < GRID; gx++) {
                mask[gy][gx] = subTotal[gy][gx] > 0
                        && (double) subPiece[gy][gx] / subTotal[gy][gx] > 0.30;
            }
        }

        // --- Bounding box маски ---
        int minGX = GRID, maxGX = -1, minGY = GRID, maxGY = -1;
        for (int gy = 0; gy < GRID; gy++) {
            for (int gx = 0; gx < GRID; gx++) {
                if (mask[gy][gx]) {
                    if (gx < minGX) minGX = gx;
                    if (gx > maxGX) maxGX = gx;
                    if (gy < minGY) minGY = gy;
                    if (gy > maxGY) maxGY = gy;
                }
            }
        }
        if (maxGX < minGX || maxGY < minGY) {
            reading.piece = Board.EMPTY;
            reading.confidence = 0.8;
            return reading;
        }
        int bboxW = maxGX - minGX + 1;
        int bboxH = maxGY - minGY + 1;

        // --- Профили ширины по 8 полосам bbox ---
        double[] profile = new double[8];
        for (int band = 0; band < 8; band++) {
            int fromRow = minGY + band * bboxH / 8;
            int toRow = minGY + Math.max(fromRow + 1 - minGY, (band + 1) * bboxH / 8);
            if (toRow > maxGY + 1) toRow = maxGY + 1;
            int rows = Math.max(1, toRow - fromRow);
            int ones = 0;
            for (int gy = fromRow; gy < toRow; gy++) {
                for (int gx = minGX; gx <= maxGX; gx++) {
                    if (mask[gy][gx]) ones++;
                }
            }
            profile[band] = (double) ones / (rows * bboxW);
        }

        // --- Сдвиг центра масс верхней четверти (признак коня, инвариантно к зеркалу) ---
        int topEnd = minGY + Math.max(1, bboxH / 4);
        double sumX = 0;
        int cnt = 0;
        for (int gy = minGY; gy < topEnd; gy++) {
            for (int gx = minGX; gx <= maxGX; gx++) {
                if (mask[gy][gx]) {
                    sumX += gx;
                    cnt++;
                }
            }
        }
        double topCentroidShift = 0;
        if (cnt > 0) {
            double center = (minGX + maxGX) / 2.0;
            topCentroidShift = Math.abs(sumX / cnt - center) / GRID;
        }

        // --- Симметрия относительно вертикальной оси bbox ---
        int symHits = 0;
        int symTotal = 0;
        for (int gy = minGY; gy <= maxGY; gy++) {
            for (int gx = minGX; gx <= maxGX; gx++) {
                int mirror = minGX + maxGX - gx;
                symTotal++;
                if (mask[gy][gx] == mask[gy][mirror]) symHits++;
            }
        }
        double symmetry = symTotal == 0 ? 1 : (double) symHits / symTotal;

        double[] features = new double[]{
                coverage,
                bboxH / (double) GRID,
                bboxW / (double) GRID,
                profile[0], profile[1], profile[3], profile[5], profile[7],
                topCentroidShift * 2.0,
                symmetry
        };

        // --- Сравнение с прототипами ---
        double bestDist = Double.MAX_VALUE;
        double secondDist = Double.MAX_VALUE;
        int bestType = Board.PAWN;
        double[][][] sets = style == STYLE_STANDARD
                ? new double[][][]{PROTO_STANDARD}
                : style == STYLE_UNICODE
                        ? new double[][][]{PROTO_UNICODE}
                        : new double[][][]{PROTO_STANDARD, PROTO_UNICODE};
        for (double[][] set : sets) {
            for (int type = Board.PAWN; type <= Board.KING; type++) {
                double[] proto = set[type];
                double dist2 = 0;
                for (int i = 0; i < features.length; i++) {
                    double d = (features[i] - proto[i]) * WEIGHTS[i];
                    dist2 += d * d;
                }
                double dist = Math.sqrt(dist2);
                if (dist < bestDist) {
                    secondDist = bestDist;
                    bestDist = dist;
                    bestType = type;
                } else if (dist < secondDist) {
                    secondDist = dist;
                }
            }
        }

        // --- Цвет фигуры ---
        double brightFrac = piecePixels == 0 ? 0 : (double) bright / piecePixels;
        double darkFrac = piecePixels == 0 ? 0 : (double) dark / piecePixels;
        double meanLum = piecePixels == 0 ? 0 : lumSum / piecePixels;
        int colorSign;
        double colorCertainty;
        if (brightFrac > darkFrac + 0.03) {
            colorSign = Board.WHITE;
            colorCertainty = Math.min(1, (brightFrac - darkFrac) * 2.2 + 0.35);
        } else if (darkFrac > brightFrac + 0.03) {
            colorSign = Board.BLACK;
            colorCertainty = Math.min(1, (darkFrac - brightFrac) * 2.2 + 0.35);
        } else {
            colorSign = meanLum >= 128 ? Board.WHITE : Board.BLACK;
            colorCertainty = 0.45;
        }

        double margin = secondDist == Double.MAX_VALUE ? 0.4 : (secondDist - bestDist);
        double typeConfidence = clamp01(0.92 - bestDist * 1.15 + margin * 0.5);
        reading.piece = colorSign * bestType;
        reading.confidence = clamp01(typeConfidence * (0.72 + 0.28 * colorCertainty));
        return reading;
    }

    private static int[] toIntArray(List<Integer> list) {
        int[] out = new int[list.size()];
        for (int i = 0; i < list.size(); i++) out[i] = list.get(i);
        return out;
    }

    private static double clamp01(double v) {
        return v < 0.05 ? 0.05 : (v > 1 ? 1 : v);
    }

    private PieceClassifier() {
    }
}
