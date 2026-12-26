package ru.maiaoverlay.chess.chess;

import java.util.ArrayList;
import java.util.List;

/**
 * Полноценная шахматная доска: FEN, генерация легальных ходов (включая рокировку,
 * взятие на проходе и превращение), проверка шаха/мата/пата, SAN-нотация.
 *
 * Внутренняя нумерация клеток: 0 = a8, 7 = h8, 56 = a1, 63 = h1
 * (как строки FEN сверху вниз). file = sq % 8, rankFromTop = sq / 8.
 * Фигуры: знак "+" — белые, "-" — чёрные; абсолютное значение — тип фигуры.
 */
public class Board {

    public static final int EMPTY = 0;
    public static final int PAWN = 1;
    public static final int KNIGHT = 2;
    public static final int BISHOP = 3;
    public static final int ROOK = 4;
    public static final int QUEEN = 5;
    public static final int KING = 6;

    public static final int WHITE = 1;
    public static final int BLACK = -1;

    public static final int CASTLE_WK = 1;
    public static final int CASTLE_WQ = 2;
    public static final int CASTLE_BK = 4;
    public static int CASTLE_BQ = 8;

    public int[] sq = new int[64];
    public int sideToMove = WHITE;
    public int castling = 0;
    public int enPassantSquare = -1;
    public int halfmoveClock = 0;
    public int fullmoveNumber = 1;

    public Board() {
    }

    public Board copy() {
        Board b = new Board();
        System.arraycopy(this.sq, 0, b.sq, 0, 64);
        b.sideToMove = this.sideToMove;
        b.castling = this.castling;
        b.enPassantSquare = this.enPassantSquare;
        b.halfmoveClock = this.halfmoveClock;
        b.fullmoveNumber = this.fullmoveNumber;
        return b;
    }

    // ------------------------------------------------------------------ FEN

    public static Board fromFEN(String fen) {
        Board b = new Board();
        if (fen == null) {
            return b;
        }
        String[] parts = fen.trim().split("\\s+");
        String placement = parts.length > 0 ? parts[0] : "";
        String[] rows = placement.split("/", -1);
        for (int r = 0; r < 8 && r < rows.length; r++) {
            int f = 0;
            String row = rows[r];
            for (int i = 0; i < row.length() && f < 8; i++) {
                char c = row.charAt(i);
                if (c >= '1' && c <= '8') {
                    f += (c - '0');
                } else {
                    b.sq[r * 8 + f] = pieceFromChar(c);
                    f++;
                }
            }
        }
        if (parts.length > 1) {
            b.sideToMove = "b".equals(parts[1]) ? BLACK : WHITE;
        }
        if (parts.length > 2) {
            String cast = parts[2];
            if (cast.indexOf('K') >= 0) b.castling |= CASTLE_WK;
            if (cast.indexOf('Q') >= 0) b.castling |= CASTLE_WQ;
            if (cast.indexOf('k') >= 0) b.castling |= CASTLE_BK;
            if (cast.indexOf('q') >= 0) b.castling |= CASTLE_BQ;
        }
        if (parts.length > 3 && !"-".equals(parts[3]) && parts[3].length() >= 2) {
            b.enPassantSquare = parseSquare(parts[3]);
        }
        if (parts.length > 4) {
            try { b.halfmoveClock = Integer.parseInt(parts[4]); } catch (NumberFormatException ignored) { }
        }
        if (parts.length > 5) {
            try { b.fullmoveNumber = Integer.parseInt(parts[5]); } catch (NumberFormatException ignored) { }
        }
        return b;
    }

    public static Board startPosition() {
        return fromFEN("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1");
    }

    public String toFEN() {
        StringBuilder sb = new StringBuilder();
        for (int r = 0; r < 8; r++) {
            int empty = 0;
            for (int f = 0; f < 8; f++) {
                int p = sq[r * 8 + f];
                if (p == EMPTY) {
                    empty++;
                } else {
                    if (empty > 0) { sb.append(empty); empty = 0; }
                    sb.append(charFromPiece(p));
                }
            }
            if (empty > 0) sb.append(empty);
            if (r < 7) sb.append('/');
        }
        sb.append(sideToMove == WHITE ? " w " : " b ");
        StringBuilder cast = new StringBuilder();
        if ((castling & CASTLE_WK) != 0) cast.append('K');
        if ((castling & CASTLE_WQ) != 0) cast.append('Q');
        if ((castling & CASTLE_BK) != 0) cast.append('k');
        if ((castling & CASTLE_BQ) != 0) cast.append('q');
        sb.append(cast.length() == 0 ? "-" : cast.toString());
        sb.append(' ');
        sb.append(enPassantSquare >= 0 ? squareName(enPassantSquare) : "-");
        sb.append(' ').append(halfmoveClock).append(' ').append(fullmoveNumber);
        return sb.toString();
    }

    /** Только расстановка фигур (без стороны хода и т.п.) — для сравнения позиций после хода соперника. */
    public boolean samePlacement(Board other) {
        if (other == null) return false;
        for (int i = 0; i < 64; i++) {
            if (this.sq[i] != other.sq[i]) return false;
        }
        return true;
    }

    public static int pieceFromChar(char c) {
        int type;
        switch (Character.toLowerCase(c)) {
            case 'p': type = PAWN; break;
            case 'n': type = KNIGHT; break;
            case 'b': type = BISHOP; break;
            case 'r': type = ROOK; break;
            case 'q': type = QUEEN; break;
            case 'k': type = KING; break;
            default: return EMPTY;
        }
        return Character.isUpperCase(c) ? type : -type;
    }

    public static char charFromPiece(int piece) {
        char c;
        switch (Math.abs(piece)) {
            case PAWN: c = 'p'; break;
            case KNIGHT: c = 'n'; break;
            case BISHOP: c = 'b'; break;
            case ROOK: c = 'r'; break;
            case QUEEN: c = 'q'; break;
            case KING: c = 'k'; break;
            default: return '?';
        }
        return piece > 0 ? Character.toUpperCase(c) : c;
    }

    // ------------------------------------------------------------- координаты

    public static int fileOf(int square) { return square % 8; }
    public static int rankFromTopOf(int square) { return square / 8; }
    /** 1..8 (8 — верх доски при белых внизу). */
    public static int rankNumberOf(int square) { return 8 - (square / 8); }

    public static String squareName(int square) {
        if (square < 0 || square > 63) return "?";
        return "" + (char) ('a' + fileOf(square)) + (char) ('0' + rankNumberOf(square));
    }

    public static int parseSquare(String name) {
        if (name == null || name.length() < 2) return -1;
        int f = name.charAt(0) - 'a';
        int rank = name.charAt(1) - '1';
        if (f < 0 || f > 7 || rank < 0 || rank > 7) return -1;
        int rankFromTop = 7 - rank;
        return rankFromTop * 8 + f;
    }

    public int kingSquare(int color) {
        int target = color * KING;
        for (int i = 0; i < 64; i++) {
            if (sq[i] == target) return i;
        }
        return -1;
    }

    public boolean inCheck(int color) {
        int k = kingSquare(color);
        return k >= 0 && isAttacked(k, -color);
    }

    // --------------------------------------------------------------- атака

    public boolean isAttacked(int square, int byColor) {
        int f = fileOf(square);
        int r = rankFromTopOf(square);

        // Пешки: белая пешка бьёт вверх (rankFromTop уменьшается), чёрная — вниз.
        int pawnRank = (byColor == WHITE) ? r + 1 : r - 1;
        if (pawnRank >= 0 && pawnRank <= 7) {
            for (int df = -1; df <= 1; df += 2) {
                int pf = f + df;
                if (pf >= 0 && pf <= 7 && sq[pawnRank * 8 + pf] == byColor * PAWN) {
                    return true;
                }
            }
        }

        // Конь
        int[][] knightMoves = {{1, 2}, {2, 1}, {2, -1}, {1, -2}, {-1, -2}, {-2, -1}, {-2, 1}, {-1, 2}};
        for (int[] d : knightMoves) {
            int nf = f + d[0], nr = r + d[1];
            if (nf >= 0 && nf <= 7 && nr >= 0 && nr <= 7 && sq[nr * 8 + nf] == byColor * KNIGHT) {
                return true;
            }
        }

        // Король
        for (int df = -1; df <= 1; df++) {
            for (int dr = -1; dr <= 1; dr++) {
                if (df == 0 && dr == 0) continue;
                int nf = f + df, nr = r + dr;
                if (nf >= 0 && nf <= 7 && nr >= 0 && nr <= 7 && sq[nr * 8 + nf] == byColor * KING) {
                    return true;
                }
            }
        }

        // Скользящие: ладья/ферзь по прямым, слон/ферзь по диагоналям
        int[][] straight = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        int[][] diagonal = {{1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
        for (int[] d : straight) {
            if (rayAttacked(f, r, d[0], d[1], byColor, ROOK)) return true;
        }
        for (int[] d : diagonal) {
            if (rayAttacked(f, r, d[0], d[1], byColor, BISHOP)) return true;
        }
        return false;
    }

    private boolean rayAttacked(int f, int r, int df, int dr, int byColor, int sliderType) {
        int nf = f + df, nr = r + dr;
        while (nf >= 0 && nf <= 7 && nr >= 0 && nr <= 7) {
            int p = sq[nr * 8 + nf];
            if (p != EMPTY) {
                return p == byColor * sliderType || p == byColor * QUEEN;
            }
            nf += df;
            nr += dr;
        }
        return false;
    }

    // ------------------------------------------------------ генерация ходов

    /** Все легальные ходы стороны {@code color}. */
    public List<Move> legalMoves(int color) {
        List<Move> pseudo = pseudoMoves(color, false);
        List<Move> legal = new ArrayList<>(pseudo.size());
        for (Move m : pseudo) {
            Board next = applyCopy(m);
            int king = next.kingSquare(color);
            if (king >= 0 && !next.isAttacked(king, -color)) {
                legal.add(m);
            }
        }
        return legal;
    }

    public List<Move> legalMoves() {
        return legalMoves(this.sideToMove);
    }

    /** Псевдо-легальные ходы (могут оставлять короля под шахом, кроме рокировки «насквозь»). */
    public List<Move> pseudoMoves(int color, boolean capturesOnly) {
        List<Move> moves = new ArrayList<>();
        for (int s = 0; s < 64; s++) {
            int p = sq[s];
            if (p == EMPTY || Integer.signum(p) != color) continue;
            int type = Math.abs(p);
            int f = fileOf(s);
            int r = rankFromTopOf(s);
            switch (type) {
                case PAWN:
                    genPawnMoves(moves, s, f, r, color, capturesOnly);
                    break;
                case KNIGHT:
                    genStepMoves(moves, s, f, r, color,
                            new int[][]{{1, 2}, {2, 1}, {2, -1}, {1, -2}, {-1, -2}, {-2, -1}, {-2, 1}, {-1, 2}},
                            capturesOnly);
                    break;
                case KING:
                    genStepMoves(moves, s, f, r, color,
                            new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}},
                            capturesOnly);
                    genCastling(moves, s, color, capturesOnly);
                    break;
                case BISHOP:
                    genSlideMoves(moves, s, f, r, color,
                            new int[][]{{1, 1}, {1, -1}, {-1, 1}, {-1, -1}}, capturesOnly);
                    break;
                case ROOK:
                    genSlideMoves(moves, s, f, r, color,
                            new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}, capturesOnly);
                    break;
                case QUEEN:
                    genSlideMoves(moves, s, f, r, color,
                            new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}},
                            capturesOnly);
                    break;
                default:
                    break;
            }
        }
        return moves;
    }

    private void genPawnMoves(List<Move> moves, int s, int f, int r, int color, boolean capturesOnly) {
        int dir = (color == WHITE) ? -1 : 1;              // по rankFromTop
        int startRankFromTop = (color == WHITE) ? 6 : 1;
        int promoRankFromTop = (color == WHITE) ? 0 : 7;
        int r1 = r + dir;

        // Взятия (включая на проходе и превращения со взятием)
        for (int df = -1; df <= 1; df += 2) {
            int nf = f + df;
            if (nf < 0 || nf > 7 || r1 < 0 || r1 > 7) continue;
            int to = r1 * 8 + nf;
            int target = sq[to];
            if (target != EMPTY && Integer.signum(target) != color) {
                addPawnMove(moves, s, to, color, r1 == promoRankFromTop, target, false);
            } else if (to == enPassantSquare && target == EMPTY) {
                addPawnMove(moves, s, to, color, false, EMPTY, true);
            }
        }

        if (capturesOnly) return;

        // Ход вперёд
        if (r1 >= 0 && r1 <= 7) {
            int to = r1 * 8 + f;
            if (sq[to] == EMPTY) {
                addPawnMove(moves, s, to, color, r1 == promoRankFromTop, EMPTY, false);
                // Двойной ход с начальной позиции
                int r2 = r + 2 * dir;
                if (r == startRankFromTop && sq[r2 * 8 + f] == EMPTY) {
                    moves.add(new Move(s, r2 * 8 + f, 0, EMPTY, false, false));
                }
            }
        }
    }

    private void addPawnMove(List<Move> moves, int from, int to, int color,
                             boolean promotion, int captured, boolean enPassant) {
        if (promotion) {
            moves.add(new Move(from, to, QUEEN, captured, enPassant, false));
            moves.add(new Move(from, to, ROOK, captured, enPassant, false));
            moves.add(new Move(from, to, BISHOP, captured, enPassant, false));
            moves.add(new Move(from, to, KNIGHT, captured, enPassant, false));
        } else {
            moves.add(new Move(from, to, 0, captured, enPassant, false));
        }
    }

    private void genStepMoves(List<Move> moves, int s, int f, int r, int color,
                              int[][] offsets, boolean capturesOnly) {
        for (int[] d : offsets) {
            int nf = f + d[0], nr = r + d[1];
            if (nf < 0 || nf > 7 || nr < 0 || nr > 7) continue;
            int to = nr * 8 + nf;
            int target = sq[to];
            if (target == EMPTY) {
                if (!capturesOnly) moves.add(new Move(s, to, 0, EMPTY, false, false));
            } else if (Integer.signum(target) != color) {
                moves.add(new Move(s, to, 0, target, false, false));
            }
        }
    }

    private void genSlideMoves(List<Move> moves, int s, int f, int r, int color,
                               int[][] dirs, boolean capturesOnly) {
        for (int[] d : dirs) {
            int nf = f + d[0], nr = r + d[1];
            while (nf >= 0 && nf <= 7 && nr >= 0 && nr <= 7) {
                int to = nr * 8 + nf;
                int target = sq[to];
                if (target == EMPTY) {
                    if (!capturesOnly) moves.add(new Move(s, to, 0, EMPTY, false, false));
                } else {
                    if (Integer.signum(target) != color) {
                        moves.add(new Move(s, to, 0, target, false, false));
                    }
                    break;
                }
                nf += d[0];
                nr += d[1];
            }
        }
    }

    private void genCastling(List<Move> moves, int kingSq, int color, boolean capturesOnly) {
        if (capturesOnly) return;
        int homeRank = (color == WHITE) ? 7 : 0; // rankFromTop домашней горизонтали
        int homeSq = homeRank * 8 + 4;           // клетка e1/e8
        if (kingSq != homeSq) return;
        int enemy = -color;
        if (isAttacked(homeSq, enemy)) return;

        int kingSide = (color == WHITE) ? CASTLE_WK : CASTLE_BK;
        int queenSide = (color == WHITE) ? CASTLE_WQ : CASTLE_BQ;

        if ((castling & kingSide) != 0) {
            int fSq = homeRank * 8 + 5;
            int gSq = homeRank * 8 + 6;
            int hSq = homeRank * 8 + 7;
            if (sq[fSq] == EMPTY && sq[gSq] == EMPTY && sq[hSq] == color * ROOK
                    && !isAttacked(fSq, enemy) && !isAttacked(gSq, enemy)) {
                moves.add(new Move(kingSq, gSq, 0, EMPTY, false, true));
            }
        }
        if ((castling & queenSide) != 0) {
            int dSq = homeRank * 8 + 3;
            int cSq = homeRank * 8 + 2;
            int bSq = homeRank * 8 + 1;
            int aSq = homeRank * 8 + 0;
            if (sq[dSq] == EMPTY && sq[cSq] == EMPTY && sq[bSq] == EMPTY && sq[aSq] == color * ROOK
                    && !isAttacked(dSq, enemy) && !isAttacked(cSq, enemy)) {
                moves.add(new Move(kingSq, cSq, 0, EMPTY, false, true));
            }
        }
    }

    // ------------------------------------------------------------ применение

    /** Применяет ход и возвращает НОВУЮ доску; эта доска не изменяется. */
    public Board applyCopy(Move m) {
        Board b = copy();
        int piece = b.sq[m.from];
        int type = Math.abs(piece);
        int color = Integer.signum(piece);
        boolean isCapture = b.sq[m.to] != EMPTY || m.enPassant;

        // Взятие на проходе: пешка соперника на (toFile, fromRank)
        if (m.enPassant) {
            int capturedPawnSq = rankFromTopOf(m.from) * 8 + fileOf(m.to);
            b.sq[capturedPawnSq] = EMPTY;
        }

        b.sq[m.to] = piece;
        b.sq[m.from] = EMPTY;

        if (m.promotion != 0) {
            b.sq[m.to] = color * m.promotion;
        }

        // Рокировка: двигаем ладью
        if (type == KING && Math.abs(fileOf(m.to) - fileOf(m.from)) == 2) {
            int rank = rankFromTopOf(m.from);
            if (fileOf(m.to) == 6) {          // короткая
                b.sq[rank * 8 + 5] = b.sq[rank * 8 + 7];
                b.sq[rank * 8 + 7] = EMPTY;
            } else {                          // длинная
                b.sq[rank * 8 + 3] = b.sq[rank * 8 + 0];
                b.sq[rank * 8 + 0] = EMPTY;
            }
        }

        // Права на рокировку
        if (type == KING) {
            if (color == WHITE) b.castling &= ~(CASTLE_WK | CASTLE_WQ);
            else b.castling &= ~(CASTLE_BK | CASTLE_BQ);
        }
        // Ладья ушла или была взята на исходной клетке
        if (m.from == 63 || m.to == 63) b.castling &= ~CASTLE_WK; // h1
        if (m.from == 56 || m.to == 56) b.castling &= ~CASTLE_WQ; // a1
        if (m.from == 7 || m.to == 7) b.castling &= ~CASTLE_BK;   // h8
        if (m.from == 0 || m.to == 0) b.castling &= ~CASTLE_BQ;   // a8

        // Поле взятия на проходе
        b.enPassantSquare = -1;
        if (type == PAWN && Math.abs(rankFromTopOf(m.to) - rankFromTopOf(m.from)) == 2) {
            int midRank = (rankFromTopOf(m.from) + rankFromTopOf(m.to)) / 2;
            b.enPassantSquare = midRank * 8 + fileOf(m.from);
        }

        b.halfmoveClock = (type == PAWN || isCapture) ? 0 : b.halfmoveClock + 1;
        if (color == BLACK) b.fullmoveNumber++;
        b.sideToMove = -color;
        return b;
    }

    /** Находит легальный ход по UCI-строке вида "e2e4" / "e7e8q" для стороны color. */
    public Move findLegalMove(int color, int from, int to, int promotion) {
        for (Move m : legalMoves(color)) {
            if (m.from == from && m.to == to && m.promotion == promotion) return m;
        }
        return null;
    }

    // ------------------------------------------------------------------- SAN

    /** SAN-нотация хода в этой позиции. {@code legal} — легальные ходы стороны, владеющей фигурой. */
    public String toSAN(Move m, List<Move> legal) {
        int piece = sq[m.from];
        int type = Math.abs(piece);
        int color = Integer.signum(piece);
        StringBuilder sb = new StringBuilder();

        boolean isCastle = (type == KING && Math.abs(fileOf(m.to) - fileOf(m.from)) == 2);
        if (isCastle) {
            sb.append(fileOf(m.to) > fileOf(m.from) ? "O-O" : "O-O-O");
        } else if (type == PAWN) {
            boolean capture = sq[m.to] != EMPTY || m.enPassant;
            if (capture) {
                sb.append((char) ('a' + fileOf(m.from))).append('x');
            }
            sb.append(squareName(m.to));
            if (m.promotion != 0) {
                sb.append('=').append(Character.toUpperCase(charFromPiece(color * m.promotion)));
            }
        } else {
            sb.append(Character.toUpperCase(charFromPiece(piece)));
            // Дезамбигуация: другие фигуры того же типа, которые тоже могут пойти на m.to
            boolean sameFile = false;
            boolean sameRank = false;
            boolean anyOther = false;
            for (Move other : legal) {
                if (other.from == m.from || other.to != m.to) continue;
                if (Math.abs(sq[other.from]) != type) continue;
                anyOther = true;
                if (fileOf(other.from) == fileOf(m.from)) sameFile = true;
                if (rankFromTopOf(other.from) == rankFromTopOf(m.from)) sameRank = true;
            }
            if (anyOther) {
                if (!sameFile) {
                    sb.append((char) ('a' + fileOf(m.from)));
                } else if (!sameRank) {
                    sb.append((char) ('0' + rankNumberOf(m.from)));
                } else {
                    sb.append(squareName(m.from));
                }
            }
            if (sq[m.to] != EMPTY) sb.append('x');
            sb.append(squareName(m.to));
        }

        // Шах / мат
        Board next = applyCopy(m);
        int opponent = -color;
        if (next.inCheck(opponent)) {
            sb.append(next.legalMoves(opponent).isEmpty() ? '#' : '+');
        }
        return sb.toString();
    }

    public static char unicodeGlyph(int piece) {
        switch (piece) {
            case KING: return '♔';
            case QUEEN: return '♕';
            case ROOK: return '♖';
            case BISHOP: return '♗';
            case KNIGHT: return '♘';
            case PAWN: return '♙';
            case -KING: return '♚';
            case -QUEEN: return '♛';
            case -ROOK: return '♜';
            case -BISHOP: return '♝';
            case -KNIGHT: return '♞';
            case -PAWN: return '♟';
            default: return ' ';
        }
    }
}
