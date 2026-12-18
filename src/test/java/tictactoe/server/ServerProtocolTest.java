package tictactoe.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tictactoe.common.Message;

/**
 * Server tests written by the client owner (Shine) with a stub client:
 * the client side uses these server functions, so it designs their tests.
 */
class ServerProtocolTest {

    private GameServer server;
    private int port;

    @BeforeEach
    void start() throws Exception {
        server = new GameServer(new ServerConfig().port(0).dbPath(":memory:"));
        server.start();
        port = server.getPort();
    }

    @AfterEach
    void stop() {
        server.stop();
    }

    /** Starts a game: a invites b, b accepts. Returns after both got GAME_START. */
    private void startGame(StubClient a, String aName, StubClient b, String bName) throws Exception {
        a.send("INVITE", bName);
        assertEquals(aName, b.waitFor("INVITED").arg(0));
        a.waitFor("INVITE_SENT");
        b.send("ACCEPT", aName);
        Message ga = a.waitFor("GAME_START");
        Message gb = b.waitFor("GAME_START");
        assertEquals(bName, ga.arg(1));
        assertEquals("X", ga.arg(2));
        assertEquals("O", gb.arg(2));
        a.waitFor("BOARD");
        b.waitFor("BOARD");
    }

    @Test
    void helloThenRegisterAndLogin() throws Exception {
        try (StubClient c = new StubClient(port)) {
            assertEquals("1.0", c.waitFor("HELLO").arg(0));
            c.send("REGISTER", "alice", "pw1234");
            assertEquals("REGISTER_OK", c.next().getCommand());
            c.send("REGISTER", "alice", "pw1234");
            assertEquals("REGISTER_FAIL", c.next().getCommand());
            c.send("LOGIN", "alice", "wrong");
            assertEquals("LOGIN_FAIL", c.next().getCommand());
            c.send("LOGIN", "alice", "pw1234");
            Message ok = c.waitFor("LOGIN_OK");
            assertEquals(List.of("alice", "0", "0", "0"), ok.getArgs());
            assertEquals(List.of("alice:LOBBY"), c.waitFor("USERS").getArgs());
        }
    }

    @Test
    void invalidRegistrationIsRefused() throws Exception {
        try (StubClient c = new StubClient(port)) {
            c.send("REGISTER", "a", "pw1234");
            assertEquals("REGISTER_FAIL", c.waitFor("REGISTER_FAIL").getCommand());
            c.send("REGISTER", "good_name", "x");
            assertEquals("REGISTER_FAIL", c.waitFor("REGISTER_FAIL").getCommand());
        }
    }

    @Test
    void sameAccountCannotLoginTwice() throws Exception {
        try (StubClient a = new StubClient(port).login("alice"); StubClient b = new StubClient(port)) {
            b.send("LOGIN", "alice", "pw1234");
            Message m = b.waitFor("LOGIN_FAIL");
            assertTrue(m.arg(0).contains("already logged in"));
            b.send("LOGIN", "ALICE", "pw1234");
            assertEquals("LOGIN_FAIL", b.waitFor("LOGIN_FAIL").getCommand());
        }
    }

    @Test
    void commandsBeforeLoginAreRejected() throws Exception {
        try (StubClient c = new StubClient(port)) {
            c.send("CHAT", "hi");
            assertTrue(c.waitFor("ERROR").arg(0).contains("log in first"));
        }
    }

    @Test
    void onlineListUpdatesForEveryone() throws Exception {
        try (StubClient a = new StubClient(port).login("alice")) {
            try (StubClient b = new StubClient(port).login("bob")) {
                Message u = a.waitFor("USERS");
                while (u.argCount() < 2) {
                    u = a.waitFor("USERS");
                }
                assertEquals(List.of("alice:LOBBY", "bob:LOBBY"), u.getArgs());
                b.send("LOGOUT");
                assertEquals("BYE", b.waitFor("BYE").getCommand());
            }
            Message u = a.waitFor("USERS");
            while (u.argCount() != 1) {
                u = a.waitFor("USERS");
            }
            assertEquals(List.of("alice:LOBBY"), u.getArgs());
        }
    }

    @Test
    void lobbyChatReachesEveryoneWithEscaping() throws Exception {
        try (StubClient a = new StubClient(port).login("alice"); StubClient b = new StubClient(port).login("bob")) {
            String text = "hello | world \\ ok";
            a.send("CHAT", text);
            Message mb = b.waitFor("CHAT_MSG");
            assertEquals("alice", mb.arg(0));
            assertEquals(text, mb.arg(1));
            assertEquals(text, a.waitFor("CHAT_MSG").arg(1));
        }
    }

    @Test
    void inviteDeclineAndInvalidInvites() throws Exception {
        try (StubClient a = new StubClient(port).login("alice"); StubClient b = new StubClient(port).login("bob")) {
            a.send("INVITE", "alice");
            assertTrue(a.waitFor("INVITE_FAIL").arg(0).contains("yourself"));
            a.send("INVITE", "nobody");
            assertTrue(a.waitFor("INVITE_FAIL").arg(0).contains("not online"));
            a.send("INVITE", "bob");
            b.waitFor("INVITED");
            b.send("DECLINE", "alice");
            assertEquals("bob", a.waitFor("INVITE_DECLINED").arg(0));
            b.send("ACCEPT", "alice");   // invitation is gone now
            assertEquals("INVITE_FAIL", b.waitFor("INVITE_FAIL").getCommand());
        }
    }

    @Test
    void fullGameWithServerSideValidation() throws Exception {
        try (StubClient a = new StubClient(port).login("alice"); StubClient b = new StubClient(port).login("bob")) {
            startGame(a, "alice", b, "bob");
            // O tries to move first: wrong turn
            b.send("MOVE", "0");
            assertEquals("not your turn", b.waitFor("MOVE_FAIL").arg(0));
            a.send("MOVE", "0");
            assertEquals("X........", a.waitFor("BOARD").arg(0));
            assertEquals("O", b.waitFor("BOARD").arg(1));
            b.send("MOVE", "0");
            assertEquals("cell already taken", b.waitFor("MOVE_FAIL").arg(0));
            b.send("MOVE", "9");
            assertEquals("cell out of range", b.waitFor("MOVE_FAIL").arg(0));
            b.send("MOVE", "x");
            assertEquals("ERROR", b.waitFor("ERROR").getCommand());
            int[] rest = {3, 1, 4, 2};   // O, X, O, X -> X wins top row
            for (int i = 0; i < rest.length; i++) {
                (i % 2 == 0 ? b : a).send("MOVE", String.valueOf(rest[i]));
                a.waitFor("BOARD");
                b.waitFor("BOARD");
            }
            Message ga = a.waitFor("GAME_OVER");
            Message gb = b.waitFor("GAME_OVER");
            assertEquals(List.of("WIN", "LINE", "0,1,2"), ga.getArgs());
            assertEquals(List.of("LOSE", "LINE", "0,1,2"), gb.getArgs());
            a.send("MOVE", "5");
            assertEquals("the game is over", a.waitFor("MOVE_FAIL").arg(0));
        }
    }

    @Test
    void drawThenRematchSwapsMarks() throws Exception {
        try (StubClient a = new StubClient(port).login("alice"); StubClient b = new StubClient(port).login("bob")) {
            startGame(a, "alice", b, "bob");
            int[] moves = {0, 1, 2, 4, 3, 5, 7, 6, 8};
            for (int i = 0; i < moves.length; i++) {
                (i % 2 == 0 ? a : b).send("MOVE", String.valueOf(moves[i]));
                a.waitFor("BOARD");
                b.waitFor("BOARD");
            }
            assertEquals("DRAW", a.waitFor("GAME_OVER").arg(0));
            assertEquals("FULL", b.waitFor("GAME_OVER").arg(1));
            a.send("REMATCH", "YES");
            assertEquals("alice", b.waitFor("REMATCH_REQ").arg(0));
            b.send("REMATCH", "YES");
            assertEquals("O", a.waitFor("GAME_START").arg(2));
            assertEquals("X", b.waitFor("GAME_START").arg(2));
        }
    }

    @Test
    void rematchRefusedClosesRoom() throws Exception {
        try (StubClient a = new StubClient(port).login("alice"); StubClient b = new StubClient(port).login("bob")) {
            startGame(a, "alice", b, "bob");
            a.send("REMATCH", "YES");
            assertTrue(a.waitFor("ERROR").arg(0).contains("still running"));
            a.send("LEAVE_ROOM");   // leaving a running game = loss
            assertEquals(List.of("WIN", "LEFT", "-"), b.waitFor("GAME_OVER").getArgs());
            b.waitFor("ROOM_CLOSED");
            a.waitFor("ROOM_CLOSED");
            b.send("MOVE", "0");
            assertTrue(b.waitFor("ERROR").arg(0).contains("not in a game"));
        }
    }

    @Test
    void roomChatOnlyGoesToTheRoom() throws Exception {
        try (StubClient a = new StubClient(port).login("alice");
             StubClient b = new StubClient(port).login("bob");
             StubClient c = new StubClient(port).login("carol")) {
            startGame(a, "alice", b, "bob");
            a.send("ROOM_CHAT", "good luck");
            assertEquals(List.of("alice", "good luck"), b.waitFor("ROOM_CHAT_MSG").getArgs());
            c.send("CHAT", "marker");
            c.waitFor("CHAT_MSG");
            assertFalse(c.getSeen().stream().anyMatch(m -> m.getCommand().equals("ROOM_CHAT_MSG")));
            c.send("INVITE", "alice");
            assertTrue(c.waitFor("INVITE_FAIL").arg(0).contains("already playing"));
        }
    }

    @Test
    void leaderboardAndHistoryComeFromDatabase() throws Exception {
        try (StubClient a = new StubClient(port).login("alice"); StubClient b = new StubClient(port).login("bob")) {
            startGame(a, "alice", b, "bob");
            for (int cell : new int[] {0, 3, 1, 4, 2}) {
                (cell == 3 || cell == 4 ? b : a).send("MOVE", String.valueOf(cell));
                a.waitFor("BOARD");
                b.waitFor("BOARD");
            }
            a.waitFor("GAME_OVER");
            a.send("GET_LEADERBOARD");
            Message lb = a.waitFor("LEADERBOARD");
            assertEquals("alice:1:0:0", lb.arg(0));
            assertEquals("bob:0:1:0", lb.arg(1));
            b.send("GET_HISTORY");
            String[] h = b.waitFor("HISTORY").arg(0).split(";");
            assertEquals("alice", h[1]);
            assertEquals("LOSE", h[2]);
        }
    }

    @Test
    void unknownAndMalformedMessagesDoNotKillTheConnection() throws Exception {
        try (StubClient a = new StubClient(port).login("alice")) {
            a.sendRaw("HELLO_WORLD|x");
            assertTrue(a.waitFor("ERROR").arg(0).contains("unknown command"));
            a.sendRaw("lowercase");
            assertTrue(a.waitFor("ERROR").arg(0).contains("malformed"));
            a.sendRaw("CHAT|bad\\escape\\");
            a.waitFor("ERROR");
            a.sendRaw("INVITE");
            assertTrue(a.waitFor("ERROR").arg(0).contains("argument"));
            a.send("CHAT", "still alive");
            assertEquals("still alive", a.waitFor("CHAT_MSG").arg(1));
        }
    }
}
