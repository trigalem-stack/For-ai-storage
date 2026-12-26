package ru.maiaoverlay.chess.chess;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * Локальный шахматный движок: негахмас с альфа-бета отсечением, квисценс-поиск,
 * упорядочивание ходов (MVV-LVA) и позиционная оценка (материал + процедурные
 * позиционные таблицы + структура). Уровни Maia задают глубину и «человечность»
 * выбора хода (см. {@link MaiaLevels}).
 *
 * Оценка всегда возвращается с точки зрения стороны, чей ход ожидается в корне.
 */
public class ChessEngine {

    private static final int MATE_SCORE = 100000;
    private static final int INF = 1000000;

    private static final int VAL_PAWN = 100;
    private static final int VAL_KNIGHT = 320;
    private static final int VAL_BISHOP = 330;
    private static final int VAL_ROOK = 500;
    private static final int VAL_QUEEN = 975;
    private static final int VAL_KING = 20000;

    private long nodes;
    private long deadlineMs;
    private boolean aborted;
    private static final long MAX_NODES = 450000L;

    // ------------------------------------------------------------ результат

    public static class ScoredMove {
        public final Move move;
        public final int scoreCp;      // с точки зрения ходящей стороны
        public final String san;

        ScoredMove(Move move, int scoreCp, String san) {
            this.move = move;
            this.scoreCp = scoreCp;
            this.san = san;
        }
    }

    public static class AnalysisResult {
        public Move bestMove;
        public String bestSan;
        public String bestUci;
        public int scoreCp;
        public boolean checkmate;
        public boolean stalemate;
        /** Если мат: во сколько ходов (для ходящей стороны). Иначе 0. */
        public int mateInMoves;
        public List<String> lineSan = new ArrayList<>();
        public List<ScoredMove> topMoves = new ArrayList<>();
        public MaiaLevels.Level level;

        public String scoreText() {
            if (checkmate) return "мат";
            if (stalemate) return "пат";
            if (mateInMoves > 0) return "мат в " + mateInMoves;
            return (scoreCp >= 0 ? "+" : "") + (scoreCp / 100.0) + " (оценка за ходящего)";
        }
    }

    // -------------------------------------------------------------- оценка

    private static int pieceValue(int type) {
        switch (type) {
            case PAWN: return VAL_PAWN;
            case KNIGHT: return VAL_KNIGHT;
            case BISHOP: return VAL_BISHOP;
            case ROOK: return VAL_ROOK;
            case QUEEN: return VAL_QUEEN;
            case KING: return VAL_KING;
            default: return 0;
        }
    }

    private static final int PAWN = Board.PAWN;
    private static final int KNIGHT = Board.KNIGHT;
    private static final int BISHOP = Board.BISHOP;
    private static final int ROOK = Board.ROOK;
    private static final int QUEEN = Board.QUEEN;
    private static final int KING = Board.KING;

    private static int pstBonus(int signedPiece, int square, int whiteBishops, int blackBishops) {
        int type = Math.abs(signedPiece);
        int color = Integer.signum(signedPiece);
        int f = Board.fileOf(square);                 // 0..7 (a..h)
        int rankNum = Board.rankNumberOf(square);     // 1..8 от белых
        int relRank = (color > 0) ? rankNum : (9 - rankNum); // 1 = своя первая горизонталь
        int centerFileBonus = (f == 3 || f == 4) ? 8 : (f == 2 || f == 5) ? 4 : 0;

        switch (type) {
            case PAWN: {
                int adv;
                switch (relRank) {
                    case 2: adv = 0; break;
                    case 3: adv = 5; break;
                    case 4: adv = 12; break;
                    case 5: adv = 24; break;
                    case 6: adv = 40; break;
                    case 7: adv = 68; break;
                    default: adv = 0; break;
                }
                return adv + centerFileBonus;
            }
            case KNIGHT: {
                double centerDist = Math.abs(f - 3.5) + Math.abs((relRank - 1) - 3.5);
                return (int) ((7.0 - centerDist) * 5.0) + centerFileBonus / 2;
            }
            case BISHOP: {
                double centerDist = Math.abs(f - 3.5) + Math.abs((relRank - 1) - 3.5);
                int pair = (color > 0 ? whiteBishops >= 2 : blackBishops >= 2) ? 18 : 0;
                return (int) ((7.0 - centerDist) * 2.0) + pair;
            }
            case ROOK: {
                int bonus = 0;
                if (relRank == 7) bonus += 22;       // седьмая горизонталь
                if (f == 3 || f == 4) bonus += 6;    // полуоткрытая центральная вертикаль
                return bonus;
            }
            case QUEEN:
                return centerFileBonus / 2;
            case KING: {
                int bonus = 0;
                bonus += (f == 0 || f == 7) ? 14 : (f == 1 || f == 6) ? 8 : -6;
                if (relRank == 1) bonus += 16;       // остался на домашней горизонтали
                if (relRank > 3) bonus -= (relRank - 3) * 12; // слишком далеко выдвинулся
                return bonus;
            }
            default:
                return 0;
        }
    }

    /** Оценка с точки зрения белых (положительно — лучше у белых). */
    public static int evaluateWhite(Board b) {
        int score = 0;
        int whiteBishops = 0;
        int blackBishops = 0;
        for (int i = 0; i < 64; i++) {
            int p = b.sq[i];
            if (p > 0 && Math.abs(p) == BISHOP) whiteBishops++;
            if (p < 0 && Math.abs(p) == BISHOP) blackBishops++;
        }
        for (int i = 0; i < 64; i++) {
            int p = b.sq[i];
            if (p == Board.EMPTY) continue;
            int value = pieceValue(Math.abs(p)) + pstBonus(p, i, whiteBishops, blackBishops);
            score += (p > 0) ? value : -value;
        }
        return score;
    }

    // ------------------------------------------------------------ поиск

    private static int moveOrderScore(Move m, Board b) {
        int score = 0;
        if (m.isCapture()) {
            int victim = pieceValue(Math.abs(m.captured == Board.EMPTY && m.enPassant ? PAWN : m.captured));
            int attacker = pieceValue(Math.abs(b.sq[m.from]));
            score += 10000 + victim * 10 - attacker / 100;
        }
        if (m.promotion != 0) score += 9000 + pieceValue(m.promotion);
        if (m.castling) score += 300;
        return score;
    }

    private void orderMoves(List<Move> moves, final Board b) {
        Collections.sort(moves, new Comparator<Move>() {
            @Override
            public int compare(Move a, Move c) {
                return Integer.compare(moveOrderScore(c, b), moveOrderScore(a, b));
            }
        });
    }

    private int negamax(Board b, int depth, int alpha, int beta, int ply, int qDepth) {
        if (aborted) return 0;
        nodes++;
        if ((nodes & 1023) == 0) {
            if (nodes > MAX_NODES || System.currentTimeMillis() > deadlineMs) {
                aborted = true;
                return 0;
            }
        }
        int color = b.sideToMove;
        if (depth <= 0) {
            if (qDepth > 0) return quiescence(b, alpha, beta, qDepth);
            return color * evaluateWhite(b);
        }
        List<Move> moves = b.legalMoves(color);
        if (moves.isEmpty()) {
            if (b.inCheck(color)) return -MATE_SCORE + ply;
            return 0; // пат
        }
        orderMoves(moves, b);
        int best = -INF;
        for (Move m : moves) {
            int score = -negamax(b.applyCopy(m), depth - 1, -beta, -alpha, ply + 1, qDepth);
            if (aborted) return 0;
            if (score > best) best = score;
            if (best > alpha) alpha = best;
            if (alpha >= beta) break;
        }
        return best;
    }

    private int quiescence(Board b, int alpha, int beta, int qDepth) {
        if (aborted) return 0;
        nodes++;
        if ((nodes & 1023) == 0) {
            if (nodes > MAX_NODES || System.currentTimeMillis() > deadlineMs) {
                aborted = true;
                return 0;
            }
        }
        int color = b.sideToMove;
        int standPat = color * evaluateWhite(b);
        if (standPat >= beta) return standPat;
        if (standPat > alpha) alpha = standPat;
        if (qDepth <= 0) return alpha;

        List<Move> captures = new ArrayList<>();
        for (Move m : b.pseudoMoves(color, true)) {
            // проверяем легальность хода (не оставляем короля под шахом)
            Board next = b.applyCopy(m);
            int king = next.kingSquare(color);
            if (king >= 0 && !next.isAttacked(king, -color)) captures.add(m);
        }
        orderMoves(captures, b);
        for (Move m : captures) {
            int score = -quiescence(b.applyCopy(m), -beta, -alpha, qDepth - 1);
            if (aborted) return 0;
            if (score >= beta) return score;
            if (score > alpha) alpha = score;
        }
        return alpha;
    }

    /** Лучший ход на заданной глубине без «человеческих ошибок» (для линии продолжения). */
    private Move bestMovePure(Board b, int depth, int qDepth) {
        List<Move> moves = b.legalMoves(b.sideToMove);
        if (moves.isEmpty()) return null;
        orderMoves(moves, b);
        Move bestMove = moves.get(0);
        int bestScore = -INF;
        int alpha = -INF;
        for (Move m : moves) {
            int score = -negamax(b.applyCopy(m), depth - 1, -INF, -alpha, 1, qDepth);
            if (aborted) break;
            if (score > bestScore) {
                bestScore = score;
                bestMove = m;
            }
            if (score > alpha) alpha = score;
        }
        return bestMove;
    }

    // ------------------------------------------------------------- корень

    public AnalysisResult analyze(Board board, MaiaLevels.Level level) {
        AnalysisResult result = new AnalysisResult();
        result.level = level;
        Board root = board.copy();
        int color = root.sideToMove;
        List<Move> legal = root.legalMoves(color);

        if (legal.isEmpty()) {
            if (root.inCheck(color)) {
                result.checkmate = true;
            } else {
                result.stalemate = true;
            }
            result.scoreCp = root.inCheck(color) ? -MATE_SCORE : 0;
            return result;
        }

        nodes = 0;
        aborted = false;
        deadlineMs = System.currentTimeMillis() + Math.max(120, level.timeLimitMs);

        List<ScoredMove> scored = new ArrayList<>();
        // Сначала оцениваем ходы в порядке эвристики (взятия раньше) — при таймауте
        // у нас уже будут оценки самых перспективных ходов.
        List<Move> ordered = new ArrayList<>(legal);
        orderMoves(ordered, root);
        for (Move m : ordered) {
            // Точная оценка каждого корневого хода (без оконного отсечения),
            // чтобы пул кандидатов у низких уровней Maia был честным.
            int score = -negamax(root.applyCopy(m), level.searchDepth - 1, -INF, INF, 1,
                    level.quiescenceDepth);
            if (aborted) break;
            scored.add(new ScoredMove(m, score, root.toSAN(m, legal)));
        }
        if (scored.isEmpty()) {
            // Таймаут на самом первом ходу — откатываемся к эвристически лучшему.
            Move m = ordered.get(0);
            ScoredMove sm = new ScoredMove(m, evaluateWhite(root.applyCopy(m)) * color, root.toSAN(m, legal));
            scored.add(sm);
        }

        Collections.sort(scored, new Comparator<ScoredMove>() {
            @Override
            public int compare(ScoredMove a, ScoredMove b) {
                return Integer.compare(b.scoreCp, a.scoreCp);
            }
        });

        result.topMoves = new ArrayList<>(scored.subList(0, Math.min(3, scored.size())));

        // Стабильный для позиции seed: один и тот же FEN+уровень => один и тот же ход,
        // стрелка не «прыгает» при повторных сканированиях.
        long seed = (root.toFEN().hashCode() & 0xffffffffL) * 2654435761L ^ (level.rating * 40503L);
        Random rng = new Random(seed);

        ScoredMove chosen = scored.get(0);
        boolean blunder = level.candidatePool > 1 && rng.nextDouble() < level.blunderChance;
        if (blunder) {
            int pool = Math.min(level.candidatePool, scored.size());
            double sum = 0;
            double[] weights = new double[pool];
            int bestInPool = scored.get(0).scoreCp;
            for (int i = 0; i < pool; i++) {
                double w = Math.exp(-(bestInPool - scored.get(i).scoreCp) / Math.max(1.0, level.temperatureCp));
                weights[i] = w;
                sum += w;
            }
            double pick = rng.nextDouble() * sum;
            double acc = 0;
            for (int i = 0; i < pool; i++) {
                acc += weights[i];
                if (pick <= acc) {
                    chosen = scored.get(i);
                    break;
                }
            }
        }

        result.bestMove = chosen.move;
        result.bestSan = chosen.san;
        result.bestUci = chosen.move.toUci();
        result.scoreCp = chosen.scoreCp;
        if (chosen.scoreCp > MATE_SCORE - 1000) {
            int plyToMate = MATE_SCORE - Math.abs(chosen.scoreCp);
            result.mateInMoves = (plyToMate + 1) / 2;
        }

        // Линия продолжения: жадно идём лучшим ходом на мелкой глубине.
        result.lineSan.add(chosen.san);
        Board lineBoard = root.applyCopy(chosen.move);
        for (int i = 0; i < 5; i++) {
            aborted = false;
            deadlineMs = System.currentTimeMillis() + 400;
            nodes = 0;
            List<Move> lineLegal = lineBoard.legalMoves(lineBoard.sideToMove);
            if (lineLegal.isEmpty()) break;
            Move next = bestMovePure(lineBoard, 2, 3);
            if (next == null) break;
            result.lineSan.add(lineBoard.toSAN(next, lineLegal));
            lineBoard = lineBoard.applyCopy(next);
        }
        return result;
    }

    public AnalysisResult analyzeFen(String fen, MaiaLevels.Level level) {
        return analyze(Board.fromFEN(fen), level);
    }
}
