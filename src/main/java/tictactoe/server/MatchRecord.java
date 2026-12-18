package tictactoe.server;

/** One finished match seen from the point of view of one player. */
public final class MatchRecord {
    private final String playedAt;
    private final String opponent;
    private final String result;     // WIN, LOSE, DRAW
    private final String endReason;  // LINE, FULL, FORFEIT, LEFT

    public MatchRecord(String playedAt, String opponent, String result, String endReason) {
        this.playedAt = playedAt;
        this.opponent = opponent;
        this.result = result;
        this.endReason = endReason;
    }

    public String getPlayedAt() { return playedAt; }
    public String getOpponent() { return opponent; }
    public String getResult() { return result; }
    public String getEndReason() { return endReason; }
}
