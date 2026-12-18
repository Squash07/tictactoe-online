package tictactoe.client;

import tictactoe.common.Message;

/** Callbacks of ServerConnection. Both are called on the reader thread. */
public interface ConnectionListener {
    void onMessage(Message m);

    /** Called exactly once when the connection ends for any reason. */
    void onDisconnected(String reason);
}
