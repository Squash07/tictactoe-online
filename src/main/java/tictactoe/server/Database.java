package tictactoe.server;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.logging.Logger;

/**
 * Owns the single JDBC connection to the SQLite file and creates the schema.
 * SQLite allows one writer at a time, so all DAO calls synchronize on this object.
 */
public class Database implements AutoCloseable {

    private static final Logger LOG = Logger.getLogger(Database.class.getName());

    private final Connection connection;

    /**
     * @param path file name of the database, or ":memory:" for tests
     */
    public Database(String path) {
        try {
            connection = DriverManager.getConnection("jdbc:sqlite:" + path);
            try (Statement st = connection.createStatement()) {
                st.execute("PRAGMA foreign_keys = ON");
                st.execute("PRAGMA busy_timeout = 5000");
                if (!":memory:".equals(path)) {
                    st.execute("PRAGMA journal_mode = WAL");
                }
            }
            createSchema();
            LOG.info("database ready: " + path);
        } catch (SQLException e) {
            throw new DataAccessException("cannot open database " + path + ": " + e.getMessage(), e);
        }
    }

    private void createSchema() throws SQLException {
        try (Statement st = connection.createStatement()) {
            st.execute("CREATE TABLE IF NOT EXISTS users ("
                    + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                    + " username TEXT NOT NULL UNIQUE COLLATE NOCASE,"
                    + " password_hash TEXT NOT NULL,"
                    + " salt TEXT NOT NULL,"
                    + " wins INTEGER NOT NULL DEFAULT 0,"
                    + " losses INTEGER NOT NULL DEFAULT 0,"
                    + " draws INTEGER NOT NULL DEFAULT 0,"
                    + " created_at TEXT NOT NULL)");
            st.execute("CREATE TABLE IF NOT EXISTS matches ("
                    + " id INTEGER PRIMARY KEY AUTOINCREMENT,"
                    + " player_x INTEGER NOT NULL REFERENCES users(id),"
                    + " player_o INTEGER NOT NULL REFERENCES users(id),"
                    + " winner INTEGER REFERENCES users(id),"
                    + " end_reason TEXT NOT NULL,"
                    + " board TEXT NOT NULL,"
                    + " played_at TEXT NOT NULL)");
            st.execute("CREATE INDEX IF NOT EXISTS idx_matches_x ON matches(player_x)");
            st.execute("CREATE INDEX IF NOT EXISTS idx_matches_o ON matches(player_o)");
        }
    }

    Connection connection() {
        return connection;
    }

    @Override
    public synchronized void close() {
        try {
            connection.close();
        } catch (SQLException e) {
            LOG.warning("error closing database: " + e.getMessage());
        }
    }
}
