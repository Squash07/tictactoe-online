package tictactoe.client;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.ServerSocket;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tictactoe.common.Board;
import tictactoe.common.Mark;

/**
 * Client tests written by the server owner (Fawwas) with a stub server:
 * the server side uses these client functions, so it designs their tests.
 * Covers "server down -> the client should know this".
 */
class ClientWithStubServerTest {

    private StubServer stub;
    private ClientSession session;
    private final BlockingQueue<String> events = new LinkedBlockingQueue<>();

    @BeforeEach
    void setUp() throws Exception {
        stub = new StubServer();
        session = new ClientSession();
        session.setSilenceTimeoutMs(1000);
        session.addListener(new SessionListener() {
            @Override public void onConnectionLost(String r) { events.add("LOST:" + r); }
            @Override public void onLoginResult(boolean ok, String m) { events.add("LOGIN:" + ok + ":" + m); }
            @Override public void onRegisterResult(boolean ok, String m) { events.add("REGISTER:" + ok); }
            @Override public void onUsersChanged(List<OnlineUser> u) { events.add("USERS:" + u.size()); }
            @Override public void onLobbyChat(String f, String t) { events.add("CHAT:" + f + ":" + t); }
            @Override public void onInvited(String f) { events.add("INVITED:" + f); }
            @Override public void onGameStart(String o, Mark m) { events.add("START:" + o + ":" + m); }
            @Override public void onBoardChanged(Board b, boolean my) { events.add("BOARD:" + b.encode() + ":" + my); }
            @Override public void onGameOver(String r, String why, int[] l) { events.add("OVER:" + r + ":" + why); }
            @Override public void onRoomClosed(String r) { events.add("CLOSED:" + r); }
            @Override public void onLeaderboard(List<String[]> rows) { events.add("LB:" + rows.size()); }
            @Override public void onError(String r) { events.add("ERROR:" + r); }
        });
    }

    @AfterEach
    void tearDown() throws Exception {
        stub.close();
    }

    private String event() throws InterruptedException {
        return events.poll(3, TimeUnit.SECONDS);
    }

    private void connect() throws Exception {
        session.connect("localhost", stub.getPort());
        stub.accept();
        stub.sendLine("HELLO|1.0");
    }

    @Test
    void connectToClosedPortGivesClearError() throws Exception {
        int freePort;
        try (ServerSocket s = new ServerSocket(0)) {
            freePort = s.getLocalPort();
        }
        IOException e = assertThrows(IOException.class, () -> session.connect("localhost", freePort));
        assertTrue(e.getMessage().contains("Is the server running?"), e.getMessage());
        assertFalse(session.isConnected());
    }

    @Test
    void unknownHostGivesClearError() {
        IOException e = assertThrows(IOException.class, () -> session.connect("no-such-host.invalid", 5555));
        assertTrue(e.getMessage().startsWith("Unknown host") || e.getMessage().contains("Cannot connect"), e.getMessage());
    }

    @Test
    void loginSendsCorrectLineAndParsesAnswer() throws Exception {
        connect();
        session.login("alice", "p|w");
        assertEquals("LOGIN|alice|p\\pw", stub.expect("LOGIN"));
        stub.sendLine("LOGIN_OK|alice|3|1|2");
        assertEquals("LOGIN:true:W 3 / L 1 / D 2", event());
        assertEquals(ClientSession.State.LOBBY, session.getState());
        stub.sendLine("USERS|alice:LOBBY|bob:PLAYING");
        assertEquals("USERS:2", event());
        assertTrue(session.getOnlineUsers().get(1).isPlaying());
    }

    @Test
    void clientAnswersPing() throws Exception {
        connect();
        stub.sendLine("PING");
        assertEquals("PONG", stub.expect("PONG"));
    }

    @Test
    void gameMessagesUpdateState() throws Exception {
        connect();
        stub.sendLine("LOGIN_OK|alice|0|0|0");
        event();
        stub.sendLine("GAME_START|1|bob|X");
        assertEquals("START:bob:X", event());
        stub.sendLine("BOARD|.........|X");
        assertEquals("BOARD:.........:true", event());
        assertTrue(session.move(4));
        assertEquals("MOVE|4", stub.expect("MOVE"));
        assertFalse(session.move(5), "second click before the server answers is ignored");
        stub.sendLine("BOARD|....X....|O");
        assertEquals("BOARD:....X....:false", event());
        assertFalse(session.move(0), "not my turn");
        stub.sendLine("BOARD|O...X....|X");
        event();
        assertFalse(session.move(0), "cell taken");
        stub.sendLine("GAME_OVER|WIN|LINE|2,4,6");
        assertEquals("OVER:WIN:LINE", event());
        assertTrue(session.isGameOver());
        assertEquals("W 1 / L 0 / D 0", session.getStatsText());
        stub.sendLine("ROOM_CLOSED|bob left the room");
        assertEquals("CLOSED:bob left the room", event());
        assertEquals(ClientSession.State.LOBBY, session.getState());
    }

    @Test
    void winningLineIsParsed() {
        assertArrayEquals(new int[] {2, 4, 6}, ClientSession.parseLine("2,4,6"));
        assertEquals(null, ClientSession.parseLine("-"));
    }

    @Test
    void serverClosingSocketIsDetectedImmediately() throws Exception {
        connect();
        stub.sendLine("LOGIN_OK|alice|0|0|0");
        event();
        long t0 = System.currentTimeMillis();
        stub.dropClient();
        String e = event();
        long dt = System.currentTimeMillis() - t0;
        assertNotNull(e);
        assertTrue(e.startsWith("LOST:"), e);
        assertTrue(dt < 1000, "detected after " + dt + " ms");
        assertFalse(session.isConnected());
    }

    @Test
    void silentServerIsDetectedByTimeout() throws Exception {
        connect();
        long t0 = System.currentTimeMillis();
        String e = events.poll(5, TimeUnit.SECONDS);   // stub sends nothing, not even PING
        long dt = System.currentTimeMillis() - t0;
        assertNotNull(e);
        assertTrue(e.contains("not responding"), e);
        assertTrue(dt >= 800 && dt < 3000, "detected after " + dt + " ms");
    }

    @Test
    void lostConnectionDuringGameSaysGameWasInterrupted() throws Exception {
        connect();
        stub.sendLine("LOGIN_OK|alice|0|0|0");
        stub.sendLine("GAME_START|1|bob|O");
        event();
        event();
        stub.dropClient();
        String e = events.poll(3, TimeUnit.SECONDS);
        while (e != null && !e.startsWith("LOST")) {
            e = events.poll(3, TimeUnit.SECONDS);
        }
        assertNotNull(e);
        assertTrue(e.contains("game was interrupted"), e);
    }

    @Test
    void byeReasonIsShown() throws Exception {
        connect();
        stub.sendLine("BYE|server shutting down");
        assertEquals("LOST:Server: server shutting down", event());
    }

    @Test
    void malformedOrUnknownServerMessagesAreIgnored() throws Exception {
        connect();
        stub.sendLine("this is not a protocol line");
        stub.sendLine("SOMETHING_NEW|x");
        stub.sendLine("LOGIN_OK");                  // missing arguments
        stub.sendLine("CHAT_MSG|bob|still works");
        assertEquals("CHAT:bob:still works", event());
        assertTrue(session.isConnected());
    }

    @Test
    void sendAfterDisconnectReturnsFalseWithoutException() throws Exception {
        connect();
        stub.dropClient();
        event();
        session.chat("hello");
        assertFalse(session.send(new tictactoe.common.Message("CHAT", "x")));
    }

    @Test
    void reconnectAfterServerCameBack() throws Exception {
        connect();
        stub.dropClient();
        assertTrue(event().startsWith("LOST"));
        session.connect("localhost", stub.getPort());   // the "Reconnect" button does this
        stub.accept();
        assertTrue(session.isConnected());
        session.login("alice", "pw1234");
        assertEquals("LOGIN|alice|pw1234", stub.expect("LOGIN"));
    }

    @Test
    void logoutDoesNotReportConnectionLost() throws Exception {
        connect();
        stub.sendLine("LOGIN_OK|alice|0|0|0");
        event();
        session.logout();
        assertEquals("LOGOUT", stub.expect("LOGOUT"));
        assertEquals(null, events.poll(500, TimeUnit.MILLISECONDS));
    }
}
