package tictactoe.server;

import java.io.IOException;
import java.net.BindException;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;
import tictactoe.common.LineConnection;
import tictactoe.common.Message;
import tictactoe.common.Protocol;

/**
 * The server: accepts connections, gives every client its own handler
 * thread, and runs the heartbeat that detects dead clients.
 */
public class GameServer {

    private static final Logger LOG = Logger.getLogger(GameServer.class.getName());

    private final ServerConfig config;
    private final Database database;
    private final Lobby lobby;
    private final Set<ClientHandler> clients = ConcurrentHashMap.newKeySet();
    private final AtomicInteger threadIds = new AtomicInteger();
    private final ExecutorService clientPool;
    private final ScheduledExecutorService heartbeat;
    private ServerSocket serverSocket;
    private Thread acceptThread;
    private volatile boolean running;

    public GameServer(ServerConfig config) {
        this.config = config;
        this.database = new Database(config.getDbPath());
        this.lobby = new Lobby(new UserDao(database), new MatchDao(database));
        this.clientPool = Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "client-" + threadIds.incrementAndGet());
            t.setDaemon(true);
            return t;
        });
        this.heartbeat = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "heartbeat");
            t.setDaemon(true);
            return t;
        });
    }

    /**
     * Opens the port and starts accepting clients in the background.
     *
     * @throws BindException if the port is already used
     */
    public synchronized void start() throws IOException {
        if (running) {
            return;
        }
        try {
            serverSocket = new ServerSocket(config.getPort());
        } catch (BindException e) {
            LOG.severe("port " + config.getPort() + " is already in use");
            database.close();
            throw e;
        }
        running = true;
        acceptThread = new Thread(this::acceptLoop, "accept");
        acceptThread.start();
        int period = config.getPingIntervalMs();
        heartbeat.scheduleAtFixedRate(this::heartbeatTick, period, period, TimeUnit.MILLISECONDS);
        LOG.info("server listening on port " + getPort());
    }

    private void acceptLoop() {
        while (running) {
            try {
                Socket s = serverSocket.accept();
                if (clients.size() >= config.getMaxClients()) {
                    LOG.warning("refusing " + s.getRemoteSocketAddress() + ": server full");
                    try (LineConnection c = new LineConnection(s)) {
                        c.send(new Message(Protocol.BYE, "server full"));
                    }
                    continue;
                }
                ClientHandler h = new ClientHandler(new LineConnection(s), lobby, this);
                clients.add(h);
                clientPool.execute(h);
            } catch (SocketException e) {
                if (running) {
                    LOG.log(Level.WARNING, "accept failed", e);
                }
            } catch (IOException e) {
                LOG.log(Level.WARNING, "accept failed", e);
            }
        }
    }

    /** Sends PING to everyone and drops clients that have been silent too long. */
    void heartbeatTick() {
        long now = System.currentTimeMillis();
        for (ClientHandler h : clients) {
            try {
                if (now - h.getLastSeen() > config.getHeartbeatTimeoutMs()) {
                    LOG.warning("heartbeat timeout for " + h.describe()
                            + " (silent " + (now - h.getLastSeen()) + " ms)");
                    h.disconnect("heartbeat timeout");
                } else {
                    h.send(new Message(Protocol.PING));
                }
            } catch (RuntimeException e) {
                LOG.log(Level.WARNING, "heartbeat error for " + h.describe(), e);
            }
        }
    }

    void removeClient(ClientHandler h) {
        clients.remove(h);
    }

    public int getPort() {
        return serverSocket == null ? config.getPort() : serverSocket.getLocalPort();
    }

    public Lobby getLobby() {
        return lobby;
    }

    public int connectedCount() {
        return clients.size();
    }

    public boolean isRunning() {
        return running;
    }

    /** Tells every client that the server stops, then closes everything. */
    public synchronized void stop() {
        if (!running) {
            return;
        }
        running = false;
        LOG.info("server stopping");
        try {
            serverSocket.close();
        } catch (IOException ignored) {
            // already closed
        }
        lobby.shutdown();
        for (ClientHandler h : clients) {
            h.sendNow(new Message(Protocol.BYE, "server shutting down"));
        }
        for (ClientHandler h : clients) {
            h.disconnect("server shutdown");
        }
        heartbeat.shutdownNow();
        clientPool.shutdownNow();
        try {
            if (acceptThread != null) {
                acceptThread.join(2000);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        database.close();
        LOG.info("server stopped");
    }
}
