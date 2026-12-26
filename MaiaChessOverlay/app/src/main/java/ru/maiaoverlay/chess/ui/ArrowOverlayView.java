package ru.maiaoverlay.chess.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

import ru.maiaoverlay.chess.chess.Board;

/**
 * Полноэкранный прозрачный оверлей поверх любого приложения: рисует ТОЛЬКО финальную
 * стрелку (от фигуры — кружок/«обводка фигуры», к клетке назначения) и, если включено
 * в настройках, бледные стрелки остальных ходов из топа. Ходы коня рисуются изогнутой стрелкой.
 */
public class ArrowOverlayView extends View {

    private float boardLeft;
    private float boardTop;
    private float boardRight;
    private float boardBottom;
    private boolean hasBoard;
    private boolean whitePerspective = true;

    private int fromSquare = -1;
    private int toSquare = -1;
    private List<int[]> extraMoves = new ArrayList<>();
    private int arrowColor = Color.argb(235, 46, 204, 64);
    private float thicknessFrac = 0.20f;
    private boolean showPieceCircle = true;
    private boolean showDestCircle = true;
    private boolean showCoordinates = false;
    private boolean showOutline = false;
    private boolean animate = true;
    private boolean visibleAnalysis = false;

    public ArrowOverlayView(Context context) {
        super(context);
        setBackgroundColor(Color.TRANSPARENT);
    }

    public void setBoardRect(float left, float top, float right, float bottom, boolean whitePerspective) {
        this.boardLeft = left;
        this.boardTop = top;
        this.boardRight = right;
        this.boardBottom = bottom;
        this.whitePerspective = whitePerspective;
        this.hasBoard = right > left && bottom > top;
        invalidate();
    }

    public void setStyle(int color, float thicknessFrac, boolean pieceCircle, boolean destCircle,
                         boolean coordinates, boolean outline, boolean animate) {
        this.arrowColor = color;
        this.thicknessFrac = thicknessFrac;
        this.showPieceCircle = pieceCircle;
        this.showDestCircle = destCircle;
        this.showCoordinates = coordinates;
        this.showOutline = outline;
        this.animate = animate;
        invalidate();
    }

    public void setAnalysis(int from, int to, List<int[]> extras) {
        this.fromSquare = from;
        this.toSquare = to;
        this.extraMoves = extras == null ? new ArrayList<int[]>() : extras;
        this.visibleAnalysis = true;
        invalidate();
    }

    public void clearAnalysis() {
        this.visibleAnalysis = false;
        this.fromSquare = -1;
        this.toSquare = -1;
        this.extraMoves.clear();
        invalidate();
    }

    private float cellW() { return (boardRight - boardLeft) / 8f; }
    private float cellH() { return (boardBottom - boardTop) / 8f; }

    /**
     * Экранная клетка (col,row) для внутренней клетки Board при danej ориентации.
     * Чистая математика без Android — покрыта юнит-тестом: кружок строится ровно
     * вокруг клетки ходящей фигуры, без сдвигов «между фигурами».
     */
    public static int[] screenCellOf(int square, boolean whitePerspective) {
        int file = Board.fileOf(square);
        int rankFromTop = Board.rankFromTopOf(square);
        int col = whitePerspective ? file : 7 - file;
        int row = whitePerspective ? rankFromTop : 7 - rankFromTop;
        return new int[]{col, row};
    }

    /** Экранный центр клетки в пикселях прямоугольника доски [left..right]×[top..bottom]. */
    public static float[] cellCenterPx(int square, boolean whitePerspective,
                                float left, float top, float right, float bottom) {
        int[] cell = screenCellOf(square, whitePerspective);
        float cellW = (right - left) / 8f;
        float cellH = (bottom - top) / 8f;
        return new float[]{left + (cell[0] + 0.5f) * cellW, top + (cell[1] + 0.5f) * cellH};
    }

    /** Экранный центр клетки по внутренней нумерации квадрата Board. */
    private float[] cellCenter(int square) {
        return cellCenterPx(square, whitePerspective, boardLeft, boardTop, boardRight, boardBottom);
    }

    private int[] screenCell(int square) {
        return screenCellOf(square, whitePerspective);
    }

    private int pulsingColor(int alphaScalePercent) {
        int baseAlpha = Color.alpha(arrowColor);
        int a = baseAlpha * alphaScalePercent / 100;
        if (animate) {
            double pulse = 0.88 + 0.12 * Math.sin(System.currentTimeMillis() / 260.0);
            a = (int) (a * pulse);
        }
        if (a < 0) a = 0;
        if (a > 255) a = 255;
        return Color.argb(a, Color.red(arrowColor), Color.green(arrowColor), Color.blue(arrowColor));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (animate && visibleAnalysis) {
            postInvalidateDelayed(90);
        }
        if (!hasBoard) return;

        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);

        if (showOutline) {
            paint.setColor(Color.argb(110, 255, 255, 255));
            paint.setStrokeWidth(Math.max(2f, cellW() * 0.03f));
            paint.setStyle(Paint.Style.STROKE);
            canvas.drawRect(boardLeft, boardTop, boardRight, boardBottom, paint);
            paint.setStyle(Paint.Style.STROKE);
        }

        if (showCoordinates) {
            paint.setStyle(Paint.Style.FILL);
            paint.setTextSize(cellW() * 0.30f);
            paint.setColor(Color.argb(190, 255, 255, 255));
            paint.setShadowLayer(4f, 2f, 2f, Color.argb(180, 0, 0, 0));
            for (int col = 0; col < 8; col++) {
                int file = whitePerspective ? col : 7 - col;
                String letter = String.valueOf((char) ('a' + file));
                float x = boardLeft + (col + 0.06f) * cellW();
                float y = boardBottom - cellH() * 0.08f;
                canvas.drawText(letter, x, y, paint);
            }
            for (int row = 0; row < 8; row++) {
                int rankFromTop = whitePerspective ? row : 7 - row;
                String digit = String.valueOf(8 - rankFromTop);
                float x = boardLeft + cellW() * 0.06f;
                float y = boardTop + (row + 0.36f) * cellH();
                canvas.drawText(digit, x, y, paint);
            }
            paint.clearShadowLayer();
            paint.setStyle(Paint.Style.STROKE);
        }

        // Бледные дополнительные стрелки (только если пользователь отключил «только финальная»).
        for (int[] extra : extraMoves) {
            if (extra == null || extra.length < 2) continue;
            drawArrow(canvas, extra[0], extra[1], 70, thicknessFrac * 0.55f, false, false);
        }

        if (!visibleAnalysis || fromSquare < 0 || toSquare < 0) return;

        drawArrow(canvas, fromSquare, toSquare, 100, thicknessFrac, showPieceCircle, showDestCircle);
    }

    private void drawArrow(Canvas canvas, int from, int to, int alphaPercent,
                           float thickFrac, boolean pieceCircle, boolean destCircle) {
        float[] start = cellCenter(from);
        float[] end = cellCenter(to);
        float cell = Math.min(cellW(), cellH());
        float shaftWidth = Math.max(3f, cell * thickFrac);

        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStyle(Paint.Style.FILL);

        // Круг назначения под стрелкой
        if (destCircle) {
            paint.setColor(pulsingColor(alphaPercent * 45 / 100));
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(end[0], end[1], cell * 0.46f, paint);
        }

        // Тёмная подложка для контраста на любой доске, затем цветная стрелка
        drawShaftAndHead(canvas, start, end, from, to, shaftWidth * 1.35f,
                Color.argb(Color.alpha(pulsingColor(alphaPercent)) * 55 / 100, 0, 0, 0));
        drawShaftAndHead(canvas, start, end, from, to, shaftWidth, pulsingColor(alphaPercent));

        // Обводка фигуры (кружок вокруг клетки, с которой ходим)
        if (pieceCircle) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(3f, cell * 0.09f));
            paint.setColor(Color.argb(200, 255, 255, 255));
            canvas.drawCircle(start[0], start[1], cell * 0.47f, paint);
            paint.setColor(pulsingColor(alphaPercent));
            paint.setStrokeWidth(Math.max(2f, cell * 0.055f));
            canvas.drawCircle(start[0], start[1], cell * 0.505f, paint);
        }
    }

    private void drawShaftAndHead(Canvas canvas, float[] start, float[] end, int from, int to,
                                  float shaftWidth, int color) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(shaftWidth);
        paint.setColor(color);

        int[] fromCell = screenCell(from);
        int[] toCell = screenCell(to);
        boolean knightLike = fromCell[0] != toCell[0] && fromCell[1] != toCell[1];

        float headLen = Math.min(cellW(), cellH()) * 0.62f;
        float headHalf = Math.min(cellW(), cellH()) * 0.30f;

        Path path = new Path();
        float tipX;
        float tipY;
        float dirX;
        float dirY;
        if (knightLike) {
            // Гнутая стрелка через угловую клетку (как принято у коня).
            float elbowX = boardLeft + (fromCell[0] + 0.5f) * cellW();
            float elbowY = boardTop + (toCell[1] + 0.5f) * cellH();
            float dx = end[0] - elbowX;
            float dy = end[1] - elbowY;
            float len = (float) Math.sqrt(dx * dx + dy * dy);
            if (len < 1) len = 1;
            dirX = dx / len;
            dirY = dy / len;
            tipX = end[0];
            tipY = end[1];
            float shaftEndX = tipX - dirX * headLen * 0.55f;
            float shaftEndY = tipY - dirY * headLen * 0.55f;
            path.moveTo(start[0], start[1]);
            path.lineTo(elbowX, elbowY);
            path.lineTo(shaftEndX, shaftEndY);
        } else {
            float dx = end[0] - start[0];
            float dy = end[1] - start[1];
            float len = (float) Math.sqrt(dx * dx + dy * dy);
            if (len < 1) len = 1;
            dirX = dx / len;
            dirY = dy / len;
            tipX = end[0];
            tipY = end[1];
            float shaftEndX = tipX - dirX * headLen * 0.55f;
            float shaftEndY = tipY - dirY * headLen * 0.55f;
            path.moveTo(start[0], start[1]);
            path.lineTo(shaftEndX, shaftEndY);
        }
        canvas.drawPath(path, paint);

        // Головка стрелки
        float baseX = tipX - dirX * headLen;
        float baseY = tipY - dirY * headLen;
        float perpX = -dirY;
        float perpY = dirX;
        Path head = new Path();
        head.moveTo(tipX, tipY);
        head.lineTo(baseX + perpX * headHalf, baseY + perpY * headHalf);
        head.lineTo(baseX - perpX * headHalf, baseY - perpY * headHalf);
        head.close();
        paint.setStyle(Paint.Style.FILL);
        canvas.drawPath(head, paint);
    }
}
