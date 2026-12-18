package tictactoe.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.BindException;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tictactoe.common.Message;

/**
 * "Client down -> the server should know this" and exception handling,
 * tested with stub clients that crash, go silent or send garbage.
 * The heartbeat is shortened (PING every 200 ms, timeout 1000 ms).
 */
class ServerFaultTest {

    static final int PING_MS = 200;
    static final int TIMEOUT_MS = 1000;

    private GameServer server;
    private int port;

    @BeforeEach
    void start() throws Exception {
        server = new GameServer(new ServerConfig().port(0).dbPath(":memory:")
                .pingIntervalMs(PING_MS).heartbeatTimeoutMs(TIMEOUT_MS));
        server.start();
        port = server.getPort();
    }

    @AfterEach
    void stop() {
        server.stop();
    }

    private static void waitUntil(java.util.function.BooleanSupplier cond, long ms) throws InterruptedException {
        long until = System.currentTimeMillis() + ms;
        while (!cond.getAsBoolean() && System.currentTimeMillis() < until) {
            Thread.sleep(10);
        }
    }

    @Test
    void crashedClientInGameMeansOpponentWinsByForfeit() throws Exception {
        try (StubClient a = new StubClient(port).login("alice"); StubClient b = new StubClient(port).login("bob")) {
            a.send("INVITE", "bob");
            b.waitFor("INVITED");
            b.send("ACCEPT", "alice");
            a.waitFor("GAME_START");
            a.send("MOVE", "4");
            b.waitFor("BOARD");
            b.waitFor("BOARD");
            b.crash();                              // client process dies (TCP reset)
            Message over = a.waitFor("GAME_OVER");
            assertEquals(List.of("WIN", "FORFEIT", "-"), over.getArgs());
            assertTrue(a.waitFor("ROOM_CLOSED").arg(0).contains("bob disconnected"));
            waitUntil(() -> server.getLobby().onlineUsers().size() == 1, 2000);
            assertEquals(List.of("alice"), server.getLobby().onlineUsers());
            assertEquals(0, server.getLobby().activeRoomCount());
            a.send("GET_HISTORY");
            assertTrue(a.waitFor("HISTORY").arg(0).endsWith(";bob;WIN;FORFEIT"));
        }
    }

    @Test
    void silentClientIsDroppedByHeartbeat() throws Exception {
        try (StubClient a = new StubClient(port).login("alice"); StubClient b = new StubClient(port).login("bob")) {
            b.setAnswerPing(false);                 // connection open but client frozen
            long t = b.waitForClose(5000);
            assertTrue(t >= TIMEOUT_MS - 400 && t <= TIMEOUT_MS + 2 * PING_MS + 500,
                    "dropped after " + t + " ms");
            waitUntil(() -> server.getLobby().onlineUsers().size() == 1, 2000);
            assertEquals(List.of("alice"), server.getLobby().onlineUsers());
            String info = a.waitFor("INFO").arg(0);
            while (!info.contains("bob left")) {
                info = a.waitFor("INFO").arg(0);
            }
            assertEquals("bob left", info);
        }
    }

    @Test
    void clientThatAnswersPingStaysConnected() throws Exception {
        try (StubClient a = new StubClient(port).login("alice")) {
            Thread.sleep(3 * TIMEOUT_MS);
            a.send("CHAT", "still here");          // next() answers PING while waiting
            assertEquals("still here", a.waitFor("CHAT_MSG").arg(1));
            assertEquals(List.of("alice"), server.getLobby().onlineUsers());
        }
    }

    @Test
    void crashBeforeLoginIsHandled() throws Exception {
        StubClient c = new StubClient(port);
        c.waitFor("HELLO");
        c.crash();
        waitUntil(() -> server.connectedCount() == 0, 2000);
        assertEquals(0, server.connectedCount());
    }

    @Test
    void tooLongLineClosesConnection() throws Exception {
        try (StubClient c = new StubClient(port)) {
            c.sendRaw("CHAT|" + "x".repeat(5000));
            assertEquals("line too long", c.waitFor("BYE").arg(0));
        }
    }

    @Test
    void floodOfGarbageClosesConnection() throws Exception {
        try (StubClient c = new StubClient(port)) {
            for (int i = 0; i < 25; i++) {
                c.sendRaw("??garbage " + i);
            }
            assertEquals("too many invalid messages", c.waitFor("BYE").arg(0));
        }
    }

    @Test
    void portInUseGivesBindException() {
        GameServer second = new GameServer(new ServerConfig().port(port).dbPath(":memory:"));
        assertThrows(BindException.class, second::start);
    }

    @Test
    void serverStopDuringGameIsNotCountedAsForfeit() throws Exception {
        StubClient a = new StubClient(port).login("alice");
        StubClient b = new StubClient(port).login("bob");
        a.send("INVITE", "bob");
        b.waitFor("INVITED");
        b.send("ACCEPT", "alice");
        a.waitFor("GAME_START");
        b.waitFor("GAME_START");
        server.stop();
        assertEquals("server shutting down", a.waitFor("BYE").arg(0));
        assertEquals("server shutting down", b.waitFor("BYE").arg(0));
        assertTrue(a.getSeen().stream().noneMatch(m -> m.getCommand().equals("GAME_OVER")));
        assertTrue(b.getSeen().stream().noneMatch(m -> m.getCommand().equals("GAME_OVER")));
        a.close();
        b.close();
    }

    @Test
    void serverStopSendsByeToClients() throws Exception {
        StubClient a = new StubClient(port).login("alice");
        server.stop();
        assertEquals("server shutting down", a.waitFor("BYE").arg(0));
        a.close();
    }
}
