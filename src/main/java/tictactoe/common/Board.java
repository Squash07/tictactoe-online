package tictactoe.common;

import java.util.Arrays;

/**
 * 3x3 Tic-Tac-Toe board with the game rules. The server owns the real
 * board and is the only side that decides whether a move is legal.
 * The client uses the same class only to draw what the server sent.
 *
 * Cells are numbered 0..8, row by row:
 * <pre>
 *  0 | 1 | 2
 *  3 | 4 | 5
 *  6 | 7 | 8
 * </pre>
 */
public class Board {

    public static final int SIZE = 9;

    static final int[][] LINES = {
        {0, 1, 2}, {3, 4, 5}, {6, 7, 8},   // rows
        {0, 3, 6}, {1, 4, 7}, {2, 5, 8},   // columns
        {0, 4, 8}, {2, 4, 6}               // diagonals
    };

    private final Mark[] cells = new Mark[SIZE];
    private Mark turn = Mark.X;
    private int moveCount;

    public Board() {
        reset();
    }

    public final void reset() {
        Arrays.fill(cells, Mark.EMPTY);
        turn = Mark.X;
        moveCount = 0;
    }

    /**
     * Places the mark of the given player.
     *
     * @throws IllegalMoveException if the game is over, it is not this
     *         player's turn, the cell is out of range or already used
     */
    public void play(Mark player, int cell) throws IllegalMoveException {
        if (player == null || player == Mark.EMPTY) {
            throw new IllegalMoveException("invalid player");
        }
        if (isOver()) {
            throw new IllegalMoveException("game is already over");
        }
        if (player != turn) {
            throw new IllegalMoveException("not your turn");
        }
        if (cell < 0 || cell >= SIZE) {
            throw new IllegalMoveException("cell out of range");
        }
        if (cells[cell] != Mark.EMPTY) {
            throw new IllegalMoveException("cell already taken");
        }
        cells[cell] = player;
        moveCount++;
        if (!isOver()) {
            turn = turn.opponent();
        }
    }

    public Mark get(int cell) {
        return cells[cell];
    }

    public Mark getTurn() {
        return turn;
    }

    public int getMoveCount() {
        return moveCount;
    }

    /** Returns X or O if that player has three in a row, else EMPTY. */
    public Mark winner() {
        int[] line = winningLine();
        return line == null ? Mark.EMPTY : cells[line[0]];
    }

    /** Returns the winning line (three cell indexes) or null. */
    public int[] winningLine() {
        for (int[] l : LINES) {
            Mark m = cells[l[0]];
            if (m != Mark.EMPTY && m == cells[l[1]] && m == cells[l[2]]) {
                return l.clone();
            }
        }
        return null;
    }

    public boolean isFull() {
        return moveCount == SIZE;
    }

    public boolean isDraw() {
        return isFull() && winner() == Mark.EMPTY;
    }

    public boolean isOver() {
        return winner() != Mark.EMPTY || isFull();
    }

    /** Board as 9 characters, e.g. "X.O..X...". */
    public String encode() {
        StringBuilder sb = new StringBuilder(SIZE);
        for (Mark m : cells) {
            sb.append(m.symbol());
        }
        return sb.toString();
    }

    /** Builds a board from the 9-character form (used by the client). */
    public static Board decode(String s, Mark turn) {
        if (s == null || s.length() != SIZE) {
            throw new IllegalArgumentException("board must have 9 cells");
        }
        Board b = new Board();
        int count = 0;
        for (int i = 0; i < SIZE; i++) {
            b.cells[i] = Mark.fromSymbol(s.charAt(i));
            if (b.cells[i] != Mark.EMPTY) {
                count++;
            }
        }
        b.moveCount = count;
        b.turn = turn == null ? Mark.X : turn;
        return b;
    }

    @Override
    public String toString() {
        String s = encode();
        return s.substring(0, 3) + "\n" + s.substring(3, 6) + "\n" + s.substring(6, 9);
    }
}
