package tictactoe.server;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import tictactoe.common.Message;
import tictactoe.common.ProtocolException;

/**
 * Stub client for testing the server (designed by the client side, Shine).
 * It is a bare socket that sends exact protocol lines and reads the answers,
 * without any of the real client code, so the server is tested on its own.
 */
public class StubClient implements AutoCloseable {

    private final Socket socket;
    private final BufferedReader in;
    private final PrintWriter out;
    private final List<Message> seen = new ArrayList<>();
    private volatile boolean answerPing = true;
    /** lines from the server; a background thread reads them and answers PING at once */
    private final BlockingQueue<String> lines = new LinkedBlockingQueue<>();
    private static final String EOF = "\u0000EOF";
    private volatile long closedAt;

    public StubClient(int port) throws IOException {
        socket = new Socket("localhost", port);
        in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        out = new PrintWriter(socket.getOutputStream(), true, StandardCharsets.UTF_8);
        Thread t = new Thread(this::readLoop, "stub-client-reader");
        t.setDaemon(true);
        t.start();
    }

    private void readLoop() {
        try {
            String line;
            while ((line = in.readLine()) != null) {
                if (line.equals("PING")) {
                    if (answerPing) {
                        sendRaw("PONG");
                    }
                    continue;
                }
                lines.add(line);
            }
        } catch (IOException ignored) {
            // connection ended
        }
        closedAt = System.currentTimeMillis();
        lines.add(EOF);
    }

    public void setAnswerPing(boolean b) {
        answerPing = b;
    }

    public void sendRaw(String line) {
        out.print(line + "\n");
        out.flush();
    }

    public void send(String command, String... args) {
        sendRaw(new Message(command, args).encode());
    }

    /** Next message from the server (PING is answered and skipped). Null on EOF. */
    public Message next() throws IOException {
        String line;
        try {
            line = lines.poll(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            throw new IOException("interrupted");
        }
        if (line == null) {
            throw new SocketTimeoutException("no message within 5 s");
        }
        if (line == EOF) {
            lines.add(EOF);
            return null;
        }
        Message m;
        try {
            m = Message.decode(line);
        } catch (ProtocolException e) {
            throw new IOException("server sent malformed line: " + line);
        }
        seen.add(m);
        return m;
    }

    /** Reads until a message with this command arrives; fails after the timeout. */
    public Message waitFor(String command) throws IOException {
        long until = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < until) {
            Message m;
            try {
                m = next();
            } catch (SocketTimeoutException e) {
                break;
            }
            if (m == null) {
                throw new IOException("connection closed while waiting for " + command + ", seen: " + seen);
            }
            if (m.getCommand().equals(command)) {
                return m;
            }
        }
        throw new IOException("timeout waiting for " + command + ", seen: " + seen);
    }

    /** Waits until the server closes the socket; returns the time it took. */
    public long waitForClose(int timeoutMs) throws IOException {
        long start = System.currentTimeMillis();
        while (closedAt == 0 && System.currentTimeMillis() - start < timeoutMs) {
            try {
                Thread.sleep(5);
            } catch (InterruptedException e) {
                throw new IOException("interrupted");
            }
        }
        if (closedAt == 0) {
            throw new IOException("server did not close the connection");
        }
        return closedAt - start;
    }

    /** Registers (if needed) and logs in. */
    public StubClient login(String user) throws IOException {
        send("REGISTER", user, "pw1234");
        Message r = next();
        while (!r.getCommand().startsWith("REGISTER")) {
            r = next();
        }
        send("LOGIN", user, "pw1234");
        waitFor("LOGIN_OK");
        return this;
    }

    public List<Message> getSeen() {
        return seen;
    }

    /** Kills the connection without LOGOUT, like a crashed client. */
    public void crash() throws IOException {
        socket.setSoLinger(true, 0);
        socket.close();
    }

    @Override
    public void close() {
        try {
            socket.close();
        } catch (IOException ignored) {
            // test cleanup
        }
    }
}
