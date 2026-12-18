package tictactoe.server;

import tictactoe.common.Protocol;

/** Settings of one server instance. Tests use short heartbeat times. */
public final class ServerConfig {
    private int port = Protocol.DEFAULT_PORT;
    private String dbPath = "tictactoe.db";
    private int pingIntervalMs = Protocol.PING_INTERVAL_MS;
    private int heartbeatTimeoutMs = Protocol.HEARTBEAT_TIMEOUT_MS;
    private int maxClients = 200;

    public int getPort() { return port; }
    public ServerConfig port(int p) { this.port = p; return this; }

    public String getDbPath() { return dbPath; }
    public ServerConfig dbPath(String p) { this.dbPath = p; return this; }

    public int getPingIntervalMs() { return pingIntervalMs; }
    public ServerConfig pingIntervalMs(int ms) { this.pingIntervalMs = ms; return this; }

    public int getHeartbeatTimeoutMs() { return heartbeatTimeoutMs; }
    public ServerConfig heartbeatTimeoutMs(int ms) { this.heartbeatTimeoutMs = ms; return this; }

    public int getMaxClients() { return maxClients; }
    public ServerConfig maxClients(int n) { this.maxClients = n; return this; }
}
