package tictactoe.common;

/** Thrown when a received line does not follow the protocol. */
public class ProtocolException extends Exception {
    public ProtocolException(String message) {
        super(message);
    }
}
