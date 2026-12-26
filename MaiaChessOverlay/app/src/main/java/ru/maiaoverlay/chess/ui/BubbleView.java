package ru.maiaoverlay.chess.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

/**
 * Плавающий кружок поверх других приложений: перетаскивание пальцем,
 * тап — просканировать/проанализировать, долгое нажатие — меню.
 */
public class BubbleView extends View {

    public interface Listener {
        void onDragBy(float dxDp, float dyDp);
        void onTap();
        void onLongPress();
    }

    public static final int STATE_IDLE = 0;     // серая — не готово
    public static final int STATE_READY = 1;    // зелёная — стрелка показана
    public static final int STATE_THINKING = 2; // жёлтая — думаем
    public static final int STATE_ERROR = 3;    // красная — проблема

    private float stateColor = Color.argb(235, 120, 130, 140);
    private String label = "♞";
    private Listener listener;

    private float downX;
    private float downY;
    private float lastX;
    private float lastY;
    private long downTime;
    private boolean moved;
    private boolean longPressed;
    private final Runnable longPressRunnable = new Runnable() {
        @Override
        public void run() {
            if (!moved && System.currentTimeMillis() - downTime >= 500) {
                longPressed = true;
                if (listener != null) listener.onLongPress();
            }
        }
    };

    public BubbleView(Context context) {
        super(context);
        setBackgroundColor(Color.TRANSPARENT);
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public void setState(int state) {
        switch (state) {
            case STATE_READY:
                stateColor = Color.argb(240, 46, 190, 80);
                label = "♞";
                break;
            case STATE_THINKING:
                stateColor = Color.argb(240, 235, 170, 30);
                label = "…";
                break;
            case STATE_ERROR:
                stateColor = Color.argb(240, 220, 60, 60);
                label = "!";
                break;
            default:
                stateColor = Color.argb(235, 110, 120, 135);
                label = "♞";
                break;
        }
        invalidate();
    }

    public void setLabel(String newLabel) {
        label = newLabel == null ? "♞" : newLabel;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;
        float radius = Math.min(w, h) / 2f - 2f;
        float cx = w / 2f;
        float cy = h / 2f;

        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShadowLayer(10f, 0, 4f, Color.argb(120, 0, 0, 0));
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(stateColor);
        canvas.drawCircle(cx, cy, radius, paint);
        paint.clearShadowLayer();

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(2f, w * 0.04f));
        paint.setColor(Color.argb(230, 255, 255, 255));
        canvas.drawCircle(cx, cy, radius - paint.getStrokeWidth() / 2f, paint);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.WHITE);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(radius * 1.15f);
        paint.setShadowLayer(4f, 1f, 2f, Color.argb(140, 0, 0, 0));
        float textY = cy - (paint.descent() + paint.ascent()) / 2f;
        canvas.drawText(label, cx, textY, paint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        float density = getResources().getDisplayMetrics().density;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getRawX();
                downY = event.getRawY();
                lastX = downX;
                lastY = downY;
                downTime = System.currentTimeMillis();
                moved = false;
                longPressed = false;
                removeCallbacks(longPressRunnable);
                postDelayed(longPressRunnable, 550);
                return true;
            case MotionEvent.ACTION_MOVE:
                float dxTotal = event.getRawX() - downX;
                float dyTotal = event.getRawY() - downY;
                if (!moved && Math.sqrt(dxTotal * dxTotal + dyTotal * dyTotal) > 14f * density) {
                    moved = true;
                    removeCallbacks(longPressRunnable);
                }
                if (moved && listener != null) {
                    float dx = (event.getRawX() - lastX) / density;
                    float dy = (event.getRawY() - lastY) / density;
                    listener.onDragBy(dx, dy);
                }
                lastX = event.getRawX();
                lastY = event.getRawY();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(longPressRunnable);
                if (!moved && !longPressed && listener != null) {
                    if (System.currentTimeMillis() - downTime < 600) {
                        listener.onTap();
                    }
                }
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }
}
