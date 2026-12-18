package tictactoe.common;

/** A mark on the board. EMPTY is written as '.' on the wire. */
public enum Mark {
    X('X'), O('O'), EMPTY('.');

    private final char symbol;

    Mark(char symbol) {
        this.symbol = symbol;
    }

    public char symbol() {
        return symbol;
    }

    public Mark opponent() {
        switch (this) {
            case X: return O;
            case O: return X;
            default: throw new IllegalStateException("EMPTY has no opponent");
        }
    }

    public static Mark fromSymbol(char c) {
        for (Mark m : values()) {
            if (m.symbol == c) {
                return m;
            }
        }
        throw new IllegalArgumentException("unknown mark: " + c);
    }
}
