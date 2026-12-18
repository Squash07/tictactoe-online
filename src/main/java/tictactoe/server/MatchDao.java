package tictactoe.server;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import tictactoe.common.Protocol;

/**
 * Data access for the matches table. Saving a match and updating both
 * players' statistics happens in one transaction, so the leaderboard and
 * the history can never disagree.
 */
public class MatchDao {

    private final Database db;

    public MatchDao(Database db) {
        this.db = db;
    }

    /**
     * Saves a finished match.
     *
     * @param winnerName username of the winner, or null for a draw
     */
    public void recordMatch(String playerX, String playerO, String winnerName, String endReason, String board) {
        synchronized (db) {
            Connection c = db.connection();
            try {
                c.setAutoCommit(false);
                int xId = idOf(c, playerX);
                int oId = idOf(c, playerO);
                Integer winnerId = winnerName == null ? null : (winnerName.equals(playerX) ? xId : oId);
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO matches(player_x, player_o, winner, end_reason, board, played_at) VALUES (?,?,?,?,?,?)")) {
                    ps.setInt(1, xId);
                    ps.setInt(2, oId);
                    if (winnerId == null) {
                        ps.setNull(3, java.sql.Types.INTEGER);
                    } else {
                        ps.setInt(3, winnerId);
                    }
                    ps.setString(4, endReason);
                    ps.setString(5, board);
                    ps.setString(6, LocalDateTime.now().format(UserDao.TS));
                    ps.executeUpdate();
                }
                if (winnerId == null) {
                    addStat(c, xId, "draws");
                    addStat(c, oId, "draws");
                } else {
                    addStat(c, winnerId, "wins");
                    addStat(c, winnerId == xId ? oId : xId, "losses");
                }
                c.commit();
            } catch (SQLException e) {
                try {
                    c.rollback();
                } catch (SQLException ignored) {
                    // the original error is more useful
                }
                throw new DataAccessException("record match failed", e);
            } finally {
                try {
                    c.setAutoCommit(true);
                } catch (SQLException ignored) {
                    // nothing more to do
                }
            }
        }
    }

    private static int idOf(Connection c, String username) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT id FROM users WHERE username = ?")) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new SQLException("unknown user " + username);
                }
                return rs.getInt(1);
            }
        }
    }

    private static void addStat(Connection c, int userId, String column) throws SQLException {
        // column is one of three fixed names chosen in this class, never user input
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE users SET " + column + " = " + column + " + 1 WHERE id = ?")) {
            ps.setInt(1, userId);
            ps.executeUpdate();
        }
    }

    /** Last matches of a user, newest first. */
    public List<MatchRecord> history(String username, int limit) {
        synchronized (db) {
            try (PreparedStatement ps = db.connection().prepareStatement(
                    "SELECT m.played_at, ux.username, uo.username, uw.username, m.end_reason "
                    + "FROM matches m "
                    + "JOIN users ux ON ux.id = m.player_x "
                    + "JOIN users uo ON uo.id = m.player_o "
                    + "LEFT JOIN users uw ON uw.id = m.winner "
                    + "WHERE ux.username = ? OR uo.username = ? "
                    + "ORDER BY m.id DESC LIMIT ?")) {
                ps.setString(1, username);
                ps.setString(2, username);
                ps.setInt(3, limit);
                List<MatchRecord> list = new ArrayList<>();
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String x = rs.getString(2);
                        String o = rs.getString(3);
                        String w = rs.getString(4);
                        String opponent = x.equalsIgnoreCase(username) ? o : x;
                        String result;
                        if (w == null) {
                            result = Protocol.RESULT_DRAW;
                        } else if (w.equalsIgnoreCase(username)) {
                            result = Protocol.RESULT_WIN;
                        } else {
                            result = Protocol.RESULT_LOSE;
                        }
                        list.add(new MatchRecord(rs.getString(1), opponent, result, rs.getString(5)));
                    }
                }
                return list;
            } catch (SQLException e) {
                throw new DataAccessException("history failed", e);
            }
        }
    }

    public int countMatches() {
        synchronized (db) {
            try (PreparedStatement ps = db.connection().prepareStatement("SELECT COUNT(*) FROM matches");
                 ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            } catch (SQLException e) {
                throw new DataAccessException("count failed", e);
            }
        }
    }
}
