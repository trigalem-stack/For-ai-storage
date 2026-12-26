package ru.maiaoverlay.chess.chess;

/** Один ход: клетка-откуда, клетка-куда, фигура превращения (0 — нет), взятая фигура. */
public class Move {
    public final int from;
    public final int to;
    /** Тип фигуры превращения (QUEEN/ROOK/BISHOP/KNIGHT) или 0. */
    public final int promotion;
    /** Взятая фигура (со знаком) или EMPTY. */
    public final int captured;
    public final boolean enPassant;
    public final boolean castling;

    public Move(int from, int to, int promotion, int captured, boolean enPassant, boolean castling) {
        this.from = from;
        this.to = to;
        this.promotion = promotion;
        this.captured = captured;
        this.enPassant = enPassant;
        this.castling = castling;
    }

    public boolean isCapture() {
        return captured != Board.EMPTY || enPassant;
    }

    /** UCI-вида: "e2e4", "e7e8q". */
    public String toUci() {
        String s = Board.squareName(from) + Board.squareName(to);
        if (promotion != 0) {
            s += Character.toLowerCase(Board.charFromPiece(promotion));
        }
        return s;
    }

    @Override
    public String toString() {
        return toUci();
    }
}
