package ru.maiaoverlay.chess.vision;

import java.util.HashMap;
import java.util.Map;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;

/**
 * Раннер готовой CNN-модели фигур (piece_classifier.onnx из проекта OpenCV-Chess-Bot)
 * на официальном ONNX Runtime для Android.
 *
 * Модель: вход "squares" float [64, 3, 48, 48] (батч из 64 клеток, каналы BGR, значения /255),
 * выход "logits" float [64, 13]. Порядок классов — см. PieceClassifier.CNN_CLASS_PIECE.
 */
public final class OnnxCnnRunner implements PieceClassifier.CnnRunner, AutoCloseable {

    private static final int CELLS = 64;
    private static final int CLASSES = 13;

    private final OrtEnvironment environment;
    private final OrtSession session;
    private final String inputName;

    public OnnxCnnRunner(String modelPath) throws OrtException {
        this.environment = OrtEnvironment.getEnvironment();
        OrtSession.SessionOptions options = new OrtSession.SessionOptions();
        this.session = environment.createSession(modelPath, options);
        this.inputName = session.getInputNames().iterator().next();
    }

    public OnnxCnnRunner(byte[] modelBytes) throws OrtException {
        this.environment = OrtEnvironment.getEnvironment();
        OrtSession.SessionOptions options = new OrtSession.SessionOptions();
        this.session = environment.createSession(modelBytes, options);
        this.inputName = session.getInputNames().iterator().next();
    }

    /** Один пробный прогон на нулевом тензоре: сразу видно, жив ли нативный рантайм. */
    public void selfTest() throws OrtException {
        predict(new float[CELLS * 3 * 48 * 48]);
    }

    @Override
    public float[][] predict(float[] inputNchw) throws OrtException {
        long[] shape = new long[]{64, 3, 48, 48};
        try (OnnxTensor tensor = OnnxTensor.createTensor(environment,
                java.nio.FloatBuffer.wrap(inputNchw), shape)) {
            Map<String, OnnxTensor> inputs = new HashMap<>();
            inputs.put(inputName, tensor);
            try (OrtSession.Result result = session.run(inputs)) {
                return toLogits(result.get(0).getValue());
            }
        }
    }

    /**
     * Приводит выход ONNX Runtime к float[64][13]. В зависимости от версии рантайма
     * getValue() может вернуть float[][], плоский float[] или Object[] строк —
     * принимаем все варианты, иначе падаем с внятной ошибкой (её увидит статус).
     */
    public static float[][] toLogits(Object value) throws OrtException {
        float[][] logits = null;
        if (value instanceof float[][]) {
            logits = (float[][]) value;
        } else if (value instanceof float[]) {
            float[] flat = (float[]) value;
            if (flat.length == CELLS * CLASSES) {
                logits = new float[CELLS][CLASSES];
                for (int i = 0; i < CELLS; i++) {
                    System.arraycopy(flat, i * CLASSES, logits[i], 0, CLASSES);
                }
            }
        } else if (value instanceof Object[]) {
            Object[] rows = (Object[]) value;
            logits = new float[rows.length][];
            for (int i = 0; i < rows.length; i++) {
                Object row = rows[i];
                if (row instanceof float[]) {
                    logits[i] = (float[]) row;
                } else if (row instanceof Float[]) {
                    Float[] boxed = (Float[]) row;
                    logits[i] = new float[boxed.length];
                    for (int k = 0; k < boxed.length; k++) logits[i][k] = boxed[k];
                } else {
                    logits = null;
                    break;
                }
            }
        }
        if (logits == null || logits.length != CELLS) {
            throw new OrtException("Неожиданный формат выхода CNN: "
                    + (value == null ? "null" : value.getClass().getName())
                    + (logits == null ? "" : ", строк=" + logits.length));
        }
        for (float[] row : logits) {
            if (row == null || row.length != CLASSES) {
                throw new OrtException("CNN вернула строку не из 13 классов");
            }
        }
        return logits;
    }

    @Override
    public void close() {
        try {
            session.close();
        } catch (Exception ignored) { }
    }
}
