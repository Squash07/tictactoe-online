package tictactoe.client;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Stub server for testing the client (designed by the server side, Fawwas).
 * It accepts one connection and lets the test send any line, read what the
 * client sent, go silent, or drop the connection.
 */
public class StubServer implements AutoCloseable {

    private final ServerSocket server;
    private Socket socket;
    private PrintWriter out;
    private final BlockingQueue<String> received = new LinkedBlockingQueue<>();

    public StubServer() throws IOException {
        server = new ServerSocket(0);
    }

    public int getPort() {
        return server.getLocalPort();
    }

    /** Waits for the client to connect and starts collecting its lines. */
    public void accept() throws IOException {
        server.setSoTimeout(5000);
        socket = server.accept();
        out = new PrintWriter(socket.getOutputStream(), true, StandardCharsets.UTF_8);
        BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        Thread t = new Thread(() -> {
            try {
                String line;
                while ((line = in.readLine()) != null) {
                    received.add(line);
                }
            } catch (IOException ignored) {
                // test finished or connection dropped
            }
        }, "stub-server-reader");
        t.setDaemon(true);
        t.start();
    }

    public void sendLine(String line) {
        out.print(line + "\n");
        out.flush();
    }

    /** Next line the client sent, or null after the timeout. */
    public String nextLine(long ms) throws InterruptedException {
        return received.poll(ms, TimeUnit.MILLISECONDS);
    }

    /** Waits for a line that starts with the prefix. */
    public String expect(String prefix) throws InterruptedException {
        long until = System.currentTimeMillis() + 3000;
        while (System.currentTimeMillis() < until) {
            String l = nextLine(100);
            if (l != null && l.startsWith(prefix)) {
                return l;
            }
        }
        return null;
    }

    /** Closes the client connection (server crashed / shut down). */
    public void dropClient() throws IOException {
        socket.close();
    }

    @Override
    public void close() throws IOException {
        if (socket != null) {
            socket.close();
        }
        server.close();
    }
}
