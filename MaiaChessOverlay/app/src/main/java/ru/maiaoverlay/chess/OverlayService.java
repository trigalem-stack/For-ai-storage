package ru.maiaoverlay.chess;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjection.Callback;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import ru.maiaoverlay.chess.chess.Board;
import ru.maiaoverlay.chess.chess.ChessEngine;
import ru.maiaoverlay.chess.chess.MaiaLevels;
import ru.maiaoverlay.chess.chess.Move;
import ru.maiaoverlay.chess.ui.ArrowOverlayView;
import ru.maiaoverlay.chess.ui.BubbleView;
import ru.maiaoverlay.chess.ui.CalibrationView;
import ru.maiaoverlay.chess.vision.BoardDetector;
import ru.maiaoverlay.chess.vision.BoardScanner;
import ru.maiaoverlay.chess.vision.BotBoardDetector;
import ru.maiaoverlay.chess.vision.OnnxCnnRunner;
import ru.maiaoverlay.chess.vision.PieceClassifier;
import ru.maiaoverlay.chess.vision.PureJavaCnn;

/**
 * Foreground-сервис оверлея:
 *  — плавающий кружок (перетаскиваемый, тап = анализ, долгое нажатие = меню);
 *  — захват экрана через MediaProjection (VirtualDisplay + ImageReader);
 *  — автосканирование по таймеру: поиск доски, распознавание фигур, анализ движком Maia;
 *  — полноэкранная стрелка поверх чужих приложений;
 *  — ручная калибровка границ доски.
 */
public class OverlayService extends Service {

    public static final String ACTION_SCAN = "ru.maiaoverlay.SCAN";
    public static final String ACTION_CALIBRATE = "ru.maiaoverlay.CALIBRATE";
    public static final String ACTION_MANUAL_FEN = "ru.maiaoverlay.MANUAL_FEN";
    public static final String EXTRA_RESULT_CODE = "result_code";
    public static final String EXTRA_PROJECTION_DATA = "projection_data";
    public static final String EXTRA_FEN = "fen";
    public static final String EXTRA_AUTO_SCAN = "auto_scan_after_start";

    private static final int NOTIFICATION_ID = 4201;
    private static final String CHANNEL_ID = "maia_overlay";

    private Settings settings;
    private WindowManager windowManager;
    private Handler mainHandler;
    private HandlerThread captureThread;
    private Handler captureHandler;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    private BubbleView bubble;
    private WindowManager.LayoutParams bubbleParams;
    private ArrowOverlayView arrowView;
    private CalibrationView calibrationView;
    private LinearLayout menuView;
    private WindowManager.LayoutParams menuParams;
    private boolean menuShown;
    private boolean calibrating;

    private MediaProjection projection;
    private VirtualDisplay virtualDisplay;
    private ImageReader imageReader;
    private int screenW;
    private int screenH;
    private int screenDpi;

    private final Object bitmapLock = new Object();
    private Bitmap latestBitmap;
    private volatile boolean wantFrameNow = true;
    private long lastAcceptedFrameMs;

    private Board previousBoardForMoveDetection;
    private String lastAnalyzedFen;
    private float[] lastRectFractions; // left, top, right, bottom (доли кадра)
    private boolean lastWhitePerspective = true;
    private boolean scanInProgress;
    private boolean arrowsShown;
    private long lastTapMs;
    // Стабильность (v1.1): зафиксированная ориентация и подтверждение позиции
    // двумя сканами подряд в авторежиме — стрелка не «перебирает» варианты и не мигает.
    private Boolean lockedWhitePerspective;
    private String pendingFen;
    private int pendingCount;

    // Готовая CNN-модель фигур (OpenCV-Chess-Bot): создаётся лениво на worker-потоке.
    // Если ONNX Runtime не поднялся на устройстве — null, работает шаблонный фолбэк.
    private PieceClassifier.CnnRunner cnnRunner;
    private String cnnEngine = "";
    private String cnnError;
    private long cnnLastTryMs;

    // Стрелка и кружок прячутся на момент захвата кадра для распознавания:
    // иначе они попадают в снимок экрана и мешают распознавателю (и видны на скриншотах игры).
    private volatile long frameSeq;
    private volatile boolean overlaysHiddenForCapture;
    private int bubbleVisBeforeHide = View.VISIBLE;
    private int arrowVisBeforeHide = View.VISIBLE;

    private final Runnable autoScanRunnable = new Runnable() {
        @Override
        public void run() {
            if (!calibrating && settings.isAutoScan()) {
                scanAndAnalyze(false);
            }
            mainHandler.postDelayed(this, Math.max(500, settings.getScanIntervalMs()));
        }
    };

    // ------------------------------------------------------------- lifecycle

    @Override
    public void onCreate() {
        super.onCreate();
        settings = new Settings(this);
        windowManager = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        mainHandler = new Handler(Looper.getMainLooper());
        captureThread = new HandlerThread("maia-capture");
        captureThread.start();
        captureHandler = new Handler(captureThread.getLooper());

        createNotificationChannel();
        createBubble();
        createArrowView();
        createMenu();
        settings.setServiceRunning(true);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        settings.setServiceRunning(true);
        startForegroundCompat("Maia Overlay готов");
        if (intent == null) {
            scheduleAutoScan();
            return START_STICKY;
        }

        // Новое разрешение захвата экрана (приходит из MainActivity)
        if (intent.hasExtra(EXTRA_PROJECTION_DATA)) {
            setupProjection(intent);
            if (intent.getBooleanExtra(EXTRA_AUTO_SCAN, true)) {
                mainHandler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        scanAndAnalyze(true);
                    }
                }, 600);
            }
        }

        String action = intent.getAction();
        if (ACTION_SCAN.equals(action)) {
            hideMenu();
            scanAndAnalyze(true);
        } else if (ACTION_CALIBRATE.equals(action)) {
            hideMenu();
            showCalibration();
        } else if (ACTION_MANUAL_FEN.equals(action)) {
            String fen = intent.getStringExtra(EXTRA_FEN);
            if (fen != null && fen.trim().length() > 0) {
                analyzeManualFen(fen);
            }
        }

        scheduleAutoScan();
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        mainHandler.removeCallbacksAndMessages(null);
        try {
            if (virtualDisplay != null) virtualDisplay.release();
        } catch (Exception ignored) { }
        try {
            if (imageReader != null) imageReader.close();
        } catch (Exception ignored) { }
        try {
            if (projection != null) projection.stop();
        } catch (Exception ignored) { }
        removeViewQuietly(bubble);
        removeViewQuietly(arrowView);
        removeViewQuietly(calibrationView);
        removeViewQuietly(menuView);
        synchronized (bitmapLock) {
            if (latestBitmap != null && !latestBitmap.isRecycled()) latestBitmap.recycle();
            latestBitmap = null;
        }
        worker.shutdownNow();
        if (cnnRunner instanceof OnnxCnnRunner) {
            try { ((OnnxCnnRunner) cnnRunner).close(); } catch (Exception ignored) { }
        }
        if (captureThread != null) captureThread.quitSafely();
        settings.setServiceRunning(false);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    // ------------------------------------------------------------- окна

    private WindowManager.LayoutParams overlayParams(int w, int h, int x, int y, int flags) {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                w, h,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                flags,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.LEFT;
        p.x = x;
        p.y = y;
        return p;
    }

    private void createBubble() {
        bubble = new BubbleView(this);
        bubble.setState(BubbleView.STATE_IDLE);
        bubble.setListener(new BubbleView.Listener() {
            @Override
            public void onDragBy(float dxDp, float dyDp) {
                float density = getResources().getDisplayMetrics().density;
                bubbleParams.x += (int) (dxDp * density);
                bubbleParams.y += (int) (dyDp * density);
                DisplayMetrics dm = currentRealMetrics();
                bubbleParams.x = clamp(bubbleParams.x, 0, Math.max(0, dm.widthPixels - bubbleParams.width));
                bubbleParams.y = clamp(bubbleParams.y, 0, Math.max(0, dm.heightPixels - bubbleParams.height));
                positionMenuNearBubble();
                try {
                    windowManager.updateViewLayout(bubble, bubbleParams);
                } catch (Exception ignored) { }
            }

            @Override
            public void onTap() {
                long now = System.currentTimeMillis();
                if (now - lastTapMs < 350) {
                    lastTapMs = 0;
                    hideArrows();
                    setBubbleState(BubbleView.STATE_IDLE);
                    setStatus("Стрелка скрыта. Тап по кружку — анализ.");
                    return;
                }
                lastTapMs = now;
                if (menuShown) {
                    hideMenu();
                    return;
                }
                scanAndAnalyze(true);
            }

            @Override
            public void onLongPress() {
                if (menuShown) hideMenu();
                else showMenu();
            }
        });
        int size = dp(60);
        DisplayMetrics dm = currentRealMetrics();
        int x = Math.max(0, dm.widthPixels - size - dp(14));
        int y = dp(120);
        bubbleParams = overlayParams(size, size, x, y,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        if (android.provider.Settings.canDrawOverlays(this)) {
            try {
                windowManager.addView(bubble, bubbleParams);
            } catch (Exception e) {
                Toast.makeText(this, "Нет разрешения поверх окон", Toast.LENGTH_LONG).show();
            }
        } else {
            Toast.makeText(this, "Разрешите всплывающие окна в настройках приложения", Toast.LENGTH_LONG).show();
        }
    }

    private void createArrowView() {
        arrowView = new ArrowOverlayView(this);
        WindowManager.LayoutParams p = overlayParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT, 0, 0,
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN);
        arrowView.setStyle(settings.getArrowColor(), settings.getArrowThickness(),
                settings.isShowPieceCircle(), settings.isShowDestCircle(),
                settings.isShowCoordinates(), settings.isShowBoardOutline(), settings.isAnimateArrow());
        if (android.provider.Settings.canDrawOverlays(this)) {
            try {
                windowManager.addView(arrowView, p);
            } catch (Exception ignored) { }
        }
    }

    private void createMenu() {
        menuView = new LinearLayout(this);
        menuView.setOrientation(LinearLayout.VERTICAL);
        menuView.setBackgroundColor(Color.argb(235, 25, 28, 34));
        menuView.setPadding(dp(6), dp(6), dp(6), dp(6));
        menuView.addView(menuButton("◎ Анализ доски", new Runnable() {
            @Override public void run() { hideMenu(); scanAndAnalyze(true); }
        }));
        menuView.addView(menuButton("⌖ Калибровка доски", new Runnable() {
            @Override public void run() { hideMenu(); showCalibration(); }
        }));
        menuView.addView(menuButton("✎ Редактор доски", new Runnable() {
            @Override public void run() {
                hideMenu();
                Intent i = new Intent(OverlayService.this, MainActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                i.putExtra("open_editor", true);
                startActivity(i);
            }
        }));
        menuView.addView(menuButton("Скрыть стрелку", new Runnable() {
            @Override public void run() { hideMenu(); hideArrows(); setBubbleState(BubbleView.STATE_IDLE); }
        }));
        menuView.addView(menuButton("■ Остановить оверлей", new Runnable() {
            @Override public void run() { stopSelf(); }
        }));
        bubbleParams = bubbleParams != null ? bubbleParams : overlayParams(dp(60), dp(60), 0, dp(120), 0);
        int x = clamp(bubbleParams.x, 0, Math.max(0, currentRealMetrics().widthPixels - dp(180)));
        menuParams = overlayParams(WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                x, Math.min(bubbleParams.y + dp(68), Math.max(0, currentRealMetrics().heightPixels - dp(250))),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        menuView.setVisibility(View.GONE);
        if (android.provider.Settings.canDrawOverlays(this)) {
            try {
                windowManager.addView(menuView, menuParams);
            } catch (Exception ignored) { }
        }
    }

    private Button menuButton(String text, final Runnable action) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setTextSize(14);
        b.setBackgroundColor(Color.argb(0, 0, 0, 0));
        b.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        b.setPadding(dp(10), dp(10), dp(10), dp(10));
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                action.run();
            }
        });
        return b;
    }

    private void showMenu() {
        menuShown = true;
        positionMenuNearBubble();
        menuView.setVisibility(View.VISIBLE);
    }

    private void hideMenu() {
        menuShown = false;
        if (menuView != null) menuView.setVisibility(View.GONE);
    }

    private void positionMenuNearBubble() {
        if (menuView == null || bubbleParams == null || menuParams == null) return;
        DisplayMetrics dm = currentRealMetrics();
        menuParams.x = clamp(bubbleParams.x, 0, Math.max(0, dm.widthPixels - dp(180)));
        menuParams.y = clamp(bubbleParams.y + dp(66), 0, Math.max(0, dm.heightPixels - dp(260)));
        if (menuShown) {
            try {
                windowManager.updateViewLayout(menuView, menuParams);
            } catch (Exception ignored) { }
        }
    }

    private void showCalibration() {
        if (calibrationView == null) {
            calibrationView = new CalibrationView(this);
            calibrationView.setListener(new CalibrationView.Listener() {
                @Override
                public void onDone(float l, float t, float r, float b) {
                    settings.setCalibration(l, t, r, b);
                    resetStabilityLocks();
                    lastRectFractions = new float[]{l, t, r, b};
                    hideCalibration();
                    setStatus("Калибровка сохранена, сканирую…");
                    scanAndAnalyze(true);
                }

                @Override
                public void onAuto() {
                    settings.clearCalibration();
                    resetStabilityLocks();
                    lastRectFractions = null;
                    hideCalibration();
                    setStatus("Автопоиск доски включён");
                    scanAndAnalyze(true);
                }

                @Override
                public void onCancel() {
                    hideCalibration();
                }
            });
        }
        hideMenu();
        hideArrows();
        calibrating = true;
        bubble.setVisibility(View.GONE);
        WindowManager.LayoutParams p = overlayParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT, 0, 0,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN);
        try {
            windowManager.addView(calibrationView, p);
        } catch (Exception e) {
            if (calibrationView.getParent() == null) {
                calibrating = false;
                bubble.setVisibility(View.VISIBLE);
                return;
            }
        }
        float[] fr = settings.hasCalibration()
                ? new float[]{settings.getCalLeft(), settings.getCalTop(), settings.getCalRight(), settings.getCalBottom()}
                : (lastRectFractions != null ? lastRectFractions : new float[]{0.02f, 0.18f, 0.98f, 0.66f});
        calibrationView.setRectFractions(fr[0], fr[1], fr[2], fr[3]);
    }

    private void hideCalibration() {
        calibrating = false;
        removeViewQuietly(calibrationView);
        bubble.setVisibility(View.VISIBLE);
    }

    // ------------------------------------------------------------- захват экрана

    @SuppressWarnings("deprecation")
    private void setupProjection(Intent intent) {
        int resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED);
        Intent data = intent.getParcelableExtra(EXTRA_PROJECTION_DATA);
        if (data == null || resultCode != Activity.RESULT_OK) {
            setBubbleState(BubbleView.STATE_ERROR);
            setStatus("Захват экрана не разрешён");
            return;
        }
        releaseCapture();
        MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        if (mpm == null) return;
        try {
            projection = mpm.getMediaProjection(resultCode, data);
        } catch (Exception e) {
            setStatus("Ошибка MediaProjection: " + e.getMessage());
            return;
        }
        projection.registerCallback(new Callback() {
            @Override
            public void onStop() {
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        setBubbleState(BubbleView.STATE_ERROR);
                        setStatus("Захват экрана остановлен системой");
                    }
                });
            }
        }, mainHandler);

        DisplayMetrics dm = currentRealMetrics();
        screenW = dm.widthPixels;
        screenH = dm.heightPixels;
        screenDpi = dm.densityDpi;

        imageReader = ImageReader.newInstance(screenW, screenH, PixelFormat.RGBA_8888, 2);
        imageReader.setOnImageAvailableListener(new ImageReader.OnImageAvailableListener() {
            @Override
            public void onImageAvailable(ImageReader reader) {
                Image image = null;
                try {
                    image = reader.acquireLatestImage();
                    if (image == null) return;
                    long now = System.currentTimeMillis();
                    if (!wantFrameNow && now - lastAcceptedFrameMs < 300) return;
                    lastAcceptedFrameMs = now;
                    wantFrameNow = false;
                    Bitmap bmp = imageToBitmap(image);
                    if (bmp != null) {
                        Bitmap scaled = bmp;
                        int maxW = 900;
                        if (bmp.getWidth() > maxW) {
                            float scale = (float) maxW / bmp.getWidth();
                            scaled = Bitmap.createScaledBitmap(bmp, maxW,
                                    Math.max(1, (int) (bmp.getHeight() * scale)), true);
                            bmp.recycle();
                        }
                        synchronized (bitmapLock) {
                            if (latestBitmap != null && !latestBitmap.isRecycled()) {
                                latestBitmap.recycle();
                            }
                            latestBitmap = scaled;
                            frameSeq++;
                        }
                    }
                } catch (Exception ignored) {
                } finally {
                    if (image != null) image.close();
                }
            }
        }, captureHandler);

        virtualDisplay = projection.createVirtualDisplay(
                "maia-overlay",
                screenW, screenH, screenDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReader.getSurface(), null, null);
        wantFrameNow = true;
    }

    private Bitmap imageToBitmap(Image image) {
        int width = image.getWidth();
        int height = image.getHeight();
        Image.Plane[] planes = image.getPlanes();
        if (planes.length == 0) return null;
        Image.Plane plane = planes[0];
        ByteBuffer buffer = plane.getBuffer().duplicate();
        int rowStride = plane.getRowStride();
        int pixelStride = plane.getPixelStride();
        int[] pixels = new int[width * height];
        byte[] rowBytes = new byte[rowStride];
        for (int y = 0; y < height; y++) {
            buffer.position(y * rowStride);
            int toRead = Math.min(rowBytes.length, buffer.remaining());
            if (toRead <= 0) break;
            buffer.get(rowBytes, 0, toRead);
            int base = y * width;
            if (pixelStride == 4) {
                for (int x = 0; x < width; x++) {
                    int o = x * 4;
                    if (o + 3 >= toRead) break;
                    int r = rowBytes[o] & 0xff;
                    int g = rowBytes[o + 1] & 0xff;
                    int b = rowBytes[o + 2] & 0xff;
                    int a = rowBytes[o + 3] & 0xff;
                    pixels[base + x] = (a << 24) | (r << 16) | (g << 8) | b;
                }
            } else {
                for (int x = 0; x < width; x++) {
                    int o = x * pixelStride;
                    if (o + 3 >= toRead) break;
                    int r = rowBytes[o] & 0xff;
                    int g = rowBytes[o + 1] & 0xff;
                    int b = rowBytes[o + 2] & 0xff;
                    int a = rowBytes[o + 3] & 0xff;
                    pixels[base + x] = (a << 24) | (r << 16) | (g << 8) | b;
                }
            }
        }
        Bitmap bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        bmp.setPixels(pixels, 0, width, 0, 0, width, height);
        return bmp;
    }

    private void releaseCapture() {
        try {
            if (virtualDisplay != null) virtualDisplay.release();
        } catch (Exception ignored) { }
        virtualDisplay = null;
        try {
            if (imageReader != null) imageReader.close();
        } catch (Exception ignored) { }
        imageReader = null;
        try {
            if (projection != null) projection.stop();
        } catch (Exception ignored) { }
        projection = null;
    }

    // ------------------------------------------------------------- сканирование и анализ

    private void scheduleAutoScan() {
        mainHandler.removeCallbacks(autoScanRunnable);
        mainHandler.postDelayed(autoScanRunnable,
                Math.max(500, settings.getScanIntervalMs()));
    }

    /**
     * Ленивая инициализация готовой CNN-модели фигур (assets/models/piece_classifier.onnx,
     * проект OpenCV-Chess-Bot) через ONNX Runtime. Модель копируется из assets в кэш,
     * потому что OrtSession создаётся по пути к файлу. При любой ошибке — null
     * (сканер уйдёт в шаблонный фолбэк v1.1).
     */
    private PieceClassifier.CnnRunner ensureCnnRunner() {
        if (cnnRunner != null) return cnnRunner;
        long now = System.currentTimeMillis();
        if (cnnLastTryMs != 0 && now - cnnLastTryMs < 15000) return null;
        cnnLastTryMs = now;
        StringBuilder errors = new StringBuilder();
        // 1) ONNX Runtime: быстро, но на части устройств нативный рантайм может не подняться.
        try {
            byte[] modelBytes = readAssetFully("models/piece_classifier.onnx");
            OnnxCnnRunner runner;
            try {
                File modelFile = new File(getCacheDir(), "piece_classifier.onnx");
                try (FileOutputStream out = new FileOutputStream(modelFile)) {
                    out.write(modelBytes);
                }
                runner = new OnnxCnnRunner(modelFile.getAbsolutePath());
            } catch (Throwable pathError) {
                runner = new OnnxCnnRunner(modelBytes);
            }
            runner.selfTest(); // пробный прогон: нативный рантайм обязан работать
            cnnRunner = runner;
            cnnEngine = "ONNX";
            cnnError = null;
            return cnnRunner;
        } catch (Throwable t) {
            errors.append("ONNX: ").append(t.getClass().getSimpleName())
                    .append(": ").append(t.getMessage()).append("; ");
        }
        // 2) Чистая Java CNN: те же веса, без нативных библиотек — работает везде.
        try {
            PureJavaCnn pure = new PureJavaCnn(readAssetFully("models/cnn_weights.bin"));
            pure.selfTest();
            cnnRunner = pure;
            cnnEngine = "Java";
            cnnError = null;
            return cnnRunner;
        } catch (Throwable t) {
            errors.append("JavaCNN: ").append(t.getClass().getSimpleName())
                    .append(": ").append(t.getMessage());
        }
        cnnError = errors.toString().trim();
        return null;
    }

    private byte[] readAssetFully(String assetPath) throws Exception {
        try (InputStream in = getAssets().open(assetPath);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }

    private void hideOverlaysForCapture() {
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                if (bubble != null) {
                    bubbleVisBeforeHide = bubble.getVisibility();
                    bubble.setVisibility(View.INVISIBLE);
                }
                if (arrowView != null) {
                    arrowVisBeforeHide = arrowView.getVisibility();
                    arrowView.setVisibility(View.INVISIBLE);
                }
                overlaysHiddenForCapture = true;
            }
        });
    }

    private void showOverlaysAfterCapture() {
        if (!overlaysHiddenForCapture) return;
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                if (bubble != null) bubble.setVisibility(bubbleVisBeforeHide);
                if (arrowView != null) arrowView.setVisibility(arrowVisBeforeHide);
                overlaysHiddenForCapture = false;
            }
        });
    }

    private static class ScanOutcome {
        BoardScanner.Scan scan;
    }

    private Bitmap copyLatestBitmap() {
        synchronized (bitmapLock) {
            if (latestBitmap != null && !latestBitmap.isRecycled()) {
                return Bitmap.createBitmap(latestBitmap);
            }
        }
        return null;
    }

    /**
     * Границы + скан позиции по копии кадра. Автодетект всегда первый
     * (готовый детектор бота, затем прежний с подсказкой), ручная калибровка —
     * лишь запасной вариант: старая кривая калибровка больше не ломает скан.
     * quiet=true — без статусов (быстрый проход, когда стрелка ещё видна).
     */
    private ScanOutcome scanFrame(Bitmap srcCopy, boolean quiet) {
        RectF rectInSrc = null;
        float[] fractions = null;

        int[] framePixels = new int[srcCopy.getWidth() * srcCopy.getHeight()];
        srcCopy.getPixels(framePixels, 0, srcCopy.getWidth(), 0, 0,
                srcCopy.getWidth(), srcCopy.getHeight());
        BotBoardDetector.Rect br = BotBoardDetector.locateBoard(
                framePixels, srcCopy.getWidth(), srcCopy.getHeight());
        if (br != null && br.x1 - br.x0 >= 40 && br.y1 - br.y0 >= 40) {
            rectInSrc = new RectF(br.x0, br.y0, br.x1, br.y1);
            fractions = new float[]{
                    (float) br.x0 / srcCopy.getWidth(),
                    (float) br.y0 / srcCopy.getHeight(),
                    (float) br.x1 / srcCopy.getWidth(),
                    (float) br.y1 / srcCopy.getHeight()};
        } else {
            float[] hint = settings.hasCalibration()
                    ? new float[]{settings.getCalLeft(), settings.getCalTop(),
                            settings.getCalRight(), settings.getCalBottom()}
                    : lastRectFractions;
            BoardDetector.Result detected = BoardDetector.detect(srcCopy, hint);
            if (detected != null) {
                rectInSrc = new RectF(detected.left, detected.top, detected.right, detected.bottom);
                fractions = new float[]{
                        detected.left / srcCopy.getWidth(),
                        detected.top / srcCopy.getHeight(),
                        detected.right / srcCopy.getWidth(),
                        detected.bottom / srcCopy.getHeight()};
            } else if (settings.hasCalibration()) {
                float w = srcCopy.getWidth();
                float h = srcCopy.getHeight();
                rectInSrc = new RectF(settings.getCalLeft() * w, settings.getCalTop() * h,
                        settings.getCalRight() * w, settings.getCalBottom() * h);
                fractions = new float[]{settings.getCalLeft(), settings.getCalTop(),
                        settings.getCalRight(), settings.getCalBottom()};
            }
        }
        if (rectInSrc == null) {
            if (!quiet) {
                postStatus("Доска не найдена. Долгое нажатие на кружок → «Калибровка доски», "
                        + "обведите углы доски.", BubbleView.STATE_ERROR);
            }
            return null;
        }
        lastRectFractions = fractions;

        int rx = (int) Math.max(0, rectInSrc.left);
        int ry = (int) Math.max(0, rectInSrc.top);
        int rw = Math.min(srcCopy.getWidth() - rx, (int) (rectInSrc.right - rectInSrc.left));
        int rh = Math.min(srcCopy.getHeight() - ry, (int) (rectInSrc.bottom - rectInSrc.top));
        if (rw < 40 || rh < 40) {
            if (!quiet) {
                postStatus("Доска слишком маленькая на экране — откалибруйте вручную",
                        BubbleView.STATE_ERROR);
            }
            return null;
        }
        Bitmap crop = Bitmap.createBitmap(srcCopy, rx, ry, rw, rh);
        BoardScanner.Scan scan;
        try {
            scan = BoardScanner.scan(crop, settings.getPieceStyle(), effectiveOrientationMode(),
                    settings.getSideMode(), previousBoardForMoveDetection, ensureCnnRunner());
        } finally {
            crop.recycle();
        }
        ScanOutcome outcome = new ScanOutcome();
        outcome.scan = scan;
        return outcome;
    }

    private void scanAndAnalyze(final boolean manual) {
        if (calibrating) return;
        if (projection == null) {
            if (manual) {
                setBubbleState(BubbleView.STATE_ERROR);
                setStatus("Сначала разрешите захват экрана в приложении");
            }
            return;
        }
        synchronized (this) {
            if (scanInProgress) return;
            scanInProgress = true;
        }
        wantFrameNow = true;
        setBubbleState(BubbleView.STATE_THINKING);

        worker.execute(new Runnable() {
            @Override
            public void run() {
                Bitmap srcCopy = null;
                Bitmap crop = null;
                try {
                    // Быстрый проход по текущему кадру: позиция та же — стрелка уже
                    // висит, ничего не прячем и не мигаем на экране.
                    if (!manual && lastAnalyzedFen != null) {
                        Bitmap peekCopy = copyLatestBitmap();
                        if (peekCopy != null) {
                            ScanOutcome peek = scanFrame(peekCopy, true);
                            peekCopy.recycle();
                            if (peek != null && peek.scan.fen.equals(lastAnalyzedFen)) {
                                return;
                            }
                        }
                    }
                    // Позиция изменилась (или ручной тап): чистый кадр без стрелки/кружка —
                    // распознаватель не должен видеть наши собственные подсказки.
                    hideOverlaysForCapture();
                    try {
                        Thread.sleep(60);
                        wantFrameNow = true;
                        long seqAtHide = frameSeq;
                        long deadline = System.currentTimeMillis() + 900;
                        while (frameSeq == seqAtHide && System.currentTimeMillis() < deadline) {
                            Thread.sleep(15);
                        }
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                    }
                    srcCopy = copyLatestBitmap();
                    showOverlaysAfterCapture();
                    if (srcCopy == null) {
                        postStatus("Кадр с экрана ещё не пришёл — откройте партию и нажмите кружок ещё раз",
                                BubbleView.STATE_ERROR);
                        return;
                    }

                    ScanOutcome outcome = scanFrame(srcCopy, false);
                    if (outcome == null) return;
                    BoardScanner.Scan scan = outcome.scan;


                    if (!scan.kingsOk) {
                        saveLast(scan.fen, "", "короля не видно: откройте редактор доски");
                        previousBoardForMoveDetection = scan.board.copy();
                        postStatus("Не распознался король. Откройте «Редактор доски» и поправьте фигуру "
                                + "(FEN: " + scan.fen + ")", BubbleView.STATE_ERROR);
                        return;
                    }

                    // Валидация позиции: недостижимая по правилам позиция (пешка на крайней
                    // горизонтали, король соперника под шахом при чужом ходе, короли рядом)
                    // означает ошибку распознавания — по ней стрелку не показываем.
                    if (!scan.valid) {
                        String reason;
                        if (scan.pawnOnBackRank) {
                            reason = "пешка на крайней горизонтали";
                        } else if (scan.opponentKingInCheck) {
                            reason = "король соперника под шахом не в свой ход — неверно определена сторона хода или фигура";
                        } else if (scan.kingsAdjacent) {
                            reason = "короли стоят на соседних клетках";
                        } else {
                            reason = "позиция не проходит проверку";
                        }
                        saveLast(scan.fen, "", reason);
                        previousBoardForMoveDetection = scan.board.copy();
                        postStatus("Позиция недостоверна: " + reason + ". Попробуйте нажать кружок ещё раз "
                                + "или откройте «Редактор доски» (FEN: " + scan.fen + ")", BubbleView.STATE_ERROR);
                        return;
                    }

                    // Подтверждение позиции (автоскан): один и тот же FEN в двух сканах подряд.
                    // Во время анимации хода соперника кадры промежуточные — без этого стрелка
                    // успевала показать 2-3 разных хода. Тап по кружку анализирует сразу.
                    if (!manual) {
                        if (scan.fen.equals(pendingFen)) {
                            pendingCount++;
                        } else {
                            pendingFen = scan.fen;
                            pendingCount = 1;
                        }
                        if (pendingCount < 2) {
                            postStatus("Позиция замечена, подтверждаю следующим сканом…",
                                    BubbleView.STATE_THINKING);
                            return;
                        }
                    } else {
                        pendingFen = scan.fen;
                        pendingCount = 2;
                    }

                    if (scan.fen.equals(lastAnalyzedFen) && arrowsShown) {
                        // Позиция та же — стрелку не пересчитываем (не мигает), но обновим геометрию.
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                setBubbleState(BubbleView.STATE_READY);
                                refreshArrowStyle();
                            }
                        });
                        previousBoardForMoveDetection = scan.board.copy();
                        return;
                    }

                    MaiaLevels.Level level = MaiaLevels.byRating(settings.getMaiaRating());
                    ChessEngine.AnalysisResult result = new ChessEngine().analyze(scan.board, level);
                    previousBoardForMoveDetection = scan.board.copy();

                    if (result.bestMove == null) {
                        String what = result.checkmate ? "Мат на доске — ходов нет" : "Пат на доске — ходов нет";
                        saveLast(scan.fen, "", what);
                        postStatus(what, BubbleView.STATE_ERROR);
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() { hideArrows(); }
                        });
                        return;
                    }

                    // Страховка: показываем только ход, который легален в распознанной позиции
                    // и начинается ровно с клетки фигуры стороны хода. Нелегальный ход не рисуем.
                    if (!isLegalMove(scan.board, result.bestMove)) {
                        String what = "Движок предложил недопустимый ход " + result.bestSan
                                + " — позиция, похоже, распознана неверно";
                        saveLast(scan.fen, result.bestSan, what);
                        postStatus(what + ". Откройте «Редактор доски» (FEN: " + scan.fen + ")",
                                BubbleView.STATE_ERROR);
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() { hideArrows(); }
                        });
                        return;
                    }

                    lastAnalyzedFen = scan.fen;
                    String lineJoined = joinStrings(result.lineSan, " ");

                    // Ход соперника (ИИ): стрелку и кружок не показываем — они только
                    // на вашем ходе. Позицию всё равно запоминаем для детекта хода.
                    int userColor = scan.whitePerspective ? Board.WHITE : Board.BLACK;
                    if (scan.board.sideToMove != userColor && settings.isHideArrowOnOpponentTurn()) {
                        saveLast(scan.fen, result.bestSan,
                                "ход соперника — стрелка скрыта; " + lineJoined);
                        postStatus("Ход соперника — стрелка скрыта"
                                        + (scan.usedCnn ? " • CNN ✓ (" + cnnEngine + ")" : ""),
                                BubbleView.STATE_READY);
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() { hideArrows(); }
                        });
                        return;
                    }
                    saveLast(scan.fen, result.bestSan, (scan.usedCnn ? "CNN" : "fallback") + "; " + lineJoined);

                    final Move best = result.bestMove;
                    final List<int[]> extras = new ArrayList<>();
                    if (!settings.isShowOnlyFinalArrow()) {
                        for (ChessEngine.ScoredMove sm : result.topMoves) {
                            if (sm.move.from == best.from && sm.move.to == best.to
                                    && sm.move.promotion == best.promotion) continue;
                            extras.add(new int[]{sm.move.from, sm.move.to});
                        }
                    }
                    final float[] fractions = lastRectFractions;
                    final BoardScanner.Scan scanRef = scan;
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            showAnalysisArrow(best, extras, fractions, scanRef.whitePerspective);
                            setBubbleState(BubbleView.STATE_READY);
                            if (settings.isVibrateOnFound()) vibrateShort();
                        }
                    });

                    StringBuilder status = new StringBuilder();
                    status.append("Maia ").append(level.rating).append(": ").append(result.bestSan);
                    status.append(" • ").append(result.scoreText());
                    if (scan.sideAssumed) status.append(" • сторона хода предположена (нижняя)");
                    if (scan.usedCnn) {
                        status.append(" • CNN ✓ (").append(cnnEngine.isEmpty() ? "?" : cnnEngine).append(")");
                    } else {
                        status.append(" • ⚠ запасной режим распознавания");
                        String cnnErr = scan.cnnError != null ? scan.cnnError : cnnError;
                        if (cnnErr != null) {
                            status.append(" (CNN: ")
                                    .append(cnnErr.length() > 90 ? cnnErr.substring(0, 90) + "…" : cnnErr)
                                    .append(")");
                        }
                    }
                    if (scan.lowConfidenceCells > 3) {
                        status.append(" • ⚠ сомнительных клеток: ").append(scan.lowConfidenceCells)
                                .append(" — проверьте в редакторе");
                    }
                    if (!lineJoined.equals(result.bestSan)) status.append(" • линия: ").append(lineJoined);
                    setStatus(status.toString());
                } catch (Exception e) {
                    postStatus("Ошибка анализа: " + e.getMessage(), BubbleView.STATE_ERROR);
                } finally {
                    showOverlaysAfterCapture();
                    synchronized (OverlayService.this) {
                        scanInProgress = false;
                    }
                    if (crop != null && !crop.isRecycled()) crop.recycle();
                    if (srcCopy != null && !srcCopy.isRecycled()) srcCopy.recycle();
                }
            }
        });
    }

    private int effectiveOrientationMode() {
        int mode = settings.getOrientationMode();
        if (mode == BoardScanner.ORIENT_AUTO && lockedWhitePerspective != null) {
            return lockedWhitePerspective
                    ? BoardScanner.ORIENT_WHITE_BOTTOM
                    : BoardScanner.ORIENT_BLACK_BOTTOM;
        }
        return mode;
    }

    private void resetStabilityLocks() {
        lockedWhitePerspective = null;
        pendingFen = null;
        pendingCount = 0;
    }

    private void analyzeManualFen(String fen) {
        try {
            Board board = Board.fromFEN(fen);
            MaiaLevels.Level level = MaiaLevels.byRating(settings.getMaiaRating());
            final ChessEngine.AnalysisResult result = new ChessEngine().analyze(board, level);
            if (result.bestMove == null) {
                setStatus("В позиции нет ходов (мат/пат или битая позиция)");
                return;
            }
            if (!isLegalMove(board, result.bestMove)) {
                setStatus("Недопустимый ход " + result.bestSan + " — стрелка не показана");
                return;
            }
            float[] fractions = lastRectFractions;
            if (fractions == null && settings.hasCalibration()) {
                fractions = new float[]{settings.getCalLeft(), settings.getCalTop(),
                        settings.getCalRight(), settings.getCalBottom()};
            }
            if (fractions == null) {
                fractions = new float[]{0.02f, 0.18f, 0.98f, 0.66f};
            }
            final float[] fr = fractions;
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    showAnalysisArrow(result.bestMove, new ArrayList<int[]>(), fr, lastWhitePerspective);
                    setBubbleState(BubbleView.STATE_READY);
                }
            });
            saveLast(fen, result.bestSan, joinStrings(result.lineSan, " "));
            setStatus("Maia " + level.rating + " (ручная позиция): " + result.bestSan
                    + " • " + result.scoreText());
        } catch (Exception e) {
            setStatus("Ошибка ручной позиции: " + e.getMessage());
        }
    }

    /**
     * Ход допустим только если: клетка from содержит фигуру стороны хода и сам ход
     * есть в списке легальных ходов позиции (правила шахмат, включая рокировку,
     * взятие на проходе и превращение). Нелегальные ходы не показываются никогда.
     */
    static boolean isLegalMove(Board board, Move move) {
        if (board == null || move == null) return false;
        int piece = board.sq[move.from];
        if (piece == Board.EMPTY || Integer.signum(piece) != board.sideToMove) return false;
        for (Move m : board.legalMoves(board.sideToMove)) {
            if (m.from == move.from && m.to == move.to && m.promotion == move.promotion) {
                return true;
            }
        }
        return false;
    }

    private void showAnalysisArrow(Move move, List<int[]> extras, float[] fractions, boolean whitePerspective) {
        if (fractions == null || fractions.length < 4) return;
        DisplayMetrics dm = currentRealMetrics();
        float l = fractions[0] * dm.widthPixels;
        float t = fractions[1] * dm.heightPixels;
        float r = fractions[2] * dm.widthPixels;
        float b = fractions[3] * dm.heightPixels;
        arrowView.setBoardRect(l, t, r, b, whitePerspective);
        refreshArrowStyle();
        arrowView.setAnalysis(move.from, move.to, extras);
        arrowsShown = true;
    }

    private void refreshArrowStyle() {
        arrowView.setStyle(settings.getArrowColor(), settings.getArrowThickness(),
                settings.isShowPieceCircle(), settings.isShowDestCircle(),
                settings.isShowCoordinates(), settings.isShowBoardOutline(), settings.isAnimateArrow());
    }

    private void hideArrows() {
        arrowsShown = false;
        lastAnalyzedFen = null;
        pendingFen = null;
        pendingCount = 0;
        if (arrowView != null) arrowView.clearAnalysis();
    }

    // ------------------------------------------------------------- утилиты

    private void setBubbleState(final int state) {
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                if (bubble != null) bubble.setState(state);
            }
        });
    }

    private void postStatus(final String text, final int bubbleState) {
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                if (bubble != null) bubble.setState(bubbleState);
                setStatus(text);
            }
        });
    }

    private void setStatus(String text) {
        Notification n = buildNotification(text);
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(NOTIFICATION_ID, n);
    }

    private void saveLast(String fen, String san, String line) {
        saveLast(fen, san, "", line);
    }

    private void saveLast(String fen, String san, String uci, String line) {
        settings.saveLastAnalysis(fen, san, uci, line);
    }

    private void vibrateShort() {
        try {
            Vibrator vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (vibrator != null) {
                vibrator.vibrate(VibrationEffect.createOneShot(35, VibrationEffect.DEFAULT_AMPLITUDE));
            }
        } catch (Exception ignored) { }
    }

    private static String joinStrings(List<String> items, String sep) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) sb.append(sep);
            sb.append(items.get(i));
        }
        return sb.toString();
    }

    @SuppressWarnings("deprecation")
    private DisplayMetrics currentRealMetrics() {
        DisplayMetrics dm = new DisplayMetrics();
        windowManager.getDefaultDisplay().getRealMetrics(dm);
        return dm;
    }

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private void removeViewQuietly(View view) {
        if (view == null) return;
        try {
            windowManager.removeView(view);
        } catch (Exception ignored) { }
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, "Maia Overlay", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Плавающий кружок и стрелка лучшего хода");
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.createNotificationChannel(channel);
        }
    }

    private Notification buildNotification(String text) {
        Intent open = new Intent(this, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        builder.setSmallIcon(android.R.drawable.ic_menu_compass)
                .setContentTitle("Maia Overlay ♞")
                .setContentText(text)
                .setContentIntent(pi)
                .setOngoing(true);
        return builder.build();
    }

    private void startForegroundCompat(String text) {
        Notification n = buildNotification(text);
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(NOTIFICATION_ID, n);
        }
    }
}
