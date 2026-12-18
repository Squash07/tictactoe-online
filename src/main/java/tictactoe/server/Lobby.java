package tictactoe.server;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;
import tictactoe.common.Message;
import tictactoe.common.Protocol;
import tictactoe.common.ProtocolException;

/**
 * Shared state of the server: who is online, pending invitations and game
 * rooms. Every public method is synchronized on the lobby, and GameRoom is
 * only used from inside these methods, so there is exactly one lock and no
 * lock-ordering deadlock is possible. Sending never blocks (see
 * ClientHandler.send), so holding the lock while sending is safe.
 */
public class Lobby {

    private static final Logger LOG = Logger.getLogger(Lobby.class.getName());

    private final UserDao userDao;
    private final MatchDao matchDao;
    /** online players, key = lower-case username, sorted for a stable list */
    private final Map<String, ClientHandler> online = new TreeMap<>();
    /** pending invitations as "inviter>target" (lower case) */
    private final Set<String> invites = new HashSet<>();
    private final AtomicInteger roomIds = new AtomicInteger();
    private int activeRooms;
    private boolean shuttingDown;

    public Lobby(UserDao userDao, MatchDao matchDao) {
        this.userDao = userDao;
        this.matchDao = matchDao;
    }

    UserDao getUserDao() {
        return userDao;
    }

    private static String key(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    /** Adds the player to the online list. False if this account is already online. */
    public synchronized boolean login(ClientHandler h, String username) {
        String k = key(username);
        if (online.containsKey(k)) {
            return false;
        }
        online.put(k, h);
        return true;
    }

    public synchronized void afterLogin(ClientHandler h) {
        broadcastUsers();
        broadcastInfo(h.getUsername() + " joined the lobby", h);
    }

    public synchronized void logout(ClientHandler h) {
        remove(h, "logged out");
    }

    public synchronized void disconnected(ClientHandler h, String reason) {
        remove(h, "disconnected (" + reason + ")");
    }

    /**
     * Called before the server closes all connections. Games that are cut off
     * by the shutdown are not counted as a forfeit, because nobody left.
     */
    public synchronized void shutdown() {
        shuttingDown = true;
    }

    private void remove(ClientHandler h, String why) {
        String name = h.getUsername();
        if (name == null || online.get(key(name)) != h) {
            return;
        }
        if (shuttingDown) {
            online.remove(key(name));
            return;
        }
        if (h.room != null) {
            h.room.playerGone(h);
        }
        online.remove(key(name));
        // cancel invitations that involve this player
        Iterator<String> it = invites.iterator();
        while (it.hasNext()) {
            String[] p = it.next().split(">");
            if (p[0].equals(key(name))) {
                it.remove();
            } else if (p[1].equals(key(name))) {
                it.remove();
                ClientHandler inviter = online.get(p[0]);
                if (inviter != null) {
                    inviter.send(new Message(Protocol.INVITE_FAIL, name + " is no longer online"));
                }
            }
        }
        LOG.info(name + " left the lobby: " + why);
        broadcastUsers();
        broadcastInfo(name + " left", null);
    }

    public synchronized void chat(ClientHandler from, String text) throws ProtocolException {
        String t = cleanText(text);
        Message m = new Message(Protocol.CHAT_MSG, from.getUsername(), t);
        for (ClientHandler h : online.values()) {
            h.send(m);
        }
    }

    public synchronized void invite(ClientHandler from, String target) {
        ClientHandler to = target == null ? null : online.get(key(target));
        String err = null;
        if (to == null) {
            err = "player " + target + " is not online";
        } else if (to == from) {
            err = "you cannot invite yourself";
        } else if (from.room != null) {
            err = "finish your current game first";
        } else if (to.room != null) {
            err = to.getUsername() + " is already playing";
        } else if (invites.contains(key(from.getUsername()) + ">" + key(to.getUsername()))) {
            err = "you already invited " + to.getUsername();
        }
        if (err != null) {
            from.send(new Message(Protocol.INVITE_FAIL, err));
            return;
        }
        invites.add(key(from.getUsername()) + ">" + key(to.getUsername()));
        to.send(new Message(Protocol.INVITED, from.getUsername()));
        from.send(new Message(Protocol.INVITE_SENT, to.getUsername()));
    }

    public synchronized void accept(ClientHandler h, String inviterName) {
        String pair = key(inviterName) + ">" + key(h.getUsername());
        ClientHandler inviter = online.get(key(inviterName));
        if (!invites.remove(pair) || inviter == null) {
            h.send(new Message(Protocol.INVITE_FAIL, "invitation from " + inviterName + " is no longer valid"));
            return;
        }
        if (inviter.room != null || h.room != null) {
            h.send(new Message(Protocol.INVITE_FAIL, inviterName + " is already playing"));
            return;
        }
        dropInvitesOf(inviter);
        dropInvitesOf(h);
        GameRoom room = new GameRoom(roomIds.incrementAndGet(), inviter, h, this);
        inviter.room = room;
        h.room = room;
        activeRooms++;
        LOG.info("room " + room.getId() + " created: " + inviter.getUsername() + " (X) vs " + h.getUsername() + " (O)");
        room.start();
        broadcastUsers();
    }

    public synchronized void decline(ClientHandler h, String inviterName) {
        String pair = key(inviterName) + ">" + key(h.getUsername());
        if (invites.remove(pair)) {
            ClientHandler inviter = online.get(key(inviterName));
            if (inviter != null) {
                inviter.send(new Message(Protocol.INVITE_DECLINED, h.getUsername()));
            }
        }
    }

    private void dropInvitesOf(ClientHandler h) {
        String k = key(h.getUsername());
        invites.removeIf(p -> p.startsWith(k + ">") || p.endsWith(">" + k));
    }

    public synchronized void move(ClientHandler h, int cell) throws ProtocolException {
        requireRoom(h).move(h, cell);
    }

    public synchronized void roomChat(ClientHandler h, String text) throws ProtocolException {
        requireRoom(h).chat(h, cleanText(text));
    }

    public synchronized void rematch(ClientHandler h, boolean yes) throws ProtocolException {
        requireRoom(h).rematch(h, yes);
    }

    public synchronized void leaveRoom(ClientHandler h) throws ProtocolException {
        requireRoom(h).leave(h);
    }

    private static GameRoom requireRoom(ClientHandler h) throws ProtocolException {
        if (h.room == null) {
            throw new ProtocolException("you are not in a game room");
        }
        return h.room;
    }

    /** Called by GameRoom (lock already held) when a room is closed. */
    void roomClosed(GameRoom room) {
        for (ClientHandler p : room.players()) {
            if (p.room == room) {
                p.room = null;
            }
        }
        activeRooms--;
        LOG.info("room " + room.getId() + " closed");
        broadcastUsers();
    }

    /** Called by GameRoom (lock already held) when a game ends. */
    void recordResult(String playerX, String playerO, String winner, String reason, String board) {
        try {
            matchDao.recordMatch(playerX, playerO, winner, reason, board);
        } catch (DataAccessException e) {
            LOG.log(Level.SEVERE, "could not save match " + playerX + " vs " + playerO, e);
        }
    }

    public Message leaderboardMessage() {
        List<String> rows = new ArrayList<>();
        for (UserRecord u : userDao.leaderboard(20)) {
            rows.add(u.getUsername() + ":" + u.getWins() + ":" + u.getLosses() + ":" + u.getDraws());
        }
        return new Message(Protocol.LEADERBOARD, rows);
    }

    public Message historyMessage(String username) {
        List<String> rows = new ArrayList<>();
        for (MatchRecord r : matchDao.history(username, 20)) {
            rows.add(r.getPlayedAt() + ";" + r.getOpponent() + ";" + r.getResult() + ";" + r.getEndReason());
        }
        return new Message(Protocol.HISTORY, rows);
    }

    private void broadcastUsers() {
        List<String> list = new ArrayList<>();
        for (ClientHandler h : online.values()) {
            list.add(h.getUsername() + ":" + (h.room == null ? Protocol.STATUS_LOBBY : Protocol.STATUS_PLAYING));
        }
        Message m = new Message(Protocol.USERS, list);
        for (ClientHandler h : online.values()) {
            h.send(m);
        }
    }

    private void broadcastInfo(String text, ClientHandler except) {
        Message m = new Message(Protocol.INFO, text);
        for (ClientHandler h : online.values()) {
            if (h != except) {
                h.send(m);
            }
        }
    }

    private static String cleanText(String text) throws ProtocolException {
        String t = text == null ? "" : text.replace('\n', ' ').replace('\r', ' ').trim();
        if (t.isEmpty()) {
            throw new ProtocolException("empty chat message");
        }
        if (t.length() > Protocol.MAX_CHAT_LENGTH) {
            t = t.substring(0, Protocol.MAX_CHAT_LENGTH);
        }
        return t;
    }

    // ---- read-only views used by tests and the server log ----

    public synchronized List<String> onlineUsers() {
        List<String> l = new ArrayList<>();
        for (ClientHandler h : online.values()) {
            l.add(h.getUsername());
        }
        return l;
    }

    public synchronized int activeRoomCount() {
        return activeRooms;
    }
}
