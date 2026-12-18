package tictactoe.server;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Data access for the users table. Every query uses PreparedStatement.
 * Contract (document interface for the server code):
 * <ul>
 *   <li>register: false if the name is taken, true if created</li>
 *   <li>authenticate: the user if name and password match, else null</li>
 *   <li>addResult: adds one win, loss or draw</li>
 *   <li>leaderboard: users sorted by points, then wins</li>
 * </ul>
 */
public class UserDao {

    static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final Database db;

    public UserDao(Database db) {
        this.db = db;
    }

    public boolean register(String username, String password) {
        String salt = PasswordHasher.newSalt();
        String hash = PasswordHasher.hash(password, salt);
        synchronized (db) {
            Connection c = db.connection();
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO users(username, password_hash, salt, created_at) VALUES (?,?,?,?)")) {
                ps.setString(1, username);
                ps.setString(2, hash);
                ps.setString(3, salt);
                ps.setString(4, LocalDateTime.now().format(TS));
                ps.executeUpdate();
                return true;
            } catch (SQLException e) {
                if (e.getMessage() != null && e.getMessage().contains("UNIQUE")) {
                    return false;
                }
                throw new DataAccessException("register failed", e);
            }
        }
    }

    public UserRecord authenticate(String username, String password) {
        String hash;
        String salt;
        UserRecord user;
        synchronized (db) {
            try (PreparedStatement ps = db.connection().prepareStatement(
                    "SELECT id, username, password_hash, salt, wins, losses, draws FROM users WHERE username = ?")) {
                ps.setString(1, username);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        return null;
                    }
                    hash = rs.getString("password_hash");
                    salt = rs.getString("salt");
                    user = new UserRecord(rs.getInt("id"), rs.getString("username"),
                            rs.getInt("wins"), rs.getInt("losses"), rs.getInt("draws"));
                }
            } catch (SQLException e) {
                throw new DataAccessException("authenticate failed", e);
            }
        }
        // hashing is slow on purpose, so it is done outside the lock
        return PasswordHasher.verify(password, salt, hash) ? user : null;
    }

    public UserRecord find(String username) {
        synchronized (db) {
            try (PreparedStatement ps = db.connection().prepareStatement(
                    "SELECT id, username, wins, losses, draws FROM users WHERE username = ?")) {
                ps.setString(1, username);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        return null;
                    }
                    return new UserRecord(rs.getInt(1), rs.getString(2), rs.getInt(3), rs.getInt(4), rs.getInt(5));
                }
            } catch (SQLException e) {
                throw new DataAccessException("find user failed", e);
            }
        }
    }

    public List<UserRecord> leaderboard(int limit) {
        synchronized (db) {
            try (PreparedStatement ps = db.connection().prepareStatement(
                    "SELECT id, username, wins, losses, draws FROM users "
                    + "ORDER BY (wins * 3 + draws) DESC, wins DESC, losses ASC, username ASC LIMIT ?")) {
                ps.setInt(1, limit);
                List<UserRecord> list = new ArrayList<>();
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        list.add(new UserRecord(rs.getInt(1), rs.getString(2), rs.getInt(3), rs.getInt(4), rs.getInt(5)));
                    }
                }
                return list;
            } catch (SQLException e) {
                throw new DataAccessException("leaderboard failed", e);
            }
        }
    }
}
