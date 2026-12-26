package ru.maiaoverlay.chess.vision;

import android.graphics.Bitmap;
import android.graphics.Color;

/**
 * Автоматическое определение шахматной доски на скриншоте экрана.
 *
 * Идея: у доски 32 светлые и 32 тёмные клетки. Для кандидата-квадрата делим его на 8×8
 * и берём цвет каждой клетки по четырём угловым пробам (фигуры стоят в центре клетки
 * и почти не попадают в углы), поэтому оценка не зависит от расстановки. Хороший кандидат —
 * тот, где цвета чётно/нечётно чередуются двумя кластерами с маленьким разбросом внутри.
 * Поиск грубый по уменьшенной копии экрана (интегральные изображения по RGB), затем
 * локальное уточнение границ (hill climbing) с цветовой метрикой.
 */
public final class BoardDetector {

    public static class Result {
        /** Границы доски в координатах исходного Bitmap. */
        public float left;
        public float top;
        public float right;
        public float bottom;
        public double confidence;
        public int lightColor;
        public int darkColor;

        public float size() {
            return Math.min(right - left, bottom - top);
        }
    }

    private static final int TARGET_WIDTH = 256;

    /** Интегральные изображения каналов. */
    private static class Integrals {
        final int w;
        final int h;
        final int stride;
        final int[] r;
        final int[] g;
        final int[] b;

        Integrals(Bitmap bmp) {
            w = bmp.getWidth();
            h = bmp.getHeight();
            stride = w + 1;
            r = new int[stride * (h + 1)];
            g = new int[stride * (h + 1)];
            b = new int[stride * (h + 1)];
            int[] pixels = new int[w * h];
            bmp.getPixels(pixels, 0, w, 0, 0, w, h);
            for (int y = 0; y < h; y++) {
                long rowR = 0, rowG = 0, rowB = 0;
                int srcRow = y * w;
                int dstRow = (y + 1) * stride;
                int upRow = y * stride;
                for (int x = 0; x < w; x++) {
                    int px = pixels[srcRow + x];
                    rowR += Color.red(px);
                    rowG += Color.green(px);
                    rowB += Color.blue(px);
                    r[dstRow + x + 1] = r[upRow + x + 1] + (int) rowR;
                    g[dstRow + x + 1] = g[upRow + x + 1] + (int) rowG;
                    b[dstRow + x + 1] = b[upRow + x + 1] + (int) rowB;
                }
            }
        }

        double sum(int[] integral, int x0, int y0, int x1, int y1) {
            x0 = clamp(x0, 0, w);
            x1 = clamp(x1, 0, w);
            y0 = clamp(y0, 0, h);
            y1 = clamp(y1, 0, h);
            if (x1 <= x0 || y1 <= y0) return 0;
            return integral[y1 * stride + x1] - integral[y0 * stride + x1]
                    - integral[y1 * stride + x0] + integral[y0 * stride + x0];
        }

        private static int clamp(int v, int lo, int hi) {
            return v < lo ? lo : (v > hi ? hi : v);
        }

        /** Средний RGB прямоугольника [x0,x1)×[y0,y1) → {r,g,b}. */
        double[] meanRgb(int x0, int y0, int x1, int y1) {
            double area = Math.max(1, (x1 - x0)) * Math.max(1, (y1 - y0));
            return new double[]{
                    sum(r, x0, y0, x1, y1) / area,
                    sum(g, x0, y0, x1, y1) / area,
                    sum(b, x0, y0, x1, y1) / area
            };
        }
    }

    /** Оценка кандидата (x,y,size) в уменьшенных координатах. */
    private static class Score {
        double value;
        double separation;
        double withinStd;
        double[] parityA;
        double[] parityB;
    }

    private static Score scoreCandidate(Integrals img, int x, int y, int size, boolean useColor) {
        double cs = size / 8.0;
        int off = Math.max(1, (int) (cs * 0.06));
        int patch = Math.max(1, (int) (cs * 0.24));
        if (patch < 1) patch = 1;

        double sumA = 0, sumB = 0;
        int countA = 0, countB = 0;
        double[][] cellMeans = new double[64][];
        for (int row = 0; row < 8; row++) {
            for (int col = 0; col < 8; col++) {
                int cx = x + (int) (col * cs);
                int cy = y + (int) (row * cs);
                int x2 = cx + (int) cs - off - patch;
                int y2 = cy + (int) cs - off - patch;
                if (x2 <= cx + off || y2 <= cy + off) {
                    x2 = cx + off + patch;
                    y2 = cy + off + patch;
                }
                double[] m = new double[3];
                double area = 0;
                int[][] patches = {
                        {cx + off, cy + off},
                        {x2, cy + off},
                        {cx + off, y2},
                        {x2, y2}
                };
                for (int[] p : patches) {
                    double[] pm = img.meanRgb(p[0], p[1], p[0] + patch, p[1] + patch);
                    double a = Math.max(1, patch) * Math.max(1, patch);
                    for (int ch = 0; ch < 3; ch++) m[ch] += pm[ch] * a;
                    area += a;
                }
                for (int ch = 0; ch < 3; ch++) m[ch] /= area;
                cellMeans[row * 8 + col] = m;
                double lum = 0.299 * m[0] + 0.587 * m[1] + 0.114 * m[2];
                if (((row + col) & 1) == 0) {
                    sumA += lum;
                    countA++;
                } else {
                    sumB += lum;
                    countB++;
                }
            }
        }
        double meanA = sumA / Math.max(1, countA);
        double meanB = sumB / Math.max(1, countB);

        double sep;
        double within;
        double[] parityA = new double[3];
        double[] parityB = new double[3];
        if (useColor) {
            double[] accA = new double[3];
            double[] accB = new double[3];
            for (int i = 0; i < 64; i++) {
                int row = i / 8, col = i % 8;
                double[] acc = (((row + col) & 1) == 0) ? accA : accB;
                for (int ch = 0; ch < 3; ch++) acc[ch] += cellMeans[i][ch];
            }
            for (int ch = 0; ch < 3; ch++) {
                parityA[ch] = accA[ch] / 32.0;
                parityB[ch] = accB[ch] / 32.0;
            }
            double dist2 = 0;
            for (int ch = 0; ch < 3; ch++) {
                double d = parityA[ch] - parityB[ch];
                dist2 += d * d;
            }
            sep = Math.sqrt(dist2);
            double withinVar = 0;
            for (int i = 0; i < 64; i++) {
                int row = i / 8, col = i % 8;
                double[] par = (((row + col) & 1) == 0) ? parityA : parityB;
                for (int ch = 0; ch < 3; ch++) {
                    double d = cellMeans[i][ch] - par[ch];
                    withinVar += d * d;
                }
            }
            within = Math.sqrt(withinVar / 64.0);
        } else {
            sep = Math.abs(meanA - meanB);
            double withinVar = 0;
            for (int i = 0; i < 64; i++) {
                int row = i / 8, col = i % 8;
                double par = (((row + col) & 1) == 0) ? meanA : meanB;
                double lum = 0.299 * cellMeans[i][0] + 0.587 * cellMeans[i][1] + 0.114 * cellMeans[i][2];
                double d = lum - par;
                withinVar += d * d;
            }
            within = Math.sqrt(withinVar / 64.0);
            parityA = new double[]{meanA, meanA, meanA};
            parityB = new double[]{meanB, meanB, meanB};
        }

        Score s = new Score();
        s.separation = sep;
        s.withinStd = within;
        s.parityA = useColor ? parityA : null;
        s.parityB = useColor ? parityB : null;
        // Приоритет крупным кандидатам: подквадрат настоящей доски тоже «шахматный».
        double sizePrior = 0.55 + 0.45 * (size / (double) Math.min(img.w, img.h));
        s.value = (sep / (1.0 + within)) * sizePrior;
        return s;
    }

    /** Находит доску на изображении; null — не нашёл уверенно. */
    public static Result detect(Bitmap bmp) {
        if (bmp == null || bmp.getWidth() < 32 || bmp.getHeight() < 32) return null;
        int origW = bmp.getWidth();
        int origH = bmp.getHeight();
        double factor = origW > TARGET_WIDTH ? (double) TARGET_WIDTH / origW : 1.0;
        Bitmap small = bmp;
        if (factor < 1.0) {
            int sw = Math.max(32, (int) (origW * factor));
            int sh = Math.max(32, (int) (origH * factor));
            small = Bitmap.createScaledBitmap(bmp, sw, sh, true);
        }
        try {
            Integrals img = new Integrals(small);
            int w = img.w;
            int h = img.h;
            int maxSize = Math.min(w, h);
            int minSize = Math.max(40, (int) (maxSize * 0.28));

            int bestX = 0, bestY = 0, bestSize = minSize;
            double bestScore = -1;
            int step = 6;
            for (int size = minSize; size <= maxSize; size += 6) {
                int maxX = w - size;
                int maxY = h - size;
                if (maxX < 0 || maxY < 0) continue;
                for (int y = 0; y <= maxY; y += step) {
                    for (int x = 0; x <= maxX; x += step) {
                        Score s = scoreCandidate(img, x, y, size, false);
                        if (s.value > bestScore) {
                            bestScore = s.value;
                            bestX = x;
                            bestY = y;
                            bestSize = size;
                        }
                    }
                }
            }
            if (bestScore < 0) return null;

            // Точное позиционирование вокруг грубого максимума (full RGB).
            int cx = bestX, cy = bestY, cs = bestSize;
            Score current = scoreCandidate(img, cx, cy, cs, true);
            double sizePriorNorm = Math.min(w, h);
            // hill climbing с уменьшающимся шагом
            for (int delta = 8; delta >= 1; delta /= 2) {
                boolean improved = true;
                int guard = 0;
                while (improved && guard++ < 60) {
                    improved = false;
                    int[][] tries = {
                            {delta, 0, 0}, {-delta, 0, 0}, {0, delta, 0}, {0, -delta, 0},
                            {0, 0, delta}, {0, 0, -delta},
                            {delta, delta, 0}, {-delta, -delta, 0},
                            {delta, 0, delta}, {-delta, 0, -delta},
                            {0, delta, delta}, {0, -delta, -delta}
                    };
                    for (int[] t : tries) {
                        int nx = cx + t[0];
                        int ny = cy + t[1];
                        int ns = cs + t[2];
                        if (ns < 24 || nx < 0 || ny < 0 || nx + ns > w || ny + ns > h) continue;
                        if (ns > sizePriorNorm) continue;
                        Score cand = scoreCandidate(img, nx, ny, ns, true);
                        if (cand.value > current.value) {
                            cx = nx;
                            cy = ny;
                            cs = ns;
                            current = cand;
                            improved = true;
                        }
                    }
                }
            }
            double unused = valueOf.get();
            if (current.separation < 18) return null;

            Result res = new Result();
            double inv = 1.0 / factor;
            res.left = (float) (cx * inv);
            res.top = (float) (cy * inv);
            res.right = (float) ((cx + cs) * inv);
            res.bottom = (float) ((cy + cs) * inv);
            res.confidence = current.separation / (current.separation + current.withinStd + 1.0);
            double[] pa = current.parityA;
            double[] pb = current.parityB;
            double lumA = 0.299 * pa[0] + 0.587 * pa[1] + 0.114 * pa[2];
            double lumB = 0.299 * pb[0] + 0.587 * pb[1] + 0.114 * pb[2];
            double[] light = lumA >= lumB ? pa : pb;
            double[] dark = lumA >= lumB ? pb : pa;
            res.lightColor = Color.rgb(clamp255(light[0]), clamp255(light[1]), clamp255(light[2]));
            res.darkColor = Color.rgb(clamp255(dark[0]), clamp255(dark[1]), clamp255(dark[2]));
            return res;
        } finally {
            if (small != bmp) small.recycle();
        }
    }

    private static int clamp255(double v) {
        int i = (int) Math.round(v);
        return i < 0 ? 0 : (i > 255 ? 255 : i);
    }

    private BoardDetector() {
    }
}
