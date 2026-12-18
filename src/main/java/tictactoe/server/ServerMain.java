package tictactoe.server;

import java.io.IOException;
import java.net.BindException;
import java.util.logging.FileHandler;
import java.util.logging.Formatter;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import tictactoe.common.Protocol;

/**
 * Entry point of server.jar.
 * Usage: java -jar server.jar [port] [database-file]
 */
public final class ServerMain {

    private ServerMain() {
    }

    public static void main(String[] args) {
        int port = Protocol.DEFAULT_PORT;
        String db = "tictactoe.db";
        try {
            if (args.length > 0) {
                port = Integer.parseInt(args[0]);
                if (port < 1 || port > 65535) {
                    throw new NumberFormatException();
                }
            }
            if (args.length > 1) {
                db = args[1];
            }
        } catch (NumberFormatException e) {
            System.err.println("Invalid port: " + args[0] + " (use 1-65535)");
            System.err.println("Usage: java -jar server.jar [port] [database-file]");
            System.exit(2);
        }
        setupLogging();
        Logger log = Logger.getLogger(ServerMain.class.getName());
        GameServer server;
        try {
            server = new GameServer(new ServerConfig().port(port).dbPath(db));
            server.start();
        } catch (BindException e) {
            System.err.println("Port " + port + " is already in use. Stop the other program or start with another port,"
                    + " e.g. java -jar server.jar 6000");
            System.exit(1);
            return;
        } catch (DataAccessException e) {
            System.err.println("Cannot open database: " + e.getMessage());
            System.exit(1);
            return;
        } catch (IOException e) {
            System.err.println("Cannot start server: " + e.getMessage());
            System.exit(1);
            return;
        }
        GameServer s = server;
        Runtime.getRuntime().addShutdownHook(new Thread(s::stop, "shutdown"));
        log.info("Tic-Tac-Toe server " + Protocol.VERSION + " started on port " + s.getPort()
                + ", database " + db + ". Press Ctrl+C to stop.");
    }

    static void setupLogging() {
        Logger root = Logger.getLogger("");
        Formatter f = new Formatter() {
            private final DateTimeFormatter fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS")
                    .withZone(ZoneId.systemDefault());

            @Override
            public String format(LogRecord r) {
                String s = fmt.format(Instant.ofEpochMilli(r.getMillis())) + " " + r.getLevel() + " ["
                        + Thread.currentThread().getName() + "] " + r.getLoggerName().replace("tictactoe.", "")
                        + ": " + formatMessage(r) + System.lineSeparator();
                if (r.getThrown() != null) {
                    s += "    " + r.getThrown() + System.lineSeparator();
                }
                return s;
            }
        };
        for (java.util.logging.Handler h : root.getHandlers()) {
            h.setFormatter(f);
        }
        try {
            FileHandler fh = new FileHandler("server.log", true);
            fh.setFormatter(f);
            root.addHandler(fh);
        } catch (IOException e) {
            System.err.println("Cannot write server.log, logging to console only: " + e.getMessage());
        }
        root.setLevel(Level.INFO);
    }
}
