package ru.maiaoverlay.chess.vision;

import android.graphics.Bitmap;

import ru.maiaoverlay.chess.chess.Board;
import ru.maiaoverlay.chess.chess.Move;

/**
 * Превращает распознавательные чтения клеток в шахматную позицию (Board/FEN):
 * учитывает ориентацию доски (чья сторона внизу), определяет сторону хода
 * (по изменившейся с прошлого скана фигуре соперника, если возможно),
 * восстанавливает права на рокировку по расстановке короля и ладей.
 *
 * Классификация клеток — готовая CNN-модель OpenCV-Chess-Bot (см. PieceClassifier):
 * если передан CnnRunner, используется он, при ошибке — шаблонный фолбэк.
 * Ориентация и валидация позиции — также по готовому проекту:
 * infer_white_at_bottom (подсчёт по всем фигурам) и жёсткая проверка
 * (ровно один король с каждой стороны, нет пешек на крайних горизонталях).
 *
 * Правило начала партии: если прошлого скана нет и ход не распознан,
 * сторона хода = цвет, стоящий внизу доски.
 */
public final class BoardScanner {

    public static final int SIDE_AUTO = 0;
    public static final int SIDE_WHITE = 1;
    public static final int SIDE_BLACK = 2;

    public static final int ORIENT_AUTO = 0;
    public static final int ORIENT_WHITE_BOTTOM = 1;
    public static final int ORIENT_BLACK_BOTTOM = 2;

    public static class Scan {
        public Board board;
        public String fen;
        public PieceClassifier.Reading[][] readings;
        public boolean whitePerspective;
        public boolean sideAssumed;      // сторону хода не удалось вычислить — она предположена
        public String detectedMoveUci;   // ход, который привёл к этой позиции (если нашёлся)
        public double avgConfidence;
        public int lowConfidenceCells;
        public boolean kingsOk = true;
        public boolean pawnOnBackRank;
        /** Король стороны, НЕ ходящей сейчас, под шахом — позиция недостижима по правилам. */
        public boolean opponentKingInCheck;
        /** Короли стоят на соседних клетках — позиция недостижима по правилам. */
        public boolean kingsAdjacent;
        public boolean usedCnn;
        /** Причина отказа CNN (если раннер был, но упал) — для статуса пользователю. */
        public String cnnError;
        /** Валидация как у готового бота: короли в порядке и нет пешек на крайних горизонталях. */
        public boolean valid = true;
    }

    /**
     * «Белые внизу?» — алгоритм infer_white_at_bottom из OpenCV-Chess-Bot:
     * каждая фигура голосует за свой цвет внизу (±1); ничья — белые внизу.
     */
    public static boolean guessWhitePerspective(PieceClassifier.Reading[][] readings) {
        int score = 0;
        for (int row = 0; row < 8; row++) {
            for (int col = 0; col < 8; col++) {
                int p = readings[row][col].piece;
                if (p == Board.EMPTY) continue;
                boolean bottom = row >= 4;
                if (p > 0) score += bottom ? 1 : -1;
                else score += bottom ? -1 : 1;
            }
        }
        return score >= 0;
    }

    public static Scan scan(Bitmap boardCrop, int pieceStyle, int orientationMode,
                            int sideMode, Board previousBoard) {
        return scan(boardCrop, pieceStyle, orientationMode, sideMode, previousBoard, null);
    }

    public static Scan scan(Bitmap boardCrop, int pieceStyle, int orientationMode,
                            int sideMode, Board previousBoard, PieceClassifier.CnnRunner cnnRunner) {
        int w = boardCrop.getWidth();
        int h = boardCrop.getHeight();
        int[] pixels = new int[w * h];
        boardCrop.getPixels(pixels, 0, w, 0, 0, w, h);
        return scanPixels(pixels, w, h, pieceStyle, orientationMode, sideMode, previousBoard, cnnRunner);
    }

    /** Ядро сканирования по int[] ARGB (тестируется на JVM без Android). */
    public static Scan scanPixels(int[] boardPixels, int boardW, int boardH, int pieceStyle,
                                  int orientationMode, int sideMode, Board previousBoard) {
        return scanPixels(boardPixels, boardW, boardH, pieceStyle, orientationMode, sideMode, previousBoard, null);
    }

    public static Scan scanPixels(int[] boardPixels, int boardW, int boardH, int pieceStyle,
                                  int orientationMode, int sideMode, Board previousBoard,
                                  PieceClassifier.CnnRunner cnnRunner) {
        PieceClassifier.Reading[][] readings;
        boolean usedCnn = false;
        String cnnError = null;
        if (cnnRunner != null) {
            try {
                readings = PieceClassifier.classifyCnn(boardPixels, boardW, boardH, cnnRunner);
                usedCnn = true;
            } catch (Exception e) {
                // CNN упала на этом устройстве — шаблонный фолбэк (v1.1), причину — в статус.
                cnnError = e.getClass().getSimpleName() + ": " + e.getMessage();
                readings = PieceClassifier.classifyGridPixels(boardPixels, boardW, boardH, pieceStyle);
            }
        } else {
            readings = PieceClassifier.classifyGridPixels(boardPixels, boardW, boardH, pieceStyle);
        }

        boolean whitePerspective;
        if (orientationMode == ORIENT_WHITE_BOTTOM) whitePerspective = true;
        else if (orientationMode == ORIENT_BLACK_BOTTOM) whitePerspective = false;
        else whitePerspective = guessWhitePerspective(readings);

        Board board = new Board();
        double confSum = 0;
        int lowConf = 0;
        for (int row = 0; row < 8; row++) {
            for (int col = 0; col < 8; col++) {
                PieceClassifier.Reading r = readings[row][col];
                confSum += r.confidence;
                if (r.piece != Board.EMPTY && r.confidence < 0.55) lowConf++;
                int square;
                if (whitePerspective) {
                    square = row * 8 + col;
                } else {
                    square = (7 - row) * 8 + (7 - col);
                }
                board.sq[square] = r.piece;
            }
        }

        Scan scan = new Scan();
        scan.readings = readings;
        scan.usedCnn = usedCnn;
        scan.cnnError = cnnError;
        scan.whitePerspective = whitePerspective;
        scan.avgConfidence = confSum / 64.0;
        scan.lowConfidenceCells = lowConf;

        // Починка очевидных ошибок распознавания королей: лишний «король» → ферзь.
        scan.kingsOk = repairKings(board, readings, whitePerspective);

        // Валидация готового бота: пешка на крайней горизонтали — позиция сомнительна.
        scan.pawnOnBackRank = false;
        for (int s = 0; s < 8; s++) {
            if (Math.abs(board.sq[s]) == Board.PAWN) scan.pawnOnBackRank = true;
        }
        for (int s = 56; s < 64; s++) {
            if (Math.abs(board.sq[s]) == Board.PAWN) scan.pawnOnBackRank = true;
        }
        // Полная валидация — ниже, когда определена сторона хода.

        // Права на рокировку по домашним клеткам короля/ладей.
        board.castling = inferCastling(board);

        // Сторона хода. Правило начала партии: если ход не восстановлен по прошлому
        // скану, ход принадлежит цвету, стоящему внизу доски.
        board.sideToMove = (whitePerspective ? Board.WHITE : Board.BLACK);
        scan.sideAssumed = true;
        Move detectedMove = findMoveBetween(previousBoard, board);
        if (detectedMove != null) {
            int moverColor = board.sq[detectedMove.to] != Board.EMPTY && detectedMove.promotion == 0
                    ? Integer.signum(board.sq[detectedMove.to])
                    : (detectedMove.promotion != 0
                            ? Integer.signum(board.sq[detectedMove.to])
                            : -board.sideToMove);
            // Цвет ходившего надёжнее брать из предыдущей позиции:
            int prevPiece = previousBoard.sq[detectedMove.from];
            if (prevPiece != Board.EMPTY) moverColor = Integer.signum(prevPiece);
            board.sideToMove = -moverColor;
            scan.sideAssumed = false;
            scan.detectedMoveUci = detectedMove.toUci();
            if (Math.abs(prevPiece) == Board.PAWN
                    && Math.abs(Board.rankFromTopOf(detectedMove.to) - Board.rankFromTopOf(detectedMove.from)) == 2) {
                int midRank = (Board.rankFromTopOf(detectedMove.from) + Board.rankFromTopOf(detectedMove.to)) / 2;
                board.enPassantSquare = midRank * 8 + Board.fileOf(detectedMove.from);
            }
            board.halfmoveClock = previousBoard.halfmoveClock + 1;
            board.fullmoveNumber = previousBoard.fullmoveNumber;
        }
        if (sideMode == SIDE_WHITE) {
            board.sideToMove = Board.WHITE;
            scan.sideAssumed = false;
        } else if (sideMode == SIDE_BLACK) {
            board.sideToMove = Board.BLACK;
            scan.sideAssumed = false;
        }

        // Достижимость позиции: в легальной партии король стороны, которая сейчас
        // НЕ ходит, никогда не находится под шахом (предыдущий ход не мог оставить
        // его под ударом), а короли не стоят рядом. Иначе распознавание/сторона хода
        // ошибочны — стрелку по такой позиции показывать нельзя.
        int wk = board.kingSquare(Board.WHITE);
        int bk = board.kingSquare(Board.BLACK);
        scan.opponentKingInCheck = board.inCheck(-board.sideToMove);
        scan.kingsAdjacent = wk >= 0 && bk >= 0
                && Math.max(Math.abs(Board.fileOf(wk) - Board.fileOf(bk)),
                            Math.abs(Board.rankFromTopOf(wk) - Board.rankFromTopOf(bk))) <= 1;
        scan.valid = scan.kingsOk && !scan.pawnOnBackRank
                && !scan.opponentKingInCheck && !scan.kingsAdjacent;

        scan.board = board;
        scan.fen = board.toFEN();
        return scan;
    }

    /**
     * Если королей одного цвета несколько — оставляем самого уверенного, остальных
     * превращаем в ферзей. Если короля нет — kingsOk=false (позу поправит редактор или FEN).
     */
    private static boolean repairKings(Board board, PieceClassifier.Reading[][] readings, boolean whitePerspective) {
        boolean ok = true;
        for (int color : new int[]{Board.WHITE, Board.BLACK}) {
            int kingCount = 0;
            int bestSquare = -1;
            double bestConf = -1;
            for (int s = 0; s < 64; s++) {
                if (board.sq[s] == color * Board.KING) {
                    kingCount++;
                    int row = Board.rankFromTopOf(s);
                    int col = Board.fileOf(s);
                    int screenRow = whitePerspective ? row : 7 - row;
                    int screenCol = whitePerspective ? col : 7 - col;
                    double conf = readings[screenRow][screenCol].confidence;
                    if (conf > bestConf) {
                        bestConf = conf;
                        bestSquare = s;
                    }
                }
            }
            if (kingCount == 0) {
                ok = false;
            } else if (kingCount > 1) {
                for (int s = 0; s < 64; s++) {
                    if (board.sq[s] == color * Board.KING && s != bestSquare) {
                        board.sq[s] = color * Board.QUEEN;
                    }
                }
            }
        }
        return ok;
    }

    private static int inferCastling(Board b) {
        int castling = 0;
        if (b.sq[60] == Board.KING) {           // e1
            if (b.sq[63] == Board.ROOK) castling |= Board.CASTLE_WK;
            if (b.sq[56] == Board.ROOK) castling |= Board.CASTLE_WQ;
        }
        if (b.sq[4] == -Board.KING) {           // e8
            if (b.sq[7] == -Board.ROOK) castling |= Board.CASTLE_BK;
            if (b.sq[0] == -Board.ROOK) castling |= Board.CASTLE_BQ;
        }
        return castling;
    }

    /**
     * Находит один легальный ход, переводящий previousBoard (по фигурам) в board.
     * Пробуем оба цвета: предыдущий скан мог быть сделан до хода любой стороны.
     */
    public static Move findMoveBetween(Board previousBoard, Board board) {
        if (previousBoard == null || board == null) return null;
        if (previousBoard.samePlacement(board)) return null;
        for (int color : new int[]{Board.WHITE, Board.BLACK}) {
            Board prevAsColorToMove = previousBoard.copy();
            prevAsColorToMove.sideToMove = color;
            for (Move m : prevAsColorToMove.legalMoves(color)) {
                Board next = prevAsColorToMove.applyCopy(m);
                if (next.samePlacement(board)) {
                    return m;
                }
            }
        }
        return null;
    }

    private BoardScanner() {
    }
}
