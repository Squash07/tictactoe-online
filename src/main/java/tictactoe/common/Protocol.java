package tictactoe.common;

/**
 * Shared constants of the Tic-Tac-Toe protocol. Both the server and the
 * client only use these names, so this class is the "document interface"
 * between the two sides. See docs/PROTOCOL.md for the full table.
 */
public final class Protocol {

    private Protocol() {
    }

    public static final String VERSION = "1.0";
    public static final int DEFAULT_PORT = 5555;

    /** Server sends PING this often (ms). */
    public static final int PING_INTERVAL_MS = 5000;
    /** A peer that has been silent this long (ms) is considered dead. */
    public static final int HEARTBEAT_TIMEOUT_MS = 15000;

    public static final int MAX_LINE_LENGTH = 2048;
    public static final int MAX_CHAT_LENGTH = 300;

    // ---- client -> server ----
    public static final String REGISTER = "REGISTER";        // username, password
    public static final String LOGIN = "LOGIN";              // username, password
    public static final String LOGOUT = "LOGOUT";
    public static final String CHAT = "CHAT";                // text (lobby chat)
    public static final String INVITE = "INVITE";            // target username
    public static final String ACCEPT = "ACCEPT";            // inviter username
    public static final String DECLINE = "DECLINE";          // inviter username
    public static final String MOVE = "MOVE";                // cell 0..8
    public static final String ROOM_CHAT = "ROOM_CHAT";      // text
    public static final String REMATCH = "REMATCH";          // YES or NO
    public static final String LEAVE_ROOM = "LEAVE_ROOM";
    public static final String GET_LEADERBOARD = "GET_LEADERBOARD";
    public static final String GET_HISTORY = "GET_HISTORY";
    public static final String PONG = "PONG";                // answer to PING (both directions)

    // ---- server -> client ----
    public static final String HELLO = "HELLO";              // version
    public static final String REGISTER_OK = "REGISTER_OK";
    public static final String REGISTER_FAIL = "REGISTER_FAIL"; // reason
    public static final String LOGIN_OK = "LOGIN_OK";        // username, wins, losses, draws
    public static final String LOGIN_FAIL = "LOGIN_FAIL";    // reason
    public static final String USERS = "USERS";              // name:STATUS ... (one arg per user)
    public static final String CHAT_MSG = "CHAT_MSG";        // from, text
    public static final String INFO = "INFO";                // text for the user
    public static final String INVITE_SENT = "INVITE_SENT";  // target
    public static final String INVITED = "INVITED";          // inviter
    public static final String INVITE_DECLINED = "INVITE_DECLINED"; // target
    public static final String INVITE_FAIL = "INVITE_FAIL";  // reason
    public static final String GAME_START = "GAME_START";    // roomId, opponent, yourMark
    public static final String BOARD = "BOARD";              // 9 chars, mark to move
    public static final String MOVE_FAIL = "MOVE_FAIL";      // reason
    public static final String GAME_OVER = "GAME_OVER";      // WIN/LOSE/DRAW, reason, line
    public static final String ROOM_CHAT_MSG = "ROOM_CHAT_MSG"; // from, text
    public static final String REMATCH_REQ = "REMATCH_REQ";  // from
    public static final String ROOM_CLOSED = "ROOM_CLOSED";  // reason
    public static final String LEADERBOARD = "LEADERBOARD";  // name:w:l:d ...
    public static final String HISTORY = "HISTORY";          // when;opponent;result;reason ...
    public static final String ERROR = "ERROR";              // reason
    public static final String BYE = "BYE";                  // reason
    public static final String PING = "PING";

    // ---- values ----
    public static final String YES = "YES";
    public static final String NO = "NO";
    public static final String STATUS_LOBBY = "LOBBY";
    public static final String STATUS_PLAYING = "PLAYING";
    public static final String RESULT_WIN = "WIN";
    public static final String RESULT_LOSE = "LOSE";
    public static final String RESULT_DRAW = "DRAW";
    public static final String REASON_LINE = "LINE";
    public static final String REASON_FULL = "FULL";
    public static final String REASON_FORFEIT = "FORFEIT";  // opponent disconnected
    public static final String REASON_LEFT = "LEFT";        // opponent left the room
}
