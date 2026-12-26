package ru.maiaoverlay.chess;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.List;
import java.util.Random;

import org.junit.Test;

import ru.maiaoverlay.chess.chess.Board;
import ru.maiaoverlay.chess.chess.ChessEngine;
import ru.maiaoverlay.chess.chess.MaiaLevels;
import ru.maiaoverlay.chess.chess.Move;

/**
 * Жёсткие проверки легальности (v1.2, требование пользователя):
 *  — движок НИКОГДА не предлагает нелегальный ход: ни в случайных партиях,
 *    ни в позициях с рокировкой/взятием на проходе/превращением/шахом;
 *  — в терминальных позициях (мат/пат) хода нет вовсе;
 *  — страховка OverlayService.isLegalMove: ход чужой фигуры, ход из пустой
 *    клетки и псевдо-легальный ход, оставляющий короля под шахом, отклоняются.
 */
public class EngineLegalityTest {

    private static final String START_FEN =
            "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";

    /** Индекс клетки Board по имени: a8=0 … h1=63 (как Board.fileOf/rankFromTopOf). */
    private static int sq(String name) {
        int file = name.charAt(0) - 'a';
        int rankFromTop = 8 - (name.charAt(1) - '0');
        return rankFromTop * 8 + file;
    }

    private static boolean containsMove(List<Move> moves, Move m) {
        for (Move x : moves) {
            if (x.from == m.from && x.to == m.to && x.promotion == m.promotion) return true;
        }
        return false;
    }

    private static void assertBestMoveIsLegal(Board board, int rating) {
        ChessEngine.AnalysisResult result = new ChessEngine().analyze(board, MaiaLevels.byRating(rating));
        List<Move> legal = board.legalMoves(board.sideToMove);
        if (legal.isEmpty()) {
            assertEquals("мат/пат: хода быть не должно", null, result.bestMove);
            return;
        }
        assertNotNull("позиция " + board.toFEN() + ": ход должен быть предложен", result.bestMove);
        Move best = result.bestMove;
        int piece = board.sq[best.from];
        assertTrue("ход " + best.toUci() + " из " + Board.squareName(best.from)
                        + " в позиции " + board.toFEN(),
                piece != Board.EMPTY && Integer.signum(piece) == board.sideToMove);
        assertTrue("нелегальный ход движка: " + best.toUci() + " в позиции " + board.toFEN(),
                containsMove(legal, best));
        assertTrue("OverlayService.isLegalMove отклонил легальный ход " + best.toUci(),
                OverlayService.isLegalMove(board, best));
    }

    @Test
    public void randomPlayoutsAlwaysLegal() {
        Random rnd = new Random(20261226L);
        for (int game = 0; game < 10; game++) {
            Board board = Board.fromFEN(START_FEN);
            for (int ply = 0; ply < 90; ply++) {
                List<Move> legal = board.legalMoves(board.sideToMove);
                if (legal.isEmpty()) break;
                // Быстрый уровень на каждом ходу, поглубже — периодически.
                int rating = (ply % 17 == 0) ? 1500 : 1100;
                assertBestMoveIsLegal(board, rating);
                board = board.applyCopy(legal.get(rnd.nextInt(legal.size())));
            }
        }
    }

    @Test
    public void tacticalPositionsAlwaysLegal() {
        String[] fens = {
                // Рокировки и открытая линия
                "r3k2r/pppppppp/8/8/8/8/PPPPPPPP/R3K2R w KQkq - 0 1",
                "r3k2r/8/8/8/8/8/8/R3K2R b KQkq - 0 1",
                // Взятие на проходе доступно
                "8/8/8/3Pp3/8/8/8/K6k w - e6 0 1",
                // Превращение пешки
                "7k/P7/8/8/8/8/8/K7 w - - 0 1",
                "k7/8/8/8/8/8/p7/7K b - - 0 1",
                // Шах: ход обязан снимать шах
                "rnb1kbnr/pppp1ppp/8/4p3/6Pq/5P2/PPPPP2P/RNBQKBNR w KQkq - 1 3",
                // Миттельшпиль из тестов бота (merida)
                "r1bq1rk1/pp2ppbp/2np1np1/8/3NP3/2N1BP2/PPPQ2PP/R3KB1R w KQ - 5 9",
                // Эндшпиль из тестов бота (alpha)
                "8/5pk1/6p1/8/3K4/8/5PP1/8 b - - 0 40",
        };
        for (String fen : fens) {
            assertBestMoveIsLegal(Board.fromFEN(fen), 1500);
        }
    }

    @Test
    public void checkmateAndStalemateHaveNoMove() {
        Board mate = Board.fromFEN(
                "rnb1kbnr/pppp1ppp/8/4p3/6Pq/5P2/PPPPP2P/RNBQKBNR w KQkq - 1 3");
        ChessEngine.AnalysisResult r1 = new ChessEngine().analyze(mate, MaiaLevels.byRating(1100));
        assertTrue(r1.checkmate);
        assertEquals(null, r1.bestMove);

        Board stale = Board.fromFEN("7k/5Q2/6K1/8/8/8/8/8 b - - 0 1");
        ChessEngine.AnalysisResult r2 = new ChessEngine().analyze(stale, MaiaLevels.byRating(1100));
        assertFalse(r2.checkmate);
        assertEquals(null, r2.bestMove);
    }

    @Test
    public void moveInCheckMustResolveCheck() {
        // Белый король e1 под шахом чёрной ладьи e8 по открытой линии e.
        Board board = Board.fromFEN("4r3/8/8/8/8/8/8/4K2k w - - 0 1");
        assertTrue(board.inCheck(Board.WHITE));
        ChessEngine.AnalysisResult result = new ChessEngine().analyze(board, MaiaLevels.byRating(1500));
        assertNotNull(result.bestMove);
        Board after = board.applyCopy(result.bestMove);
        assertFalse("ход не снял шах: " + result.bestMove.toUci(), after.inCheck(Board.WHITE));
    }

    @Test
    public void guardRejectsIllegalMoves() {
        Board start = Board.fromFEN(START_FEN);
        // Ход из пустой клетки (e3 пуста).
        assertFalse(OverlayService.isLegalMove(start,
                new Move(sq("e3"), sq("e4"), 0, 0, false, false)));
        // Ход чужой (чёрной) фигурой при ходе белых.
        assertFalse(OverlayService.isLegalMove(start,
                new Move(sq("e7"), sq("e5"), 0, 0, false, false)));
        // Псевдо-легальный ход, оставляющий короля под шахом: Kxe-file нельзя уйти ладьёй-«щитом» не с линии... 
        // Здесь: король e1, своя ладья e2 закрывает шах от ладьи e8; уход ладьи открывает линию — нелегально.
        Board pinned = Board.fromFEN("4r3/8/8/8/8/8/4R3/4K2k w - - 0 1");
        assertFalse("уход закрывающей ладьи должен быть отклонён стражем",
                OverlayService.isLegalMove(pinned,
                        new Move(sq("e2"), sq("a2"), 0, 0, false, false)));
        // А легальный ход той же ладьи вдоль линии — разрешён.
        assertTrue(OverlayService.isLegalMove(pinned,
                new Move(sq("e2"), sq("e8"), 0, -Board.ROOK, false, false)));
        // Сами-знаете-что: ход короля на две клетки по диагонали — нелегален.
        assertFalse(OverlayService.isLegalMove(start,
                new Move(sq("e1"), sq("g3"), 0, 0, false, false)));
    }

    private EngineLegalityTest() {
    }
}
