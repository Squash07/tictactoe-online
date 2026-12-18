package tictactoe.system;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.management.ManagementFactory;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tictactoe.client.BotClient;
import tictactoe.common.Message;
import tictactoe.server.GameServer;
import tictactoe.server.ServerConfig;
import tictactoe.server.StubClient;

/**
 * Multithreaded tests: many clients at the same time on one server. Checks
 * that no game is lost, the database stays consistent, the online list is
 * correct and no thread is deadlocked.
 */
class MultiClientStressTest {

    @TempDir
    Path dir;
    private GameServer server;
    private int port;

    @BeforeEach
    void start() throws Exception {
        server = new GameServer(new ServerConfig().port(0).dbPath(dir.resolve("stress.db").toString()).maxClients(300));
        server.start();
        port = server.getPort();
    }

    @AfterEach
    void stop() {
        server.stop();
    }

    private static void assertNoDeadlock() {
        assertNull(ManagementFactory.getThreadMXBean().findDeadlockedThreads(), "deadlocked threads found");
    }

    @Test
    void fiftyBotsPlayAndTenClientsChatAtTheSameTime() throws Exception {
        final int pairs = 25;
        final int games = 4;
        final int chatters = 10;
        final int perChatter = 50;
        ExecutorService pool = Executors.newFixedThreadPool(2 * pairs + chatters);
        List<BotClient> bots = new ArrayList<>();
        List<Future<Boolean>> results = new ArrayList<>();
        for (int i = 0; i < pairs; i++) {
            BotClient waiter = new BotClient("wait" + i, "pw1234", null, games);
            BotClient inviter = new BotClient("inv" + i, "pw1234", "wait" + i, games);
            bots.add(waiter);
            bots.add(inviter);
            results.add(pool.submit(() -> waiter.run("localhost", port, 90)));
            results.add(pool.submit(() -> inviter.run("localhost", port, 90)));
        }
        // chatters log in, then all start sending at the same moment
        List<StubClient> chat = new ArrayList<>();
        for (int i = 0; i < chatters; i++) {
            chat.add(new StubClient(port).login("chat" + i));
        }
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Integer>> received = new ArrayList<>();
        for (int i = 0; i < chatters; i++) {
            StubClient c = chat.get(i);
            int id = i;
            received.add(pool.submit(() -> {
                go.await();
                for (int k = 0; k < perChatter; k++) {
                    c.send("CHAT", "msg " + id + " " + k);
                }
                int count = 0;
                int[] lastSeq = new int[chatters];
                java.util.Arrays.fill(lastSeq, -1);
                while (count < chatters * perChatter) {
                    Message m = c.waitFor("CHAT_MSG");
                    String[] p = m.arg(1).split(" ");
                    if (!p[0].equals("msg")) {
                        continue;
                    }
                    int from = Integer.parseInt(p[1]);
                    int seq = Integer.parseInt(p[2]);
                    assertEquals(lastSeq[from] + 1, seq, "messages of one sender must arrive in order");
                    lastSeq[from] = seq;
                    count++;
                }
                return count;
            }));
        }
        go.countDown();
        for (Future<Integer> f : received) {
            assertEquals(chatters * perChatter, f.get(60, TimeUnit.SECONDS));
        }
        for (Future<Boolean> f : results) {
            assertTrue(f.get(120, TimeUnit.SECONDS), "a bot did not finish");
        }
        for (BotClient b : bots) {
            assertEquals(games, b.getPlayed(), b.summary());
        }
        for (StubClient c : chat) {
            c.close();
        }
        pool.shutdown();

        // the database must contain exactly pairs * games matches with matching results
        int wins = 0;
        int losses = 0;
        int draws = 0;
        int rows = 0;
        for (BotClient b : bots) {
            String name = b.summary().split(":")[0];
            StubClient c = new StubClient(port).login(name);
            c.send("GET_HISTORY");
            Message h = c.waitFor("HISTORY");
            for (String row : h.getArgs()) {
                String r = row.split(";")[2];
                if (r.equals("WIN")) {
                    wins++;
                } else if (r.equals("LOSE")) {
                    losses++;
                } else {
                    draws++;
                }
                rows++;
            }
            c.close();
        }
        assertEquals(2 * pairs * games, rows, "every match is stored once and seen by both players");
        assertEquals(wins, losses, "every win has a matching loss");
        assertEquals(0, draws % 2, "draws come in pairs");
        Thread.sleep(300);
        assertEquals(0, server.getLobby().activeRoomCount());
        assertNoDeadlock();
    }

    @Test
    void sameAccountLoggingInFromTwentyThreadsSucceedsOnce() throws Exception {
        new StubClient(port).login("shared").send("LOGOUT");
        Thread.sleep(200);
        int n = 20;
        List<StubClient> cs = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            StubClient c = new StubClient(port);
            c.waitFor("HELLO");
            cs.add(c);
        }
        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger ok = new AtomicInteger();
        AtomicInteger fail = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(n);
        List<Future<?>> fs = new ArrayList<>();
        for (StubClient c : cs) {
            fs.add(pool.submit(() -> {
                go.await();
                c.send("LOGIN", "shared", "pw1234");
                Message m = c.next();
                while (!m.getCommand().startsWith("LOGIN")) {
                    m = c.next();
                }
                (m.getCommand().equals("LOGIN_OK") ? ok : fail).incrementAndGet();
                return null;
            }));
        }
        go.countDown();
        for (Future<?> f : fs) {
            f.get(30, TimeUnit.SECONDS);
        }
        assertEquals(1, ok.get());
        assertEquals(n - 1, fail.get());
        assertEquals(List.of("shared"), server.getLobby().onlineUsers());
        cs.forEach(StubClient::close);
        pool.shutdown();
        assertNoDeadlock();
    }

    @Test
    void onlineListIsConsistentAfterConcurrentLoginsAndCrashes() throws Exception {
        int n = 40;
        ExecutorService pool = Executors.newFixedThreadPool(n);
        List<Future<StubClient>> fs = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            String name = "user" + i;
            fs.add(pool.submit(() -> new StubClient(port).login(name)));
        }
        List<StubClient> cs = new ArrayList<>();
        for (Future<StubClient> f : fs) {
            cs.add(f.get(30, TimeUnit.SECONDS));
        }
        assertEquals(n, server.getLobby().onlineUsers().size());
        // half of them crash at the same time
        List<Future<?>> crashes = new ArrayList<>();
        for (int i = 0; i < n; i += 2) {
            StubClient c = cs.get(i);
            crashes.add(pool.submit(() -> {
                c.crash();
                return null;
            }));
        }
        for (Future<?> f : crashes) {
            f.get();
        }
        long until = System.currentTimeMillis() + 5000;
        while (server.getLobby().onlineUsers().size() != n / 2 && System.currentTimeMillis() < until) {
            Thread.sleep(20);
        }
        List<String> online = new ArrayList<>(server.getLobby().onlineUsers());
        Collections.sort(online);
        assertEquals(n / 2, online.size());
        for (String u : online) {
            assertEquals(1, Integer.parseInt(u.substring(4)) % 2, "only odd users should remain: " + online);
        }
        // every survivor eventually receives a USERS list with exactly the survivors
        StubClient s = cs.get(1);
        Message last = s.waitFor("USERS");
        while (last.argCount() != n / 2) {
            last = s.waitFor("USERS");
        }
        assertEquals(n / 2, last.argCount());
        cs.forEach(StubClient::close);
        pool.shutdown();
        assertNoDeadlock();
    }
}
