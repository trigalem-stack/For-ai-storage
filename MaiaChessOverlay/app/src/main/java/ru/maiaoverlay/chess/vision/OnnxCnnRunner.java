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

    private final OrtEnvironment environment;
    private final OrtSession session;
    private final String inputName;

    public OnnxCnnRunner(String modelPath) throws OrtException {
        this.environment = OrtEnvironment.getEnvironment();
        OrtSession.SessionOptions options = new OrtSession.SessionOptions();
        this.session = environment.createSession(modelPath, options);
        this.inputName = session.getInputNames().iterator().next();
    }

    @Override
    public float[][] predict(float[] inputNchw) throws OrtException {
        long[] shape = new long[]{64, 3, 48, 48};
        try (OnnxTensor tensor = OnnxTensor.createTensor(environment,
                java.nio.FloatBuffer.wrap(inputNchw), shape)) {
            Map<String, OnnxTensor> inputs = new HashMap<>();
            inputs.put(inputName, tensor);
            try (OrtSession.Result result = session.run(inputs)) {
                Object value = result.get(0).get().getValue();
                if (!(value instanceof float[][])) {
                    throw new OrtException("Неожиданный формат выхода CNN: "
                            + (value == null ? "null" : value.getClass().getName()));
                }
                float[][] logits = (float[][]) value;
                if (logits.length != 64) {
                    throw new OrtException("CNN вернула не 64 строки: " + logits.length);
                }
                return logits;
            }
        }
    }

    @Override
    public void close() {
        try {
            session.close();
        } catch (Exception ignored) { }
    }
}
