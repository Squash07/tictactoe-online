package tictactoe.client;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import tictactoe.common.Board;
import tictactoe.common.Mark;
import tictactoe.common.Message;
import tictactoe.common.Protocol;

/**
 * Client-side protocol logic without any Swing code: it turns user actions
 * into protocol messages and server messages into SessionListener events,
 * and keeps the current state (who is online, current board ...).
 * Because it has no GUI it can be tested against a stub server.
 */
public class ClientSession implements ConnectionListener {

    public enum State { DISCONNECTED, CONNECTED, LOBBY, IN_ROOM }

    private final List<SessionListener> listeners = new CopyOnWriteArrayList<>();
    private volatile ServerConnection connection;
    private volatile State state = State.DISCONNECTED;
    private volatile String username;
    private volatile String lastPassword;
    private volatile String pendingPassword;
    private volatile List<OnlineUser> onlineUsers = Collections.emptyList();
    private volatile String opponent;
    private volatile Mark myMark;
    private volatile Board board = new Board();
    private volatile boolean myTurn;
    private volatile boolean gameOver;
    private volatile boolean loggingOut;
    private volatile int wins;
    private volatile int losses;
    private volatile int draws;
    private int silenceTimeoutMs = Protocol.HEARTBEAT_TIMEOUT_MS;

    public void addListener(SessionListener l) {
        listeners.add(l);
    }

    public void setSilenceTimeoutMs(int ms) {
        this.silenceTimeoutMs = ms;
    }

    /** Opens the connection. Throws IOException with a user-readable text. */
    public synchronized void connect(String host, int port) throws IOException {
        if (connection != null && connection.isConnected()) {
            return;
        }
        loggingOut = false;
        connection = ServerConnection.connect(host, port, this, silenceTimeoutMs);
        state = State.CONNECTED;
    }

    public boolean isConnected() {
        ServerConnection c = connection;
        return c != null && c.isConnected();
    }

    // ------------------------------------------------------------ actions

    public void register(String user, String password) {
        send(new Message(Protocol.REGISTER, user, password));
    }

    public void login(String user, String password) {
        pendingPassword = password;
        username = user;
        send(new Message(Protocol.LOGIN, user, password));
    }

    public void chat(String text) {
        if (text != null && !text.isBlank()) {
            send(new Message(Protocol.CHAT, text));
        }
    }

    public void invite(String user) {
        send(new Message(Protocol.INVITE, user));
    }

    public void accept(String inviter) {
        send(new Message(Protocol.ACCEPT, inviter));
    }

    public void decline(String inviter) {
        send(new Message(Protocol.DECLINE, inviter));
    }

    /**
     * Sends a move. The client only does a quick check to give fast feedback;
     * the server checks the move again and is the one that decides.
     */
    public boolean move(int cell) {
        if (state != State.IN_ROOM || gameOver || !myTurn || board.get(cell) != Mark.EMPTY) {
            return false;
        }
        myTurn = false; // avoid double clicks until the server answers
        return send(new Message(Protocol.MOVE, String.valueOf(cell)));
    }

    public void roomChat(String text) {
        if (text != null && !text.isBlank()) {
            send(new Message(Protocol.ROOM_CHAT, text));
        }
    }

    public void rematch(boolean yes) {
        send(new Message(Protocol.REMATCH, yes ? Protocol.YES : Protocol.NO));
    }

    public void leaveRoom() {
        send(new Message(Protocol.LEAVE_ROOM));
    }

    public void requestLeaderboard() {
        send(new Message(Protocol.GET_LEADERBOARD));
    }

    public void requestHistory() {
        send(new Message(Protocol.GET_HISTORY));
    }

    public void logout() {
        loggingOut = true;
        send(new Message(Protocol.LOGOUT));
        ServerConnection c = connection;
        if (c != null) {
            c.close("Logged out");
        }
    }

    /** Sends any message; used by tests to send raw commands too. */
    public boolean send(Message m) {
        ServerConnection c = connection;
        return c != null && c.send(m);
    }

    // ------------------------------------------------------------ events

    @Override
    public void onMessage(Message m) {
        try {
            handle(m);
        } catch (RuntimeException e) {
            // a message with missing or wrong arguments must not kill the reader thread
            System.err.println("bad message from server '" + m + "': " + e);
        }
    }

    private void handle(Message m) {
        List<String> a = m.getArgs();
        switch (m.getCommand()) {
            case Protocol.HELLO:
                break;
            case Protocol.REGISTER_OK:
                fire(l -> l.onRegisterResult(true, "Account created. You can log in now."));
                break;
            case Protocol.REGISTER_FAIL:
                fire(l -> l.onRegisterResult(false, first(a)));
                break;
            case Protocol.LOGIN_OK:
                username = a.get(0);
                lastPassword = pendingPassword;   // only a working password is kept for Reconnect
                state = State.LOBBY;
                wins = Integer.parseInt(a.get(1));
                losses = Integer.parseInt(a.get(2));
                draws = Integer.parseInt(a.get(3));
                String stats = getStatsText();
                fire(l -> l.onLoginResult(true, stats));
                break;
            case Protocol.LOGIN_FAIL:
                fire(l -> l.onLoginResult(false, first(a)));
                break;
            case Protocol.USERS:
                List<OnlineUser> users = new ArrayList<>();
                for (String s : a) {
                    int i = s.lastIndexOf(':');
                    if (i > 0) {
                        users.add(new OnlineUser(s.substring(0, i), Protocol.STATUS_PLAYING.equals(s.substring(i + 1))));
                    }
                }
                onlineUsers = Collections.unmodifiableList(users);
                fire(l -> l.onUsersChanged(onlineUsers));
                break;
            case Protocol.CHAT_MSG:
                fire(l -> l.onLobbyChat(a.get(0), a.get(1)));
                break;
            case Protocol.INFO:
                fire(l -> l.onInfo(first(a)));
                break;
            case Protocol.INVITED:
                fire(l -> l.onInvited(a.get(0)));
                break;
            case Protocol.INVITE_SENT:
                fire(l -> l.onInviteResult("Invitation sent to " + a.get(0) + ". Waiting for an answer..."));
                break;
            case Protocol.INVITE_DECLINED:
                fire(l -> l.onInviteResult(a.get(0) + " declined your invitation."));
                break;
            case Protocol.INVITE_FAIL:
                fire(l -> l.onInviteResult(first(a)));
                break;
            case Protocol.GAME_START:
                opponent = a.get(1);
                myMark = Mark.valueOf(a.get(2));
                board = new Board();
                gameOver = false;
                myTurn = myMark == Mark.X;
                state = State.IN_ROOM;
                fire(l -> l.onGameStart(opponent, myMark));
                break;
            case Protocol.BOARD:
                String turn = a.get(1);
                Mark t = "-".equals(turn) ? null : Mark.valueOf(turn);
                board = Board.decode(a.get(0), t);
                myTurn = t != null && t == myMark;
                Board b = board;
                boolean mt = myTurn;
                fire(l -> l.onBoardChanged(b, mt));
                break;
            case Protocol.MOVE_FAIL:
                myTurn = board.getTurn() == myMark && !gameOver;
                fire(l -> l.onMoveRejected(first(a)));
                break;
            case Protocol.GAME_OVER:
                gameOver = true;
                myTurn = false;
                if (Protocol.RESULT_WIN.equals(a.get(0))) {
                    wins++;
                } else if (Protocol.RESULT_LOSE.equals(a.get(0))) {
                    losses++;
                } else {
                    draws++;
                }
                int[] line = parseLine(a.size() > 2 ? a.get(2) : "-");
                fire(l -> l.onGameOver(a.get(0), a.get(1), line));
                break;
            case Protocol.ROOM_CHAT_MSG:
                fire(l -> l.onRoomChat(a.get(0), a.get(1)));
                break;
            case Protocol.REMATCH_REQ:
                fire(l -> l.onRematchRequested(a.get(0)));
                break;
            case Protocol.ROOM_CLOSED:
                state = State.LOBBY;
                opponent = null;
                fire(l -> l.onRoomClosed(first(a)));
                break;
            case Protocol.LEADERBOARD:
                List<String[]> rows = new ArrayList<>();
                for (String s : a) {
                    rows.add(s.split(":"));
                }
                fire(l -> l.onLeaderboard(rows));
                break;
            case Protocol.HISTORY:
                List<String[]> hist = new ArrayList<>();
                for (String s : a) {
                    hist.add(s.split(";"));
                }
                fire(l -> l.onHistory(hist));
                break;
            case Protocol.ERROR:
                fire(l -> l.onError(first(a)));
                break;
            case Protocol.BYE:
            case Protocol.PONG:
                break;
            default:
                System.err.println("unknown message from server: " + m.getCommand());
        }
    }

    @Override
    public void onDisconnected(String reason) {
        State before = state;
        state = State.DISCONNECTED;
        if (loggingOut) {
            return;
        }
        String r = before == State.IN_ROOM && !gameOver ? reason + ". The current game was interrupted." : reason;
        fire(l -> l.onConnectionLost(r));
    }

    // ------------------------------------------------------------ helpers

    private static String first(List<String> a) {
        return a.isEmpty() ? "" : a.get(0);
    }

    static int[] parseLine(String s) {
        if (s == null || "-".equals(s)) {
            return null;
        }
        String[] p = s.split(",");
        int[] r = new int[p.length];
        for (int i = 0; i < p.length; i++) {
            r[i] = Integer.parseInt(p[i].trim());
        }
        return r;
    }

    private interface Event {
        void apply(SessionListener l);
    }

    private void fire(Event e) {
        for (SessionListener l : listeners) {
            try {
                e.apply(l);
            } catch (RuntimeException ex) {
                System.err.println("listener error: " + ex);
            }
        }
    }

    // ------------------------------------------------------------ state

    public State getState() { return state; }
    public String getUsername() { return username; }
    public String getLastPassword() { return lastPassword; }
    public List<OnlineUser> getOnlineUsers() { return onlineUsers; }
    public String getOpponent() { return opponent; }
    public Mark getMyMark() { return myMark; }
    public Board getBoard() { return board; }
    public boolean isMyTurn() { return myTurn; }
    public boolean isGameOver() { return gameOver; }

    public String getStatsText() {
        return "W " + wins + " / L " + losses + " / D " + draws;
    }
}
