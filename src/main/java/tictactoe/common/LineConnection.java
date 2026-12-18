package tictactoe.common;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;

/**
 * Thin wrapper around a socket that reads and writes protocol lines in UTF-8.
 * Used by both server and client so the framing rules are in one place.
 */
public class LineConnection implements Closeable {

    private final Socket socket;
    private final BufferedReader in;
    private final BufferedWriter out;
    private final Object writeLock = new Object();
    private volatile boolean closed;

    public LineConnection(Socket socket) throws IOException {
        this.socket = socket;
        socket.setTcpNoDelay(true);
        this.in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        this.out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
    }

    /**
     * Reads one line. Returns null when the other side closed the connection.
     * Lines that are longer than the limit are rejected.
     */
    public String readLine() throws IOException {
        String line = in.readLine();
        if (line != null && line.length() > Protocol.MAX_LINE_LENGTH) {
            throw new LineTooLongException(line.length());
        }
        return line;
    }

    public void send(Message m) throws IOException {
        sendRaw(m.encode());
    }

    /** Sends a raw line. Normal code should use send(Message). */
    public void sendRaw(String line) throws IOException {
        synchronized (writeLock) {
            if (closed) {
                throw new SocketException("connection closed");
            }
            out.write(line);
            out.write('\n');
            out.flush();
        }
    }

    public void setReadTimeout(int ms) throws IOException {
        socket.setSoTimeout(ms);
    }

    public String remoteAddress() {
        return String.valueOf(socket.getRemoteSocketAddress());
    }

    public boolean isClosed() {
        return closed;
    }

    @Override
    public void close() {
        closed = true;
        try {
            socket.close();
        } catch (IOException ignored) {
            // closing anyway
        }
    }

    /** A line was longer than Protocol.MAX_LINE_LENGTH. */
    public static class LineTooLongException extends IOException {
        public LineTooLongException(int length) {
            super("line too long: " + length + " chars");
        }
    }
}
