package tictactoe.client;

import java.util.List;
import tictactoe.common.Board;
import tictactoe.common.Mark;

/**
 * Events from ClientSession to the user interface. All methods have empty
 * defaults so a listener (GUI, bot, test) only overrides what it needs.
 * They are called on the network thread; the Swing GUI moves them to the
 * Event Dispatch Thread itself.
 */
public interface SessionListener {
    default void onConnectionLost(String reason) { }
    default void onRegisterResult(boolean ok, String message) { }
    default void onLoginResult(boolean ok, String message) { }
    default void onUsersChanged(List<OnlineUser> users) { }
    default void onLobbyChat(String from, String text) { }
    default void onInfo(String text) { }
    default void onInvited(String from) { }
    default void onInviteResult(String text) { }
    default void onGameStart(String opponent, Mark myMark) { }
    default void onBoardChanged(Board board, boolean myTurn) { }
    default void onMoveRejected(String reason) { }
    default void onGameOver(String result, String reason, int[] line) { }
    default void onRoomChat(String from, String text) { }
    default void onRematchRequested(String from) { }
    default void onRoomClosed(String reason) { }
    default void onLeaderboard(List<String[]> rows) { }
    default void onHistory(List<String[]> rows) { }
    default void onError(String reason) { }
}
