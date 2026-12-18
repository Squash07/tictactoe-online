package tictactoe.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import tictactoe.common.Board;
import tictactoe.common.Mark;

/**
 * Headless client used for distributed and load testing. It uses the same
 * ClientSession as the GUI, so it tests the real client protocol code.
 *
 * Usage:
 *   java -cp client.jar tictactoe.client.BotClient host port user password [opponent|-] [games] [delayMs]
 *
 * A bot with an opponent name invites that player; a bot without one waits
 * and accepts the first invitation. Both play random legal moves and ask for
 * a rematch until the number of games is reached. At the end the bot prints
 * the results and the measured move round-trip times.
 */
public class BotClient implements SessionListener {

    private final ClientSession session = new ClientSession();
    private final String user;
    private final String password;
    private final String opponent;
    private final int games;
    private final Random random = new Random();
    private final CountDownLatch done = new CountDownLatch(1);
    private final CountDownLatch loggedIn = new CountDownLatch(1);
    private final List<Long> rttNanos = new ArrayList<>();
    private final AtomicInteger played = new AtomicInteger();
    private int wins;
    private int losses;
    private int draws;
    private volatile long moveSentAt;
    private volatile String failure;
    private int delayMs;

    public BotClient(String user, String password, String opponent, int games) {
        this.user = user;
        this.password = password;
        this.opponent = opponent;
        this.games = games;
        session.addListener(this);
    }

    /** Waiting time before each move, to look like a human player. */
    public void setDelayMs(int ms) {
        this.delayMs = ms;
    }

    public boolean run(String host, int port, long timeoutSec) throws Exception {
        session.connect(host, port);
        session.register(user, password);   // fails harmlessly if the account exists
        Thread.sleep(300);
        session.login(user, password);
        if (!loggedIn.await(10, TimeUnit.SECONDS)) {
            failure = "login timeout";
            return false;
        }
        if (opponent != null) {
            // wait until the opponent is online, then invite
            long until = System.currentTimeMillis() + 20000;
            while (System.currentTimeMillis() < until
                    && session.getOnlineUsers().stream().noneMatch(u -> u.getName().equalsIgnoreCase(opponent))) {
                Thread.sleep(100);
            }
            session.invite(opponent);
        }
        boolean ok = done.await(timeoutSec, TimeUnit.SECONDS);
        session.logout();
        return ok && failure == null;
    }

    @Override
    public void onLoginResult(boolean ok, String message) {
        if (ok) {
            loggedIn.countDown();
        } else {
            failure = "login failed: " + message;
            done.countDown();
        }
    }

    @Override
    public void onInvited(String from) {
        if (opponent == null) {
            session.accept(from);
        }
    }

    @Override
    public void onInviteResult(String text) {
        if (text.contains("not online") || text.contains("declined") || text.contains("already")) {
            failure = text;
            done.countDown();
        }
    }

    @Override
    public synchronized void onBoardChanged(Board board, boolean myTurn) {
        if (moveSentAt != 0) {
            rttNanos.add(System.nanoTime() - moveSentAt);
            moveSentAt = 0;
        }
        if (myTurn) {
            playRandom(board);
        }
    }

    private void playRandom(Board board) {
        List<Integer> free = new ArrayList<>();
        for (int i = 0; i < Board.SIZE; i++) {
            if (board.get(i) == Mark.EMPTY) {
                free.add(i);
            }
        }
        if (!free.isEmpty()) {
            if (delayMs > 0) {
                try {
                    Thread.sleep(delayMs);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            moveSentAt = System.nanoTime();
            session.move(free.get(random.nextInt(free.size())));
        }
    }

    @Override
    public synchronized void onGameOver(String result, String reason, int[] line) {
        switch (result) {
            case "WIN": wins++; break;
            case "LOSE": losses++; break;
            default: draws++; break;
        }
        if (played.incrementAndGet() < games) {
            session.rematch(true);
        } else if (opponent != null) {
            session.leaveRoom();
        }
    }

    @Override
    public void onRoomClosed(String reason) {
        done.countDown();
    }

    @Override
    public void onConnectionLost(String reason) {
        failure = "connection lost: " + reason;
        done.countDown();
    }

    public synchronized String summary() {
        List<Long> sorted = new ArrayList<>(rttNanos);
        sorted.sort(null);
        double avg = sorted.stream().mapToLong(Long::longValue).average().orElse(0) / 1e6;
        double p95 = sorted.isEmpty() ? 0 : sorted.get((int) Math.min(sorted.size() - 1, Math.ceil(sorted.size() * 0.95) - 1)) / 1e6;
        double max = sorted.isEmpty() ? 0 : sorted.get(sorted.size() - 1) / 1e6;
        return String.format("%s: games=%d W=%d L=%d D=%d moves=%d rtt avg=%.2f ms p95=%.2f ms max=%.2f ms%s",
                user, played.get(), wins, losses, draws, sorted.size(), avg, p95, max,
                failure == null ? "" : " FAILURE=" + failure);
    }

    public int getPlayed() {
        return played.get();
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 4) {
            System.err.println("Usage: BotClient host port user password [opponent|-] [games] [delayMs]");
            System.exit(2);
        }
        String opp = args.length > 4 && !"-".equals(args[4]) ? args[4] : null;
        int games = args.length > 5 ? Integer.parseInt(args[5]) : 5;
        BotClient bot = new BotClient(args[2], args[3], opp, games);
        if (args.length > 6) {
            bot.setDelayMs(Integer.parseInt(args[6]));
        }
        boolean ok;
        try {
            ok = bot.run(args[0], Integer.parseInt(args[1]), 120);
        } catch (java.io.IOException e) {
            System.err.println(e.getMessage());
            System.exit(1);
            return;
        }
        System.out.println(bot.summary());
        System.exit(ok ? 0 : 1);
    }
}
