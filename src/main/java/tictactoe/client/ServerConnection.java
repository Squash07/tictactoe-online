package tictactoe.client;

import java.io.IOException;
import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.concurrent.atomic.AtomicBoolean;
import tictactoe.common.LineConnection;
import tictactoe.common.Message;
import tictactoe.common.Protocol;
import tictactoe.common.ProtocolException;

/**
 * Client side of the socket. A background reader thread passes every
 * message to the listener. The client notices that the server is down in
 * three ways: the socket is closed (readLine returns null), a read/write
 * fails, or nothing arrives for longer than the heartbeat timeout
 * (the server sends PING every 5 s, so silence means it is gone).
 */
public class ServerConnection {

    public static final int CONNECT_TIMEOUT_MS = 5000;

    private final LineConnection conn;
    private final ConnectionListener listener;
    private final AtomicBoolean closed = new AtomicBoolean();
    private volatile long lastReceived = System.currentTimeMillis();
    private volatile String closeReason;

    private ServerConnection(LineConnection conn, ConnectionListener listener) {
        this.conn = conn;
        this.listener = listener;
    }

    /**
     * Connects and starts the reader thread.
     *
     * @throws IOException with a message that can be shown to the user
     */
    public static ServerConnection connect(String host, int port, ConnectionListener listener) throws IOException {
        return connect(host, port, listener, Protocol.HEARTBEAT_TIMEOUT_MS);
    }

    public static ServerConnection connect(String host, int port, ConnectionListener listener,
                                           int silenceTimeoutMs) throws IOException {
        Socket s = new Socket();
        try {
            s.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MS);
        } catch (UnknownHostException e) {
            s.close();
            throw new IOException("Unknown host: " + host, e);
        } catch (ConnectException e) {
            s.close();
            throw new IOException("Cannot connect to " + host + ":" + port + ". Is the server running?", e);
        } catch (SocketTimeoutException e) {
            s.close();
            throw new IOException("Connection to " + host + ":" + port + " timed out", e);
        } catch (IOException e) {
            s.close();
            throw new IOException("Cannot connect to " + host + ":" + port + ": " + e.getMessage(), e);
        }
        LineConnection lc = new LineConnection(s);
        lc.setReadTimeout(silenceTimeoutMs);
        ServerConnection sc = new ServerConnection(lc, listener);
        Thread t = new Thread(sc::readLoop, "server-reader");
        t.setDaemon(true);
        t.start();
        return sc;
    }

    private void readLoop() {
        String reason = "The server closed the connection";
        try {
            String line;
            while ((line = conn.readLine()) != null) {
                lastReceived = System.currentTimeMillis();
                Message m;
                try {
                    m = Message.decode(line);
                } catch (ProtocolException e) {
                    // a broken line is ignored, the connection stays usable
                    System.err.println("ignoring malformed message from server: " + e.getMessage());
                    continue;
                }
                if (Protocol.PING.equals(m.getCommand())) {
                    send(new Message(Protocol.PONG));
                    continue;
                }
                if (Protocol.BYE.equals(m.getCommand())) {
                    reason = "Server: " + (m.argCount() > 0 ? m.getArgs().get(0) : "bye");
                    closeReason = reason;
                }
                try {
                    listener.onMessage(m);
                } catch (RuntimeException e) {
                    System.err.println("error while handling " + m.getCommand() + ": " + e);
                }
            }
        } catch (SocketTimeoutException e) {
            reason = "The server is not responding (no data for "
                    + (System.currentTimeMillis() - lastReceived) / 1000 + " s)";
        } catch (SocketException e) {
            reason = closed.get() ? "Disconnected" : "Connection to the server was lost (" + e.getMessage() + ")";
        } catch (IOException e) {
            reason = "Connection error: " + e.getMessage();
        }
        if (closeReason != null) {
            reason = closeReason;
        }
        finish(reason);
    }

    /** Sends a message. Returns false if the connection is gone. */
    public boolean send(Message m) {
        if (closed.get()) {
            return false;
        }
        try {
            conn.send(m);
            return true;
        } catch (IOException e) {
            close("Connection to the server was lost while sending (" + e.getMessage() + ")");
            return false;
        }
    }

    /** Closes the connection on purpose (logout). */
    public void close(String reason) {
        closeReason = reason;
        finish(reason);
    }

    private void finish(String reason) {
        conn.close();
        if (closed.compareAndSet(false, true)) {
            listener.onDisconnected(reason);
        }
    }

    public boolean isConnected() {
        return !closed.get();
    }

    public long getLastReceived() {
        return lastReceived;
    }
}
