package ru.maiaoverlay.chess.vision;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Порт готового детектора экранной доски из проекта OpenCV-Chess-Bot
 * (chessbot/vision/board_detect.py, алгоритм locate_board / detect_chessboard_corners):
 *
 * 1) Порог яркости 169 по каналам → серое изображение со ступенями.
 * 2) Градиенты по строкам/столбцам; Hough-аккумуляторы
 *    pos.sum*neg.sum для каждой строки и столбца.
 * 3) Non-max suppression (окно 5), нормализация, порог 0.2 от максимума → линии-кандидаты.
 * 4) Последовательности линий с равномерным шагом (±5 px), длина ≥ 7, обрезка до 7–9;
 *    лучшая последовательность — по среднему значению Hough.
 * 5) Перебор окон из 7 линий × 7 линий: кандидат-resize в 64×64 (NEAREST) и скор
 *    по шахматному ядру 64×64; лучший скор — итог. Финальная проверка: ширина≈высота (±5%).
 *
 * Работает по int[] ARGB; если картинка большая — внутри берётся шаг для серой копии,
 * прямоугольник пересчитывается в исходные координаты.
 */
public final class BotBoardDetector {

    /** Результат: прямоугольник доски [x0, y0, x1, y1] в пикселях исходной картинки. */
    public static class Rect {
        public int x0, y0, x1, y1;
        public Rect(int x0, int y0, int x1, int y1) {
            this.x0 = x0; this.y0 = y0; this.x1 = x1; this.y1 = y1;
        }
    }

    private static final int ERR_PX = 5;
    private static final int WINSIZE = 5;
    private static final double NOISE_THRESHOLD = 8000.0;
    private static final int MAX_DIM = 900;

    /**
     * Ищет доску на всём изображении. pixels — ARGB (0xAARRGGBB), imgW×imgH.
     * Возвращает Rect или null, если доска не найдена / не прошла проверки.
     */
    public static Rect locateBoard(int[] pixels, int imgW, int imgH) {
        if (pixels == null || imgW < 80 || imgH < 80) return null;
        int step = 1;
        int maxDim = Math.max(imgW, imgH);
        while (maxDim / step > MAX_DIM) step++;
        int sw = (imgW + step - 1) / step;
        int sh = (imgH + step - 1) / step;
        double[][] gray = new double[sh][sw];
        for (int y = 0; y < sh; y++) {
            int sy = y * step;
            for (int x = 0; x < sw; x++) {
                int px = pixels[sy * imgW + Math.min(imgW - 1, x * step)];
                int r = (px >> 16) & 0xff;
                int g = (px >> 8) & 0xff;
                int b = px & 0xff;
                // cv2.threshold(img,169,255,BINARY) по каналам, затем BGR2GRAY.
                int tr = r > 169 ? 255 : 0;
                int tg = g > 169 ? 255 : 0;
                int tb = b > 169 ? 255 : 0;
                gray[y][x] = 0.114 * tb + 0.587 * tg + 0.299 * tr;
            }
        }
        Rect r = detectCorners(gray);
        if (r == null) return null;
        // Проверка квадратности — на уменьшенной копии (как в locate_board).
        int w = r.x1 - r.x0;
        int h = r.y1 - r.y0;
        if (h <= 0 || w <= 0 || Math.abs(1.0 - (double) w / (double) h) > 0.05) return null;
        if (step == 1) return r;
        return new Rect(
                clamp(r.x0 * step, 0, imgW),
                clamp(r.y0 * step, 0, imgH),
                clamp(Math.min(imgW, r.x1 * step + step - 1), 0, imgW),
                clamp(Math.min(imgH, r.y1 * step + step - 1), 0, imgH));
    }

    // ------------------------------------------------------------------ ядро

    private static Rect detectCorners(double[][] gray) {
        int bh = gray.length;
        int bw = gray[0].length;

        // Градиенты (np.gradient): центральные разности внутри, первые по краям.
        double[] houghRows = new double[bh];
        double[] houghCols = new double[bw];
        // Как в оригинале: grad_rows — производная по y (axis=0), суммы по строке дают
        // отклик на ГОРИЗОНТАЛЬНЫЕ линии сетки; grad_cols — по x, суммы по столбцу — на вертикальные.
        for (int y = 0; y < bh; y++) {
            double pos = 0, neg = 0;
            for (int x = 0; x < bw; x++) {
                double g;
                if (bh == 1) g = 0;
                else if (y == 0) g = gray[1][x] - gray[0][x];
                else if (y == bh - 1) g = gray[bh - 1][x] - gray[bh - 2][x];
                else g = (gray[y + 1][x] - gray[y - 1][x]) / 2.0;
                if (g > 0) pos += g; else neg += -g;
            }
            houghRows[y] = pos * neg;
        }
        for (int x = 0; x < bw; x++) {
            double pos = 0, neg = 0;
            for (int y = 0; y < bh; y++) {
                double g;
                if (bw == 1) g = 0;
                else if (x == 0) g = gray[y][1] - gray[y][0];
                else if (x == bw - 1) g = gray[y][bw - 1] - gray[y][bw - 2];
                else g = (gray[y][x + 1] - gray[y][x - 1]) / 2.0;
                if (g > 0) pos += g; else neg += -g;
            }
            houghCols[x] = pos * neg;
        }

        if (Math.min(std(houghRows) / houghRows.length, std(houghCols) / houghCols.length) < NOISE_THRESHOLD) {
            return null;
        }

        double[] rowsN = normalize(nonMaxSuppress(houghRows));
        double[] colsN = normalize(nonMaxSuppress(houghCols));
        for (int i = 0; i < rowsN.length; i++) if (rowsN[i] < 0.2) rowsN[i] = 0;
        for (int i = 0; i < colsN.length; i++) if (colsN[i] < 0.2) colsN[i] = 0;

        int[] linesY = indicesOfNonZero(rowsN);
        int[] linesX = indicesOfNonZero(colsN);
        double[] valsY = valuesAt(rowsN, linesY);
        double[] valsX = valuesAt(colsN, linesX);

        List<int[]> seqsY = allSequences(linesY);
        List<int[]> seqsX = allSequences(linesX);
        if (seqsY.isEmpty() || seqsX.isEmpty()) return null;

        List<int[]> trimmedY = new ArrayList<>();
        List<double[]> trimmedYVals = new ArrayList<>();
        for (int[] s : seqsY) {
            double[] v = valuesOfSequence(valsY, linesY, s);
            int[] ts = trimSequence(s, v);
            trimmedY.add(ts);
            trimmedYVals.add(valuesOfSequence(valsY, linesY, ts));
        }
        List<int[]> trimmedX = new ArrayList<>();
        List<double[]> trimmedXVals = new ArrayList<>();
        for (int[] s : seqsX) {
            double[] v = valuesOfSequence(valsX, linesX, s);
            int[] ts = trimSequence(s, v);
            trimmedX.add(ts);
            trimmedXVals.add(valuesOfSequence(valsX, linesX, ts));
        }

        int[] bestY = trimmedY.get(argMaxMean(trimmedYVals));
        int[] bestX = trimmedX.get(argMaxMean(trimmedXVals));

        int dy = (int) medianDiffs(bestY);
        int dx = (int) medianDiffs(bestX);
        if (dx <= 0 || dy <= 0) return null;

        int x0 = bestX[0] - dx;
        int y0 = bestY[0] - dy;
        int x1 = bestX[bestX.length - 1] + dx;
        int y1 = bestY[bestY.length - 1] + dy;

        // Шахматное ядро 64×64: блоки 8×8, знак + если (blockRow+blockCol) чётна.
        // Нормировка на норму ядра постоянна и на argmax не влияет.

        double bestScore = -1;
        Rect best = null;
        for (int xi = 0; xi + 7 <= bestX.length; xi++) {
            for (int yi = 0; yi + 7 <= bestY.length; yi++) {
                int rx0 = bestX[xi] - dx;
                int ry0 = bestY[yi] - dy;
                int rx1 = bestX[xi + 6] + dx;
                int ry1 = bestY[yi + 6] + dy;
                int subW = rx1 - rx0;
                int subH = ry1 - ry0;
                if (subW <= 0 || subH <= 0) continue;
                double score = 0;
                for (int oy = 0; oy < 64; oy++) {
                    int sy = ry0 + oy * subH / 64; // NEAREST
                    int blockRow = (oy / 8) % 2;
                    for (int ox = 0; ox < 64; ox++) {
                        int sx = rx0 + ox * subW / 64;
                        double v = 0;
                        if (sx >= 0 && sx < bw && sy >= 0 && sy < bh) v = croppedValue(gray, sx, sy);
                        int blockCol = (ox / 8) % 2;
                        double sign = ((blockRow + blockCol) % 2 == 0) ? 1.0 : -1.0;
                        score += sign * v;
                    }
                }
                score = Math.abs(score);
                if (score > bestScore) {
                    bestScore = score;
                    best = new Rect(rx0, ry0, rx1, ry1);
                }
            }
        }
        if (best == null) return null;
        return new Rect(
                clamp(best.x0, 0, bw),
                clamp(best.y0, 0, bh),
                clamp(best.x1, 0, bw),
                clamp(best.y1, 0, bh));
    }

    /** Значение серой копии с паддингом нулями за пределами (как _crop_padded в оригинале). */
    private static double croppedValue(double[][] gray, int x, int y) {
        if (x < 0 || y < 0 || y >= gray.length || x >= gray[0].length) return 0;
        return gray[y][x];
    }

    // ------------------------------------------------------------------ помощники

    private static double std(double[] a) {
        double mean = 0;
        for (double v : a) mean += v;
        mean /= a.length;
        double var = 0;
        for (double v : a) var += (v - mean) * (v - mean);
        return Math.sqrt(var / a.length);
    }

    private static double[] nonMaxSuppress(double[] arr) {
        double[] out = arr.clone();
        int n = arr.length;
        for (int i = 0; i < n; i++) {
            boolean hasLeft = true;
            double leftMax = 0;
            if (i > 0) {
                int from = Math.max(0, i - WINSIZE);
                leftMax = arr[from];
                for (int k = from + 1; k < i; k++) leftMax = Math.max(leftMax, arr[k]);
            } else {
                leftMax = 0; // zeros(1)
            }
            boolean hasRight = true;
            double rightMax;
            if (i < n - 2) {
                int to = Math.min(n - 1, i + WINSIZE); // срез arr[i+1:min(size-1, i+winsize)]
                if (to > i + 1) {
                    rightMax = arr[i + 1];
                    for (int k = i + 2; k < to; k++) rightMax = Math.max(rightMax, arr[k]);
                } else {
                    rightMax = 0;
                    hasRight = false;
                }
            } else {
                rightMax = 0;
                hasRight = false;
            }
            if (hasLeft && arr[i] < leftMax) {
                out[i] = 0;
            } else if (hasRight && arr[i] <= rightMax) {
                out[i] = 0;
            }
        }
        return out;
    }

    private static double[] normalize(double[] a) {
        double max = 0;
        for (double v : a) max = Math.max(max, v);
        double[] out = new double[a.length];
        if (max <= 0) return out;
        for (int i = 0; i < a.length; i++) out[i] = a[i] / max;
        return out;
    }

    private static int[] indicesOfNonZero(double[] a) {
        int count = 0;
        for (double v : a) if (v != 0) count++;
        int[] out = new int[count];
        int k = 0;
        for (int i = 0; i < a.length; i++) if (a[i] != 0) out[k++] = i;
        return out;
    }

    private static double[] valuesAt(double[] a, int[] idx) {
        double[] out = new double[idx.length];
        for (int i = 0; i < idx.length; i++) out[i] = a[idx[i]];
        return out;
    }

    /** Все подпоследовательности с общим шагом (допуск ERR_PX), длина ≥ 7 — как _get_all_sequences. */
    private static List<int[]> allSequences(int[] seq) {
        List<int[]> seqs = new ArrayList<>();
        int n = seq.length;
        if (n < 7) return seqs;
        for (int i = 0; i < n - 1; i++) {
            for (int j = i + 1; j < n; j++) {
                boolean duplicate = false;
                outer:
                for (int[] prev : seqs) {
                    for (int k = 0; k < prev.length - 1; k++) {
                        if (seq[i] == prev[k] && seq[j] == prev[k + 1]) {
                            duplicate = true;
                            break outer;
                        }
                    }
                }
                if (duplicate) continue;
                int d = seq[j] - seq[i];
                if (d < ERR_PX) continue;
                List<Integer> s = new ArrayList<>();
                s.add(seq[i]);
                s.add(seq[j]);
                int target = s.get(s.size() - 1) + d;
                int guard = 0;
                while (guard++ < n + 2) {
                    int bestIdx = -1;
                    int bestDist = Integer.MAX_VALUE;
                    for (int q = 0; q < n; q++) {
                        int dist = Math.abs(seq[q] - target);
                        if (dist < bestDist) {
                            bestDist = dist;
                            bestIdx = q;
                        }
                    }
                    if (bestIdx < 0 || bestDist >= ERR_PX) break;
                    int nxt = seq[bestIdx];
                    s.add(nxt);
                    target = nxt + d;
                }
                if (s.size() >= 7) {
                    int[] arr = new int[s.size()];
                    for (int k = 0; k < arr.length; k++) arr[k] = s.get(k);
                    seqs.add(arr);
                }
            }
        }
        return seqs;
    }

    private static double[] valuesOfSequence(double[] vals, int[] lines, int[] seq) {
        double[] out = new double[seq.length];
        for (int i = 0; i < seq.length; i++) {
            out[i] = 0;
            for (int k = 0; k < lines.length; k++) {
                if (lines[k] == seq[i]) {
                    out[i] = vals[k];
                    break;
                }
            }
        }
        return out;
    }

    private static int[] trimSequence(int[] seq, double[] vals) {
        int[] s = seq.clone();
        double[] v = vals.clone();
        if (s.length > 9) {
            while (s.length > 7) {
                if (v[0] > v[v.length - 1]) {
                    s = Arrays.copyOf(s, s.length - 1);
                    v = Arrays.copyOf(v, v.length - 1);
                } else {
                    s = Arrays.copyOfRange(s, 1, s.length);
                    v = Arrays.copyOfRange(v, 1, v.length);
                }
            }
        }
        return s;
    }

    private static int argMaxMean(List<double[]> lists) {
        int best = 0;
        double bestMean = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < lists.size(); i++) {
            double[] v = lists.get(i);
            double mean = 0;
            for (double x : v) mean += x;
            mean /= Math.max(1, v.length);
            if (mean > bestMean) {
                bestMean = mean;
                best = i;
            }
        }
        return best;
    }

    private static double medianDiffs(int[] seq) {
        if (seq.length < 2) return 0;
        int[] diffs = new int[seq.length - 1];
        for (int i = 0; i < diffs.length; i++) diffs[i] = seq[i + 1] - seq[i];
        Arrays.sort(diffs);
        int m = diffs.length / 2;
        if (diffs.length % 2 == 1) return diffs[m];
        return (diffs[m - 1] + diffs[m]) / 2.0;
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private BotBoardDetector() {
    }
}
