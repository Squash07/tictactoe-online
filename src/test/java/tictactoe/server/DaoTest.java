package tictactoe.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Tests of the DB layer (UserDao, MatchDao) against a real SQLite database. */
class DaoTest {

    private Database db;
    private UserDao users;
    private MatchDao matches;

    @BeforeEach
    void setUp() {
        db = new Database(":memory:");
        users = new UserDao(db);
        matches = new MatchDao(db);
    }

    @AfterEach
    void tearDown() {
        db.close();
    }

    @Test
    void registerAndAuthenticate() {
        assertTrue(users.register("alice", "pw1234"));
        assertNotNull(users.authenticate("alice", "pw1234"));
        assertNull(users.authenticate("alice", "wrong"));
        assertNull(users.authenticate("nobody", "pw1234"));
    }

    @Test
    void duplicateUsernameIsRejectedIgnoringCase() {
        assertTrue(users.register("alice", "pw1234"));
        assertFalse(users.register("alice", "other"));
        assertFalse(users.register("ALICE", "other"));
    }

    @Test
    void sqlInjectionAttemptIsHarmless() {
        assertTrue(users.register("alice", "pw1234"));
        assertNull(users.authenticate("alice' OR '1'='1", "x"));
        assertNull(users.authenticate("alice", "' OR '1'='1"));
        assertEquals(1, users.leaderboard(10).size());
    }

    @Test
    void recordMatchUpdatesStatsAndHistory() {
        users.register("alice", "pw1234");
        users.register("bob", "pw1234");
        matches.recordMatch("alice", "bob", "alice", "LINE", "XXXOO....");
        matches.recordMatch("bob", "alice", null, "FULL", "XOXXOOOXX");
        matches.recordMatch("bob", "alice", "bob", "FORFEIT", "X........");

        UserRecord a = users.find("alice");
        UserRecord b = users.find("bob");
        assertEquals(1, a.getWins());
        assertEquals(1, a.getLosses());
        assertEquals(1, a.getDraws());
        assertEquals(1, b.getWins());
        assertEquals(1, b.getLosses());
        assertEquals(1, b.getDraws());
        assertEquals(3, matches.countMatches());

        List<MatchRecord> h = matches.history("alice", 10);
        assertEquals(3, h.size());
        assertEquals("LOSE", h.get(0).getResult());       // newest first
        assertEquals("FORFEIT", h.get(0).getEndReason());
        assertEquals("DRAW", h.get(1).getResult());
        assertEquals("WIN", h.get(2).getResult());
        assertEquals("bob", h.get(2).getOpponent());
    }

    @Test
    void leaderboardIsSortedByPoints() {
        users.register("alice", "pw1234");
        users.register("bob", "pw1234");
        users.register("carol", "pw1234");
        matches.recordMatch("bob", "alice", "bob", "LINE", ".........");
        matches.recordMatch("bob", "carol", "bob", "LINE", ".........");
        matches.recordMatch("alice", "carol", null, "FULL", ".........");
        List<UserRecord> top = users.leaderboard(10);
        assertEquals("bob", top.get(0).getUsername());
        assertEquals(6, top.get(0).getPoints());
    }

    @Test
    void unknownPlayerInMatchRollsBack() {
        users.register("alice", "pw1234");
        assertThrows(DataAccessException.class,
                () -> matches.recordMatch("alice", "ghost", "alice", "LINE", "........."));
        assertEquals(0, users.find("alice").getWins(), "transaction must be rolled back");
        assertEquals(0, matches.countMatches());
    }

    @Test
    void dataSurvivesRestart(@TempDir Path dir) {
        String file = dir.resolve("t.db").toString();
        Database d1 = new Database(file);
        new UserDao(d1).register("alice", "pw1234");
        d1.close();
        Database d2 = new Database(file);
        assertNotNull(new UserDao(d2).authenticate("alice", "pw1234"));
        d2.close();
        assertTrue(Files.exists(Path.of(file)));
    }

    @Test
    void errorsOnClosedDatabaseBecomeDataAccessException() {
        db.close();
        assertThrows(DataAccessException.class, () -> users.find("alice"));
        assertThrows(DataAccessException.class, () -> users.leaderboard(5));
    }

    @Test
    void unwritableDatabasePathFailsClearly(@TempDir Path dir) {
        String bad = dir.resolve("no/such/folder/x.db").toString();
        assertThrows(DataAccessException.class, () -> new Database(bad));
    }
}
