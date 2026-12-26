package ru.maiaoverlay.chess.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

/**
 * Ручная калибровка границ доски: четыре перетаскиваемых угла (квадрат сохраняется),
 * затемнение вне доски и кнопки «Готово / Авто / Отмена».
 */
public class CalibrationView extends FrameLayout {

    public interface Listener {
        void onDone(float left, float top, float right, float bottom);
        void onAuto();
        void onCancel();
    }

    private Listener listener;
    private final InnerView inner;
    private float left;
    private float top;
    private float right;
    private float bottom;
    private boolean initialized;

    public CalibrationView(Context context) {
        super(context);
        setBackgroundColor(Color.argb(40, 0, 0, 0));
        inner = new InnerView(context);
        addView(inner, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        LinearLayout buttons = new LinearLayout(context);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.CENTER);
        buttons.setPadding(dp(8), dp(8), dp(8), dp(8));

        Button done = makeButton(context, "Готово ✓", Color.rgb(46, 170, 80));
        done.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (listener != null && getWidth() > 0) {
                    listener.onDone(left / getWidth(), top / getHeight(),
                            right / getWidth(), bottom / getHeight());
                }
            }
        });
        Button auto = makeButton(context, "Авто", Color.rgb(90, 100, 115));
        auto.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (listener != null) listener.onAuto();
            }
        });
        Button cancel = makeButton(context, "Отмена", Color.rgb(180, 60, 60));
        cancel.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (listener != null) listener.onCancel();
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(4), 0, dp(4), 0);
        buttons.addView(done, lp);
        buttons.addView(auto, lp);
        buttons.addView(cancel, lp);

        LayoutParams buttonsLp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        buttonsLp.gravity = Gravity.BOTTOM;
        addView(buttons, buttonsLp);
    }

    private Button makeButton(Context context, String text, int color) {
        Button b = new Button(context);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setTextSize(15);
        b.setBackgroundColor(color);
        return b;
    }

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /** Установить начальный прямоугольник в долях экрана (0..1). */
    public void setRectFractions(float l, float t, float r, float b) {
        if (getWidth() > 0 && getHeight() > 0) {
            left = l * getWidth();
            top = t * getHeight();
            right = r * getWidth();
            bottom = b * getHeight();
            initialized = true;
            inner.invalidate();
        } else {
            // экран ещё не замерен — применим на следующем layout
            post(new Runnable() {
                @Override
                public void run() {
                    setRectFractions(l, t, r, b);
                }
            });
        }
    }

    private void ensureInitialized() {
        if (initialized) return;
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;
        float size = Math.min(w, h) * 0.92f;
        left = (w - size) / 2f;
        top = (h - size) / 2f;
        right = left + size;
        bottom = top + size;
        initialized = true;
    }

    private class InnerView extends View {
        private int draggingCorner = -1; // 0 TL, 1 TR, 2 BR, 3 BL

        InnerView(Context context) {
            super(context);
            setBackgroundColor(Color.TRANSPARENT);
        }

        private float[][] corners() {
            ensureInitialized();
            return new float[][]{
                    {left, top}, {right, top}, {right, bottom}, {left, bottom}
            };
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            ensureInitialized();
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

            // Затемнение вне доски
            Path outside = new Path();
            outside.addRect(0, 0, getWidth(), getHeight(), Path.Direction.CW);
            outside.addRect(left, top, right, bottom, Path.Direction.CCW);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(150, 0, 0, 0));
            canvas.drawPath(outside, paint);

            // Рамка доски
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(3));
            paint.setColor(Color.rgb(46, 204, 64));
            canvas.drawRect(left, top, right, bottom, paint);

            // Ручки углов
            float[][] cs = corners();
            String[] labels = {"1", "2", "3", "4"};
            for (int i = 0; i < 4; i++) {
                float cx = cs[i][0];
                float cy = cs[i][1];
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(i == draggingCorner ? Color.rgb(250, 200, 40) : Color.rgb(46, 204, 64));
                canvas.drawCircle(cx, cy, dp(22), paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(2));
                paint.setColor(Color.WHITE);
                canvas.drawCircle(cx, cy, dp(22), paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.WHITE);
                paint.setTextAlign(Paint.Align.CENTER);
                paint.setTextSize(dp(18));
                float textY = cy - (paint.descent() + paint.ascent()) / 2f;
                canvas.drawText(labels[i], cx, textY, paint);
            }

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(dp(17));
            paint.setShadowLayer(6f, 2f, 2f, Color.BLACK);
            canvas.drawText("Перетащите углы на углы шахматной доски", getWidth() / 2f, dp(42), paint);
            paint.clearShadowLayer();
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            float[][] cs = corners();
            float touchSlop = dp(48);
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    draggingCorner = -1;
                    float best = Float.MAX_VALUE;
                    for (int i = 0; i < 4; i++) {
                        float dx = event.getX() - cs[i][0];
                        float dy = event.getY() - cs[i][1];
                        float d = (float) Math.sqrt(dx * dx + dy * dy);
                        if (d < best) {
                            best = d;
                            draggingCorner = i;
                        }
                    }
                    if (best > touchSlop) draggingCorner = -1;
                    invalidate();
                    return true;
                }
                case MotionEvent.ACTION_MOVE: {
                    if (draggingCorner < 0) return true;
                    moveCorner(draggingCorner, event.getX(), event.getY());
                    invalidate();
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    draggingCorner = -1;
                    invalidate();
                    return true;
                default:
                    return super.onTouchEvent(event);
            }
        }

        private void moveCorner(int corner, float x, float y) {
            float oppX;
            float oppY;
            switch (corner) {
                case 0: oppX = right; oppY = bottom; break;
                case 1: oppX = left; oppY = bottom; break;
                case 2: oppX = left; oppY = top; break;
                default: oppX = right; oppY = top; break;
            }
            float size = Math.max(Math.abs(x - oppX), Math.abs(y - oppY));
            float maxSize = Math.min(getWidth(), getHeight()) * 0.98f;
            size = Math.max(dp(90), Math.min(size, maxSize));
            float dirX = (corner == 0 || corner == 3) ? -1f : 1f; // TL/BL слева от противоположного угла
            float dirY = (corner == 0 || corner == 1) ? -1f : 1f;
            float newX = oppX + dirX * size;
            float newY = oppY + dirY * size;
            // Клампим и пересчитываем квадрат, чтобы не уехать за экран
            newX = Math.max(0, Math.min(newX, getWidth()));
            newY = Math.max(0, Math.min(newY, getHeight()));
            float realSize = Math.max(Math.abs(newX - oppX), Math.abs(newY - oppY));
            float cx = oppX + dirX * realSize;
            float cy = oppY + dirY * realSize;
            float l = Math.min(oppX, cx);
            float r = Math.max(oppX, cx);
            float t = Math.min(oppY, cy);
            float b = Math.max(oppY, cy);
            left = l;
            right = r;
            top = t;
            bottom = b;
        }
    }
}
