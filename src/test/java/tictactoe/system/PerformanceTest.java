package tictactoe.system;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tictactoe.client.BotClient;
import tictactoe.client.ClientSession;
import tictactoe.client.SessionListener;
import tictactoe.common.Message;
import tictactoe.server.GameServer;
import tictactoe.server.ServerConfig;
import tictactoe.server.StubClient;

/**
 * Measures the performance criteria from the report and writes the numbers
 * to target/performance.txt. Each test also checks the target value.
 */
class PerformanceTest {

    static final Path OUT = Path.of("target", "performance.txt");

    @TempDir
    Path dir;

    @BeforeAll
    static void header() throws IOException {
        Files.createDirectories(OUT.getParent());
        Files.writeString(OUT, "Performance results (" + java.time.LocalDateTime.now().withNano(0) + ", "
                + Runtime.getRuntime().availableProcessors() + " CPU cores, Java " + System.getProperty("java.version")
                + ")\n");
    }

    static void report(String line) throws IOException {
        System.out.println("[perf] " + line);
        Files.writeString(OUT, line + "\n", StandardOpenOption.APPEND);
    }

    private GameServer newServer(ServerConfig c) throws IOException {
        GameServer s = new GameServer(c.port(0).dbPath(dir.resolve("perf" + System.nanoTime() + ".db").toString()));
        s.start();
        return s;
    }

    @Test
    void moveRoundTripTime() throws Exception {
        GameServer s = newServer(new ServerConfig());
        try {
            BotClient a = new BotClient("rtta", "pw1234", null, 100);
            BotClient b = new BotClient("rttb", "pw1234", "rtta", 100);
            ExecutorService pool = Executors.newFixedThreadPool(2);
            Future<Boolean> fa = pool.submit(() -> a.run("localhost", s.getPort(), 120));
            Future<Boolean> fb = pool.submit(() -> b.run("localhost", s.getPort(), 120));
            assertTrue(fa.get(150, TimeUnit.SECONDS) && fb.get(150, TimeUnit.SECONDS));
            pool.shutdown();
            report("P1 move round trip, 1 pair, 100 games: " + a.summary());
            report("P1 move round trip, 1 pair, 100 games: " + b.summary());
            double avg = Double.parseDouble(a.summary().replaceAll(".*rtt avg=([0-9.,]+) ms.*", "$1").replace(',', '.'));
            assertTrue(avg < 50, "average move round trip should be below 50 ms, was " + avg);
        } finally {
            s.stop();
        }
    }

    @Test
    void moveRoundTripUnderLoad() throws Exception {
        GameServer s = newServer(new ServerConfig());
        try {
            int pairs = 50;
            ExecutorService pool = Executors.newFixedThreadPool(2 * pairs);
            List<BotClient> bots = new ArrayList<>();
            List<Future<Boolean>> fs = new ArrayList<>();
            long t0 = System.currentTimeMillis();
            for (int i = 0; i < pairs; i++) {
                BotClient w = new BotClient("lw" + i, "pw1234", null, 10);
                BotClient v = new BotClient("lv" + i, "pw1234", "lw" + i, 10);
                bots.add(w);
                bots.add(v);
                fs.add(pool.submit(() -> w.run("localhost", s.getPort(), 120)));
                fs.add(pool.submit(() -> v.run("localhost", s.getPort(), 120)));
            }
            int ok = 0;
            for (Future<Boolean> f : fs) {
                if (f.get(150, TimeUnit.SECONDS)) {
                    ok++;
                }
            }
            long total = System.currentTimeMillis() - t0;
            pool.shutdown();
            double sum = 0;
            double worstP95 = 0;
            for (BotClient b : bots) {
                String sm = b.summary();
                sum += Double.parseDouble(sm.replaceAll(".*rtt avg=([0-9.,]+) ms.*", "$1").replace(',', '.'));
                worstP95 = Math.max(worstP95,
                        Double.parseDouble(sm.replaceAll(".*p95=([0-9.,]+) ms.*", "$1").replace(',', '.')));
            }
            report(String.format("P2 %d clients (%d pairs x 10 games) at once: %d/%d finished, total %.1f s,"
                    + " mean of avg move rtt %.2f ms, worst client p95 %.2f ms",
                    2 * pairs, pairs, ok, 2 * pairs, total / 1000.0, sum / bots.size(), worstP95));
            assertEquals(2 * pairs, ok);
        } finally {
            s.stop();
        }
    }

    @Test
    void twoHundredClientsOnline() throws Exception {
        GameServer s = newServer(new ServerConfig().maxClients(300));
        try {
            int n = 200;
            ExecutorService pool = Executors.newFixedThreadPool(32);
            long t0 = System.currentTimeMillis();
            List<Future<StubClient>> fs = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                String name = "cl" + i;
                fs.add(pool.submit(() -> new StubClient(s.getPort()).login(name)));
            }
            List<StubClient> cs = new ArrayList<>();
            for (Future<StubClient> f : fs) {
                cs.add(f.get(120, TimeUnit.SECONDS));
            }
            long loginMs = System.currentTimeMillis() - t0;
            // let the USERS updates of the logins settle, then one chat message must reach all 200 clients
            Thread.sleep(2000);
            ExecutorService readers = Executors.newFixedThreadPool(n);
            long t1 = System.nanoTime();
            cs.get(0).send("CHAT", "broadcast test");
            CountDownLatch all = new CountDownLatch(n);
            List<Future<?>> rs = new ArrayList<>();
            for (StubClient c : cs) {
                rs.add(readers.submit(() -> {
                    Message m = c.waitFor("CHAT_MSG");
                    if (m.arg(1).equals("broadcast test")) {
                        all.countDown();
                    }
                    return null;
                }));
            }
            assertTrue(all.await(30, TimeUnit.SECONDS));
            double bcast = (System.nanoTime() - t1) / 1e6;
            report(String.format("P3 %d clients registered + logged in by 32 threads in %.1f s (about %.0f logins per second incl."
                    + " PBKDF2), one lobby chat reached all %d clients in %.1f ms, online list size %d",
                    n, loginMs / 1000.0, n * 1000.0 / loginMs, n, bcast, s.getLobby().onlineUsers().size()));
            assertEquals(n, s.getLobby().onlineUsers().size());
            cs.forEach(StubClient::close);
            pool.shutdown();
            readers.shutdown();
        } finally {
            s.stop();
        }
    }

    @Test
    void deadClientDetectionTimeWithDefaultHeartbeat() throws Exception {
        GameServer s = newServer(new ServerConfig());   // PING 5 s, timeout 15 s
        try {
            StubClient frozen = new StubClient(s.getPort()).login("frozen");
            frozen.setAnswerPing(false);
            long t = frozen.waitForClose(30000);
            report(String.format("P4 frozen client (socket open, no PONG) dropped by heartbeat after %.1f s"
                    + " (timeout 15 s, check every 5 s)", t / 1000.0));
            assertTrue(t <= 21000);
            StubClient crashed = new StubClient(s.getPort()).login("crashed");
            StubClient watcher = new StubClient(s.getPort()).login("watcher");
            long t0 = System.nanoTime();
            crashed.crash();
            Message info = watcher.waitFor("INFO");
            while (!info.arg(0).contains("crashed left")) {
                info = watcher.waitFor("INFO");
            }
            double ms = (System.nanoTime() - t0) / 1e6;
            report(String.format("P5 crashed client (TCP reset) removed from the online list after %.1f ms", ms));
            assertTrue(ms < 1000);
            watcher.close();
        } finally {
            s.stop();
        }
    }

    @Test
    void serverDownDetectionTimeOnClient() throws Exception {
        GameServer s = newServer(new ServerConfig());
        ClientSession c = new ClientSession();
        CountDownLatch lost = new CountDownLatch(1);
        CountDownLatch in = new CountDownLatch(1);
        c.addListener(new SessionListener() {
            @Override
            public void onConnectionLost(String r) {
                lost.countDown();
            }

            @Override
            public void onLoginResult(boolean ok, String m) {
                in.countDown();
            }
        });
        c.connect("localhost", s.getPort());
        c.register("down1", "pw1234");
        Thread.sleep(200);
        c.login("down1", "pw1234");
        assertTrue(in.await(5, TimeUnit.SECONDS));
        long t0 = System.nanoTime();
        s.stop();
        assertTrue(lost.await(5, TimeUnit.SECONDS));
        double ms = (System.nanoTime() - t0) / 1e6;
        report(String.format("P6 server stopped -> client shows 'connection lost' after %.1f ms", ms));
    }
}
