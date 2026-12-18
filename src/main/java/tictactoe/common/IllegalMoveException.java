package tictactoe.common;

/** Thrown by Board when a move breaks the rules. */
public class IllegalMoveException extends Exception {
    public IllegalMoveException(String message) {
        super(message);
    }
}
