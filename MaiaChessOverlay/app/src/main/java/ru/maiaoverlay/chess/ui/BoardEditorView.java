package ru.maiaoverlay.chess.ui;

import android.content.Context;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.widget.GridLayout;
import android.widget.TextView;

import ru.maiaoverlay.chess.chess.Board;

/**
 * Редактор позиции 8×8: касание по клетке циклит фигуры выбранного цвета
 * (пешка → конь → слон → ладья → ферзь → король → пусто), долгое касание
 * меняет цвет фигуры. Белые всегда внизу.
 */
public class BoardEditorView extends GridLayout {

    public interface Listener {
        void onBoardChanged(String fen);
    }

    private static final int[] CYCLE = {
            Board.PAWN, Board.KNIGHT, Board.BISHOP, Board.ROOK, Board.QUEEN, Board.KING, Board.EMPTY
    };
    private static final int LIGHT = Color.rgb(238, 238, 210);
    private static final int DARK = Color.rgb(118, 150, 86);
    private static final int HIGHLIGHT = Color.rgb(245, 215, 110);

    private final TextView[] cells = new TextView[64];
    private final int[] pieces = new int[64]; // внутренняя нумерация Board (0 = a8)
    private int editColor = Board.WHITE;
    private int sideToMove = Board.WHITE;
    private int highlightA = -1;
    private int highlightB = -1;
    private Listener listener;

    public BoardEditorView(Context context) {
        super(context);
        setColumnCount(8);
        setRowCount(8);
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                final int square = r * 8 + c; // дисплей: строка 0 = 8-я горизонталь
                TextView tv = new TextView(context);
                tv.setGravity(Gravity.CENTER);
                tv.setTextSize(25);
                tv.setIncludeFontPadding(false);
                GridLayout.LayoutParams lp = new GridLayout.LayoutParams(
                        GridLayout.spec(r, 1f), GridLayout.spec(c, 1f));
                lp.width = 0;
                lp.height = 0;
                tv.setLayoutParams(lp);
                tv.setOnClickListener(new OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        cyclePiece(square);
                    }
                });
                tv.setOnLongClickListener(new OnLongClickListener() {
                    @Override
                    public boolean onLongClick(View v) {
                        longPressCell(square);
                        return true;
                    }
                });
                cells[square] = tv;
                addView(tv);
            }
        }
        setBoard(Board.startPosition());
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public void setEditColor(int color) {
        this.editColor = color;
        render();
    }

    public int getEditColor() {
        return editColor;
    }

    public void setSideToMove(int side) {
        this.sideToMove = side;
    }

    public int getSideToMove() {
        return sideToMove;
    }

    public void setHighlight(int fromSquare, int toSquare) {
        highlightA = fromSquare;
        highlightB = toSquare;
        render();
    }

    public void clearHighlight() {
        highlightA = -1;
        highlightB = -1;
        render();
    }

    public void setBoard(Board board) {
        if (board == null) return;
        System.arraycopy(board.sq, 0, pieces, 0, 64);
        sideToMove = board.sideToMove;
        render();
        notifyChanged();
    }

    public void setFen(String fen) {
        if (fen == null || fen.trim().isEmpty()) return;
        try {
            setBoard(Board.fromFEN(fen));
        } catch (Exception ignored) { }
    }

    public Board getBoard() {
        Board b = new Board();
        System.arraycopy(pieces, 0, b.sq, 0, 64);
        b.sideToMove = sideToMove;
        b.castling = inferCastling(b);
        return b;
    }

    public String getFen() {
        return getBoard().toFEN();
    }

    private static int inferCastling(Board b) {
        int castling = 0;
        if (b.sq[60] == Board.KING) {
            if (b.sq[63] == Board.ROOK) castling |= Board.CASTLE_WK;
            if (b.sq[56] == Board.ROOK) castling |= Board.CASTLE_WQ;
        }
        if (b.sq[4] == -Board.KING) {
            if (b.sq[7] == -Board.ROOK) castling |= Board.CASTLE_BK;
            if (b.sq[0] == -Board.ROOK) castling |= Board.CASTLE_BQ;
        }
        return castling;
    }

    private void cyclePiece(int square) {
        int current = pieces[square];
        int next;
        if (current == Board.EMPTY || Integer.signum(current) != editColor) {
            next = editColor * Board.PAWN;
        } else {
            int type = Math.abs(current);
            int idx = 0;
            for (int i = 0; i < CYCLE.length; i++) {
                if (CYCLE[i] == type) idx = i;
            }
            int nextType = CYCLE[(idx + 1) % CYCLE.length];
            next = nextType == Board.EMPTY ? Board.EMPTY : editColor * nextType;
        }
        pieces[square] = next;
        render();
        notifyChanged();
    }

    private void longPressCell(int square) {
        int current = pieces[square];
        if (current != Board.EMPTY) {
            pieces[square] = -current;
        } else {
            pieces[square] = editColor * Board.PAWN;
        }
        render();
        notifyChanged();
    }

    private void notifyChanged() {
        if (listener != null) listener.onBoardChanged(getFen());
    }

    private void render() {
        for (int square = 0; square < 64; square++) {
            TextView tv = cells[square];
            int p = pieces[square];
            tv.setText(p == Board.EMPTY ? "" : String.valueOf(Board.unicodeGlyph(p)));
            if (p > 0) {
                tv.setTextColor(Color.WHITE);
                tv.setShadowLayer(5f, 1.5f, 1.5f, Color.rgb(40, 40, 40));
            } else {
                tv.setTextColor(Color.rgb(15, 15, 15));
                tv.setShadowLayer(3f, 1f, 1f, Color.argb(120, 255, 255, 255));
            }
            int row = square / 8;
            int col = square % 8;
            int bg = ((row + col) % 2 == 0) ? LIGHT : DARK;
            if (square == highlightA || square == highlightB) bg = HIGHLIGHT;
            tv.setBackgroundColor(bg);
        }
    }
}
