package tictactoe.common;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Unit tests of the game rules. */
class BoardTest {

    /** Plays the given cells alternately starting with X. */
    private static Board play(int... cells) throws IllegalMoveException {
        Board b = new Board();
        Mark m = Mark.X;
        for (int c : cells) {
            b.play(m, c);
            m = m.opponent();
        }
        return b;
    }

    @Test
    void newBoardIsEmptyAndXStarts() {
        Board b = new Board();
        assertEquals(".........", b.encode());
        assertEquals(Mark.X, b.getTurn());
        assertFalse(b.isOver());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3, 4, 5, 6, 7})
    void everyLineWinsForX(int lineIndex) throws Exception {
        int[] line = Board.LINES[lineIndex];
        Board b = new Board();
        int o = 0;
        for (int i = 0; i < 3; i++) {
            b.play(Mark.X, line[i]);
            if (i < 2) {
                while (contains(line, o) || b.get(o) != Mark.EMPTY) {
                    o++;
                }
                b.play(Mark.O, o);
            }
        }
        assertEquals(Mark.X, b.winner());
        assertArrayEquals(line, b.winningLine());
        assertTrue(b.isOver());
    }

    private static boolean contains(int[] a, int v) {
        for (int x : a) {
            if (x == v) {
                return true;
            }
        }
        return false;
    }

    @Test
    void oCanWinOnColumn() throws Exception {
        Board b = play(0, 1, 3, 4, 8, 7);   // O: 1,4,7
        assertEquals(Mark.O, b.winner());
    }

    @Test
    void fullBoardWithoutLineIsDraw() throws Exception {
        // X O X / X O O / O X X
        Board b = play(0, 1, 2, 4, 3, 5, 7, 6, 8);
        assertTrue(b.isFull());
        assertTrue(b.isDraw());
        assertEquals(Mark.EMPTY, b.winner());
        assertNull(b.winningLine());
    }

    @Test
    void winOnLastMoveIsNotDraw() throws Exception {
        // X O X / O X O / O X X : X completes the diagonal with the 9th move
        Board b = play(0, 1, 2, 3, 7, 5, 4, 6, 8);
        assertTrue(b.isFull());
        assertEquals(Mark.X, b.winner());
        assertFalse(b.isDraw());
    }

    @Test
    void wrongTurnIsRejected() {
        Board b = new Board();
        IllegalMoveException e = assertThrows(IllegalMoveException.class, () -> b.play(Mark.O, 0));
        assertEquals("not your turn", e.getMessage());
    }

    @Test
    void takenCellIsRejected() throws Exception {
        Board b = play(4);
        assertThrows(IllegalMoveException.class, () -> b.play(Mark.O, 4));
        assertEquals(Mark.O, b.getTurn(), "a rejected move does not change the turn");
    }

    @Test
    void outOfRangeIsRejected() {
        Board b = new Board();
        assertThrows(IllegalMoveException.class, () -> b.play(Mark.X, -1));
        assertThrows(IllegalMoveException.class, () -> b.play(Mark.X, 9));
    }

    @Test
    void noMovesAfterGameOver() throws Exception {
        Board b = play(0, 3, 1, 4, 2);   // X wins on top row
        assertThrows(IllegalMoveException.class, () -> b.play(Mark.O, 5));
    }

    @Test
    void encodeDecodeRoundTrip() throws Exception {
        Board b = play(0, 4, 8);
        Board c = Board.decode(b.encode(), Mark.O);
        assertEquals(b.encode(), c.encode());
        assertEquals(3, c.getMoveCount());
        assertThrows(IllegalArgumentException.class, () -> Board.decode("XO", Mark.X));
        assertThrows(IllegalArgumentException.class, () -> Board.decode("XO?......", Mark.X));
    }
}
