package ru.maiaoverlay.chess.vision;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Чистая Java-реализация готовой CNN-модели фигур из OpenCV-Chess-Bot
 * (та же архитектура и веса, что в piece_classifier.onnx):
 *
 *   Conv(3-&gt;32, 3x3, pad1) + ReLU + MaxPool2      48x48 -&gt; 24x24
 *   Conv(32-&gt;64, 3x3, pad1) + ReLU + MaxPool2     24x24 -&gt; 12x12
 *   Conv(64-&gt;128, 3x3, pad1) + ReLU + MaxPool2    12x12 -&gt; 6x6
 *   GlobalAveragePool -&gt; 128 -&gt; Linear -&gt; 13 классов
 *
 * Веса экспортированы из ONNX в assets/models/cnn_weights.bin (float32 LE,
 * порядок: conv1 w/b, conv2 w/b, conv3 w/b, fc w/b; всего 94925 чисел).
 * Никаких нативных библиотек: работает на любом устройстве и честно
 * проверяется JVM-тестами в CI на реальных скриншотах.
 */
public final class PureJavaCnn implements PieceClassifier.CnnRunner {

    private static final int CELLS = 64;
    private static final int CLASSES = 13;
    private static final int SIZE = 48;

    private static final int C1_W = 32 * 3 * 3 * 3;      // 864
    private static final int C1_B = 32;
    private static final int C2_W = 64 * 32 * 3 * 3;     // 18432
    private static final int C2_B = 64;
    private static final int C3_W = 128 * 64 * 3 * 3;    // 73728
    private static final int C3_B = 128;
    private static final int FC_W = 13 * 128;            // 1664
    private static final int FC_B = 13;
    private static final int TOTAL = C1_W + C1_B + C2_W + C2_B + C3_W + C3_B + FC_W + FC_B;

    private final float[] w;

    public PureJavaCnn(byte[] weightsBin) {
        if (weightsBin == null || weightsBin.length != TOTAL * 4) {
            throw new IllegalArgumentException("Веса CNN: ожидается " + (TOTAL * 4)
                    + " байт, получено " + (weightsBin == null ? 0 : weightsBin.length));
        }
        w = new float[TOTAL];
        ByteBuffer buf = ByteBuffer.wrap(weightsBin).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < TOTAL; i++) {
            w[i] = buf.getFloat(i * 4);
        }
    }

    /** Пробный прогон на нулях (проверка целостности весов и кода). */
    public void selfTest() {
        float[][] out = predict(new float[CELLS * 3 * SIZE * SIZE]);
        if (out.length != CELLS || out[0].length != CLASSES) {
            throw new IllegalStateException("PureJavaCnn selfTest провален");
        }
    }

    @Override
    public float[][] predict(float[] inputNchw) {
        float[][] logits = new float[CELLS][CLASSES];
        // Буферы слоёв переиспользуются для всех 64 клеток.
        float[] a1 = new float[32 * SIZE * SIZE];
        float[] p1 = new float[32 * 24 * 24];
        float[] a2 = new float[64 * 24 * 24];
        float[] p2 = new float[64 * 12 * 12];
        float[] a3 = new float[128 * 12 * 12];
        float[] p3 = new float[128 * 6 * 6];
        float[] gap = new float[128];
        int o1 = 0;
        int o2 = o1 + C1_W;
        int o3 = o2 + C1_B;
        int o4 = o3 + C2_W;
        int o5 = o4 + C2_B;
        int o6 = o5 + C3_W;
        int o7 = o6 + C3_B;
        int o8 = o7 + FC_W;
        for (int cell = 0; cell < CELLS; cell++) {
            int inOff = cell * 3 * SIZE * SIZE;
            convRelu(inputNchw, inOff, 3, SIZE, SIZE, w, o1, w, o2, 32, a1);
            maxPool2(a1, 32, SIZE, SIZE, p1);
            convRelu(p1, 0, 32, 24, 24, w, o3, w, o4, 64, a2);
            maxPool2(a2, 64, 24, 24, p2);
            convRelu(p2, 0, 64, 12, 12, w, o5, w, o6, 128, a3);
            maxPool2(a3, 128, 12, 12, p3);
            for (int c = 0; c < 128; c++) {
                double sum = 0;
                int base = c * 36;
                for (int i = 0; i < 36; i++) sum += p3[base + i];
                gap[c] = (float) (sum / 36.0);
            }
            float[] row = logits[cell];
            for (int k = 0; k < CLASSES; k++) {
                float s = w[o8 + k];
                int base = o7 + k * 128;
                for (int j = 0; j < 128; j++) {
                    s += w[base + j] * gap[j];
                }
                row[k] = s;
            }
        }
        return logits;
    }

    /**
     * Свертка 3x3 pad=1 stride=1 + ReLU.
     * in: плоский [cin][h][wd] начиная с inOff; wt/bias — срезы из w по смещениям.
     * out: [cout][h][wd] (целиком перезаписывается).
     */
    private static void convRelu(float[] in, int inOff, int cin, int h, int wd,
                                 float[] wtAll, int wtOff, float[] biasAll, int biasOff,
                                 int cout, float[] out) {
        int plane = h * wd;
        for (int oc = 0; oc < cout; oc++) {
            int oBase = oc * plane;
            float bias = biasAll[biasOff + oc];
            for (int i = 0; i < plane; i++) out[oBase + i] = bias;
            for (int ic = 0; ic < cin; ic++) {
                int inBase = inOff + ic * plane;
                int wBase = wtOff + ((oc * cin) + ic) * 9;
                for (int ky = 0; ky < 3; ky++) {
                    int yFrom = Math.max(0, 1 - ky);
                    int yTo = Math.min(h, h + 1 - ky);
                    if (yFrom >= yTo) continue;
                    for (int kx = 0; kx < 3; kx++) {
                        float weight = wtAll[wBase + ky * 3 + kx];
                        if (weight == 0f) continue;
                        int xFrom = Math.max(0, 1 - kx);
                        int xTo = Math.min(wd, wd + 1 - kx);
                        if (xFrom >= xTo) continue;
                        int inStart = inBase + (yFrom + ky - 1) * wd + (xFrom + kx - 1);
                        for (int y = yFrom; y < yTo; y++) {
                            int o = oBase + y * wd + xFrom;
                            int ii = inStart + (y - yFrom) * wd;
                            for (int x = xFrom; x < xTo; x++) {
                                out[o++] += weight * in[ii++];
                            }
                        }
                    }
                }
            }
            for (int i = 0; i < plane; i++) {
                if (out[oBase + i] < 0f) out[oBase + i] = 0f;
            }
        }
    }

    /** MaxPool 2x2 stride2. in: [c][h][wd]; out: [c][h/2][wd/2]. */
    private static float[] maxPool2(float[] in, int c, int h, int wd, float[] out) {
        int oh = h / 2;
        int ow = wd / 2;
        int inPlane = h * wd;
        int outPlane = oh * ow;
        for (int ch = 0; ch < c; ch++) {
            int inBase = ch * inPlane;
            int outBase = ch * outPlane;
            for (int y = 0; y < oh; y++) {
                int rowTop = inBase + (2 * y) * wd;
                int rowBot = rowTop + wd;
                int o = outBase + y * ow;
                for (int x = 0; x < ow; x++) {
                    int i0 = rowTop + 2 * x;
                    float m = in[i0];
                    if (in[i0 + 1] > m) m = in[i0 + 1];
                    if (in[rowBot + 2 * x] > m) m = in[rowBot + 2 * x];
                    if (in[rowBot + 2 * x + 1] > m) m = in[rowBot + 2 * x + 1];
                    out[o++] = m;
                }
            }
        }
        return out;
    }
}
