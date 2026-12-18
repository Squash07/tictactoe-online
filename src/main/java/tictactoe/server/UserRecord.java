package tictactoe.server;

/** One row of the users table (without the password fields). */
public final class UserRecord {
    private final int id;
    private final String username;
    private final int wins;
    private final int losses;
    private final int draws;

    public UserRecord(int id, String username, int wins, int losses, int draws) {
        this.id = id;
        this.username = username;
        this.wins = wins;
        this.losses = losses;
        this.draws = draws;
    }

    public int getId() { return id; }
    public String getUsername() { return username; }
    public int getWins() { return wins; }
    public int getLosses() { return losses; }
    public int getDraws() { return draws; }

    /** Leaderboard score: 3 points per win, 1 per draw. */
    public int getPoints() {
        return wins * 3 + draws;
    }
}
