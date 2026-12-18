package tictactoe.server;

/** Unchecked wrapper for database errors, so callers can log and continue. */
public class DataAccessException extends RuntimeException {
    public DataAccessException(String message, Throwable cause) {
        super(message, cause);
    }
}
