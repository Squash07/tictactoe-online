package tictactoe.server;

import java.util.List;
import tictactoe.common.Board;
import tictactoe.common.IllegalMoveException;
import tictactoe.common.Mark;
import tictactoe.common.Message;
import tictactoe.common.Protocol;
import tictactoe.common.ProtocolException;

/**
 * A game between two players. The server-side Board is the only place where
 * moves are checked, so a modified client cannot cheat. All methods are
 * called by Lobby while it holds the lobby lock.
 */
class GameRoom {

    private final int id;
    private final Lobby lobby;
    private ClientHandler playerX;
    private ClientHandler playerO;
    private final Board board = new Board();
    private boolean active;
    private boolean closed;
    private boolean rematchX;
    private boolean rematchO;

    GameRoom(int id, ClientHandler playerX, ClientHandler playerO, Lobby lobby) {
        this.id = id;
        this.playerX = playerX;
        this.playerO = playerO;
        this.lobby = lobby;
    }

    int getId() {
        return id;
    }

    List<ClientHandler> players() {
        return List.of(playerX, playerO);
    }

    void start() {
        board.reset();
        active = true;
        rematchX = false;
        rematchO = false;
        playerX.send(new Message(Protocol.GAME_START, String.valueOf(id), playerO.getUsername(), "X"));
        playerO.send(new Message(Protocol.GAME_START, String.valueOf(id), playerX.getUsername(), "O"));
        sendBoard();
    }

    private Mark markOf(ClientHandler h) {
        return h == playerX ? Mark.X : Mark.O;
    }

    private ClientHandler other(ClientHandler h) {
        return h == playerX ? playerO : playerX;
    }

    void move(ClientHandler h, int cell) {
        if (!active) {
            h.send(new Message(Protocol.MOVE_FAIL, "the game is over"));
            return;
        }
        try {
            board.play(markOf(h), cell);
        } catch (IllegalMoveException e) {
            h.send(new Message(Protocol.MOVE_FAIL, e.getMessage()));
            return;
        }
        sendBoard();
        if (board.isOver()) {
            Mark w = board.winner();
            if (w == Mark.EMPTY) {
                finish(null, Protocol.REASON_FULL);
            } else {
                finish(w == Mark.X ? playerX : playerO, Protocol.REASON_LINE);
            }
        }
    }

    private void sendBoard() {
        String turn = board.isOver() ? "-" : String.valueOf(board.getTurn().symbol());
        Message m = new Message(Protocol.BOARD, board.encode(), turn);
        playerX.send(m);
        playerO.send(m);
    }

    /** Ends the current game. winner == null means draw. */
    private void finish(ClientHandler winner, String reason) {
        active = false;
        String line = "-";
        int[] l = board.winningLine();
        if (l != null && Protocol.REASON_LINE.equals(reason)) {
            line = l[0] + "," + l[1] + "," + l[2];
        }
        for (ClientHandler p : players()) {
            String result;
            if (winner == null) {
                result = Protocol.RESULT_DRAW;
            } else {
                result = winner == p ? Protocol.RESULT_WIN : Protocol.RESULT_LOSE;
            }
            p.send(new Message(Protocol.GAME_OVER, result, reason, line));
        }
        lobby.recordResult(playerX.getUsername(), playerO.getUsername(),
                winner == null ? null : winner.getUsername(), reason, board.encode());
    }

    void chat(ClientHandler from, String text) {
        Message m = new Message(Protocol.ROOM_CHAT_MSG, from.getUsername(), text);
        playerX.send(m);
        playerO.send(m);
    }

    void rematch(ClientHandler h, boolean yes) throws ProtocolException {
        if (active) {
            throw new ProtocolException("the game is still running");
        }
        if (!yes) {
            close(h.getUsername() + " does not want a rematch");
            return;
        }
        if (h == playerX) {
            rematchX = true;
        } else {
            rematchO = true;
        }
        if (rematchX && rematchO) {
            // swap marks so the other player starts this time
            ClientHandler t = playerX;
            playerX = playerO;
            playerO = t;
            start();
        } else {
            other(h).send(new Message(Protocol.REMATCH_REQ, h.getUsername()));
        }
    }

    void leave(ClientHandler h) {
        if (active) {
            finish(other(h), Protocol.REASON_LEFT);
        }
        close(h.getUsername() + " left the room");
    }

    /** The player disconnected (socket error, heartbeat timeout or logout). */
    void playerGone(ClientHandler h) {
        if (active) {
            finish(other(h), Protocol.REASON_FORFEIT);
        }
        close(h.getUsername() + " disconnected");
    }

    private void close(String reason) {
        if (closed) {
            return;
        }
        closed = true;
        active = false;
        Message m = new Message(Protocol.ROOM_CLOSED, reason);
        playerX.send(m);
        playerO.send(m);
        lobby.roomClosed(this);
    }
}
