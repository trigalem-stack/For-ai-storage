package ru.maiaoverlay.chess;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import ru.maiaoverlay.chess.chess.Board;
import ru.maiaoverlay.chess.chess.ChessEngine;
import ru.maiaoverlay.chess.chess.MaiaLevels;
import ru.maiaoverlay.chess.chess.Move;

import java.util.List;

public class ChessEngineTest {

    private static long perft(Board b, int depth) {
        if (depth == 0) return 1;
        long nodes = 0;
        for (Move m : b.legalMoves(b.sideToMove)) {
            nodes += perft(b.applyCopy(m), depth - 1);
        }
        return nodes;
    }

    private static Move findMove(Board b, String fromTo) {
        int from = Board.parseSquare(fromTo.substring(0, 2));
        int to = Board.parseSquare(fromTo.substring(2, 4));
        int promo = fromTo.length() > 4 ? Math.abs(Board.pieceFromChar(fromTo.charAt(4))) : 0;
        for (Move m : b.legalMoves(b.sideToMove)) {
            if (m.from == from && m.to == to && m.promotion == promo) return m;
        }
        return null;
    }

    @Test
    public void startPositionHas20LegalMoves() {
        Board b = Board.startPosition();
        assertEquals(20, b.legalMoves(Board.WHITE).size());
        assertEquals("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1", b.toFEN());
    }

    @Test
    public void perftCountsAreCorrect() {
        Board start = Board.startPosition();
        assertEquals(20, perft(start, 1));
        assertEquals(400, perft(start, 2));
        assertEquals(8902, perft(start, 3));

        Board kiwipete = Board.fromFEN(
                "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1");
        assertEquals(48, perft(kiwipete, 1));
        assertEquals(2039, perft(kiwipete, 2));

        // Каноническая позиция 3 (Chess Programming Wiki): на g2 БЕЛАЯ пешка (P), не чёрная.
        Board tactical = Board.fromFEN("8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1");
        assertEquals(14, perft(tactical, 1));
        assertEquals(191, perft(tactical, 2));
        assertEquals(2812, perft(tactical, 3));
    }

    @Test
    public void fenRoundTrip() {
        String fen = "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1";
        assertEquals(fen, Board.fromFEN(fen).toFEN());
    }

    @Test
    public void enPassantCaptureIsLegalAndRemovesPawn() {
        Board b = Board.fromFEN("rnbqkbnr/ppp1pppp/p7/3pP3/8/8/PPPP1PPP/RNBQKBNR w KQkq d6 0 3");
        Move m = findMove(b, "e5d6");
        assertNotNull(m);
        assertTrue(m.enPassant);
        Board next = b.applyCopy(m);
        assertEquals(Board.PAWN, next.sq[Board.parseSquare("d6")]);
        assertEquals(Board.EMPTY, next.sq[Board.parseSquare("d5")]);
        assertEquals(Board.EMPTY, next.sq[Board.parseSquare("e5")]);
    }

    @Test
    public void enPassantPinIsIllegal() {
        // bxc6 e.p. открывает горизонталь a5–h5: белый пешка b5 и чёрная c5 уходят с 5-й горизонтали,
        // король a5 окажется под шахом ладьи h5.
        Board b = Board.fromFEN("8/8/8/KPp4r/8/8/8/4k3 w - c6 0 1");
        assertEquals(null, findMove(b, "b5c6"));
    }

    @Test
    public void castlingRules() {
        Board b = Board.fromFEN("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1");
        Move oo = findMove(b, "e1g1");
        Move ooo = findMove(b, "e1c1");
        assertNotNull(oo);
        assertNotNull(ooo);
        assertEquals("O-O", symSan(b, oo));
        assertEquals("O-O-O", symSan(b, ooo));
        Board after = b.applyCopy(oo);
        assertEquals(Board.KING, after.sq[Board.parseSquare("g1")]);
        assertEquals(Board.ROOK, after.sq[Board.parseSquare("f1")]);

        // Ладья f8 атакует f1 — короткая рокировка через битую клетку запрещена, длинная разрешена.
        Board b2 = Board.fromFEN("5r2/8/8/8/8/8/8/R3K2R w KQ - 0 1");
        assertEquals(null, findMove(b2, "e1g1"));
        assertNotNull(findMove(b2, "e1c1"));
    }

    private static String symSan(Board b, Move m) {
        return b.toSAN(m, b.legalMoves(b.sideToMove));
    }

    @Test
    public void promotionMovesExist() {
        Board b = Board.fromFEN("8/P7/8/8/8/8/k6K/8 w - - 0 1");
        Move promo = findMove(b, "a7a8q");
        assertNotNull(promo);
        assertEquals(Board.QUEEN, promo.promotion);
        Board next = b.applyCopy(promo);
        assertEquals(Board.QUEEN, next.sq[Board.parseSquare("a8")]);
    }

    @Test
    public void stalemateDetected() {
        Board b = Board.fromFEN("7k/5Q2/6K1/8/8/8/8/8 b - - 0 1");
        assertFalse(b.inCheck(Board.BLACK));
        assertTrue(b.legalMoves(Board.BLACK).isEmpty());
    }

    @Test
    public void engineFindsMateInOneFoolsMate() {
        ChessEngine engine = new ChessEngine();
        Board b = Board.fromFEN("rnbqkbnr/pppp1ppp/8/4p3/6P1/5P2/PPPPP2P/RNBQKBNR b KQkq g3 0 2");
        ChessEngine.AnalysisResult r = engine.analyze(b, MaiaLevels.byRating(1500));
        assertNotNull(r.bestMove);
        assertEquals("Qh4#", r.bestSan);
        assertTrue(r.mateInMoves >= 1);
    }

    @Test
    public void engineFindsScholarsMate() {
        ChessEngine engine = new ChessEngine();
        Board b = Board.fromFEN("r1bqkb1r/pppp1ppp/2n2n2/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR w KQkq - 4 4");
        ChessEngine.AnalysisResult r = engine.analyze(b, MaiaLevels.byRating(1600));
        assertNotNull(r.bestMove);
        assertEquals("Qxf7#", r.bestSan);
        assertEquals(Board.parseSquare("h5"), r.bestMove.from);
        assertEquals(Board.parseSquare("f7"), r.bestMove.to);
    }

    @Test
    public void engineCapturesHangingQueen() {
        ChessEngine engine = new ChessEngine();
        Board b = Board.fromFEN("4k3/8/8/3q4/4P3/8/8/4K3 w - - 0 1");
        ChessEngine.AnalysisResult r = engine.analyze(b, MaiaLevels.byRating(1500));
        assertNotNull(r.bestMove);
        assertEquals("exd5", r.bestSan);
    }

    @Test
    public void sanNotationBasics() {
        Board b = Board.startPosition();
        Move e4 = findMove(b, "e2e4");
        assertNotNull(e4);
        assertEquals("e4", symSan(b, e4));
        Board b2 = b.applyCopy(e4);
        Move nf6expect = null;
        // после 1.e4 чёрные могут Nf6
        b2 = Board.fromFEN("rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3 0 1");
        Move nf6 = findMove(b2, "g8f6");
        assertNotNull(nf6);
        assertEquals("Nf6", symSan(b2, nf6));
        assertEquals(null, nf6expect);
    }

    @Test
    public void maiaLevelsAreMonotonic() {
        assertEquals(9, MaiaLevels.ALL.length);
        for (int i = 0; i < MaiaLevels.ALL.length; i++) {
            assertEquals(1100 + i * 100, MaiaLevels.ALL[i].rating);
            if (i > 0) {
                assertTrue(MaiaLevels.ALL[i].searchDepth >= MaiaLevels.ALL[i - 1].searchDepth);
                assertTrue(MaiaLevels.ALL[i].blunderChance <= MaiaLevels.ALL[i - 1].blunderChance);
            }
        }
        assertEquals(1500, MaiaLevels.byRating(1520).rating);
        assertEquals("maia-1500.pb.gz", MaiaLevels.byRating(1500).weightsFileName());
    }

    @Test
    public void analysisIsDeterministicForSamePositionAndLevel() {
        ChessEngine engine = new ChessEngine();
        Board b = Board.fromFEN("r1bqkb1r/pppp1ppp/2n2n2/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR w KQkq - 4 4");
        ChessEngine.AnalysisResult r1 = engine.analyze(b, MaiaLevels.byRating(1300));
        ChessEngine.AnalysisResult r2 = engine.analyze(b, MaiaLevels.byRating(1300));
        assertEquals(r1.bestUci, r2.bestUci);
    }
}
