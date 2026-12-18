package tictactoe.server;

import java.io.IOException;
import java.net.SocketException;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;
import tictactoe.common.LineConnection;
import tictactoe.common.Message;
import tictactoe.common.Protocol;
import tictactoe.common.ProtocolException;
import tictactoe.common.Validation;

/**
 * Serves one connected client. The run() method is the reader thread: it
 * reads lines, parses them and calls the Lobby. Outgoing messages go
 * through a queue and a separate writer thread, so a slow client can never
 * block the lobby or other players.
 */
public class ClientHandler implements Runnable {

    private static final Logger LOG = Logger.getLogger(ClientHandler.class.getName());
    private static final Message POISON = new Message("__STOP__");
    private static final int MAX_BAD_MESSAGES = 20;

    private final LineConnection conn;
    private final Lobby lobby;
    private final GameServer server;
    private final BlockingQueue<Message> outbox = new LinkedBlockingQueue<>();
    private final AtomicBoolean closed = new AtomicBoolean();
    private volatile long lastSeen = System.currentTimeMillis();
    private volatile String username;   // null until login
    private int badMessages;
    private volatile boolean loggedOut;

    // state owned by the Lobby (only changed while holding the lobby lock)
    GameRoom room;

    public ClientHandler(LineConnection conn, Lobby lobby, GameServer server) {
        this.conn = conn;
        this.lobby = lobby;
        this.server = server;
    }

    @Override
    public void run() {
        Thread writer = new Thread(this::writeLoop, Thread.currentThread().getName() + "-writer");
        writer.setDaemon(true);
        writer.start();
        LOG.info("connection from " + conn.remoteAddress());
        send(new Message(Protocol.HELLO, Protocol.VERSION));
        String reason = "connection closed by client";
        try {
            String line;
            while (!closed.get() && (line = conn.readLine()) != null) {
                lastSeen = System.currentTimeMillis();
                handleLine(line);
            }
        } catch (LineConnection.LineTooLongException e) {
            reason = "protocol violation: " + e.getMessage();
            sendNow(new Message(Protocol.BYE, "line too long"));
        } catch (SocketException e) {
            reason = closed.get() ? "closed" : "connection reset: " + e.getMessage();
        } catch (IOException e) {
            reason = "read error: " + e.getMessage();
        } catch (RuntimeException e) {
            LOG.log(Level.SEVERE, "unexpected error for " + describe(), e);
            reason = "internal error";
        } finally {
            disconnect(reason);
        }
    }

    void handleLine(String line) {
        Message m;
        try {
            m = Message.decode(line);
        } catch (ProtocolException e) {
            badMessage("malformed message: " + e.getMessage(), line);
            return;
        }
        try {
            dispatch(m);
            badMessages = 0;
        } catch (ProtocolException e) {
            badMessage(e.getMessage(), line);
        } catch (DataAccessException e) {
            LOG.log(Level.SEVERE, "database error while handling " + m.getCommand() + " from " + describe(), e);
            send(new Message(Protocol.ERROR, "server database error, please try again"));
        }
    }

    private void badMessage(String why, String line) {
        badMessages++;
        LOG.warning("bad message from " + describe() + ": " + why + " | line='" + abbreviate(line) + "'");
        send(new Message(Protocol.ERROR, why));
        if (badMessages >= MAX_BAD_MESSAGES) {
            sendNow(new Message(Protocol.BYE, "too many invalid messages"));
            disconnect("too many invalid messages");
        }
    }

    private void dispatch(Message m) throws ProtocolException {
        String cmd = m.getCommand();
        // commands allowed in every state
        switch (cmd) {
            case Protocol.PONG:
                return;
            case Protocol.PING:
                send(new Message(Protocol.PONG));
                return;
            case Protocol.LOGOUT:
                if (username != null && !loggedOut) {
                    lobby.logout(this);
                    loggedOut = true;
                }
                sendNow(new Message(Protocol.BYE, "logged out"));
                disconnect("logout");
                return;
            default:
                break;
        }
        if (username == null) {
            switch (cmd) {
                case Protocol.REGISTER: handleRegister(m); return;
                case Protocol.LOGIN: handleLogin(m); return;
                default:
                    if (isKnown(cmd)) {
                        throw new ProtocolException("please log in first");
                    }
                    throw new ProtocolException("unknown command " + cmd);
            }
        }
        switch (cmd) {
            case Protocol.CHAT: lobby.chat(this, m.arg(0)); break;
            case Protocol.INVITE: lobby.invite(this, m.arg(0)); break;
            case Protocol.ACCEPT: lobby.accept(this, m.arg(0)); break;
            case Protocol.DECLINE: lobby.decline(this, m.arg(0)); break;
            case Protocol.MOVE: lobby.move(this, m.intArg(0)); break;
            case Protocol.ROOM_CHAT: lobby.roomChat(this, m.arg(0)); break;
            case Protocol.REMATCH: lobby.rematch(this, Protocol.YES.equals(m.arg(0))); break;
            case Protocol.LEAVE_ROOM: lobby.leaveRoom(this); break;
            case Protocol.GET_LEADERBOARD: send(lobby.leaderboardMessage()); break;
            case Protocol.GET_HISTORY: send(lobby.historyMessage(username)); break;
            case Protocol.REGISTER:
            case Protocol.LOGIN:
                throw new ProtocolException("already logged in");
            default:
                throw new ProtocolException("unknown command " + cmd);
        }
    }

    private static boolean isKnown(String cmd) {
        switch (cmd) {
            case Protocol.CHAT: case Protocol.INVITE: case Protocol.ACCEPT: case Protocol.DECLINE:
            case Protocol.MOVE: case Protocol.ROOM_CHAT: case Protocol.REMATCH: case Protocol.LEAVE_ROOM:
            case Protocol.GET_LEADERBOARD: case Protocol.GET_HISTORY:
                return true;
            default:
                return false;
        }
    }

    private void handleRegister(Message m) throws ProtocolException {
        String u = m.arg(0);
        String p = m.arg(1);
        if (!Validation.isValidUsername(u)) {
            send(new Message(Protocol.REGISTER_FAIL, "username must be 3-16 letters, digits or _"));
        } else if (!Validation.isValidPassword(p)) {
            send(new Message(Protocol.REGISTER_FAIL, "password must be 4-64 characters"));
        } else if (lobby.getUserDao().register(u, p)) {
            LOG.info("registered new user " + u);
            send(new Message(Protocol.REGISTER_OK, u));
        } else {
            send(new Message(Protocol.REGISTER_FAIL, "username already taken"));
        }
    }

    private void handleLogin(Message m) throws ProtocolException {
        String u = m.arg(0);
        String p = m.arg(1);
        UserRecord rec = Validation.isValidUsername(u) ? lobby.getUserDao().authenticate(u, p) : null;
        if (rec == null) {
            LOG.info("failed login for '" + abbreviate(u) + "' from " + conn.remoteAddress());
            send(new Message(Protocol.LOGIN_FAIL, "wrong username or password"));
            return;
        }
        if (!lobby.login(this, rec.getUsername())) {
            send(new Message(Protocol.LOGIN_FAIL, "this account is already logged in"));
            return;
        }
        username = rec.getUsername();
        LOG.info(username + " logged in from " + conn.remoteAddress());
        send(new Message(Protocol.LOGIN_OK, username, String.valueOf(rec.getWins()),
                String.valueOf(rec.getLosses()), String.valueOf(rec.getDraws())));
        lobby.afterLogin(this);
    }

    /** Queues a message; never blocks. */
    public void send(Message m) {
        if (!closed.get()) {
            outbox.offer(m);
        }
    }

    /** Writes directly (used just before closing, e.g. BYE). */
    void sendNow(Message m) {
        try {
            conn.send(m);
        } catch (IOException e) {
            // the client is already gone, nothing else to do
        }
    }

    private void writeLoop() {
        try {
            while (true) {
                Message m = outbox.take();
                if (m == POISON) {
                    return;
                }
                conn.send(m);
            }
        } catch (IOException e) {
            disconnect("write error: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Closes the connection once. The lobby is told so the player is removed
     * from the online list and an opponent in a running game wins by forfeit.
     */
    public void disconnect(String reason) {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        LOG.info("disconnect " + describe() + ": " + reason);
        try {
            if (username != null && !loggedOut) {
                lobby.disconnected(this, reason);
            }
        } catch (RuntimeException e) {
            LOG.log(Level.SEVERE, "error while cleaning up " + describe(), e);
        } finally {
            outbox.clear();
            outbox.offer(POISON);
            conn.close();
            server.removeClient(this);
        }
    }

    public String getUsername() {
        return username;
    }

    public long getLastSeen() {
        return lastSeen;
    }

    public boolean isClosed() {
        return closed.get();
    }

    String describe() {
        return (username == null ? "<not logged in>" : username) + "@" + conn.remoteAddress();
    }

    private static String abbreviate(String s) {
        if (s == null) {
            return "";
        }
        return s.length() > 80 ? s.substring(0, 80) + "..." : s;
    }
}
