package tictactoe.client;

import java.awt.CardLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.util.List;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import tictactoe.common.Board;
import tictactoe.common.Mark;

/**
 * Main window. Shows one of three screens (login, lobby, game) with a
 * CardLayout and forwards session events to the visible screen. Every
 * session event is moved to the Swing Event Dispatch Thread first.
 */
public class MainFrame extends JFrame implements SessionListener {

    static final String LOGIN = "login";
    static final String LOBBY = "lobby";
    static final String GAME = "game";

    private final ClientSession session = new ClientSession();
    private final CardLayout cards = new CardLayout();
    private final JPanel root = new JPanel(cards);
    final LoginPanel loginPanel;
    final LobbyPanel lobbyPanel;
    final GamePanel gamePanel;
    private String host;
    private int port;
    private String current = LOGIN;
    private boolean reconnecting;

    public MainFrame(String host, int port) {
        super("Tic-Tac-Toe Online");
        this.host = host;
        this.port = port;
        session.addListener(this);
        loginPanel = new LoginPanel(this, host, port);
        lobbyPanel = new LobbyPanel(this, session);
        gamePanel = new GamePanel(this, session);
        root.add(loginPanel, LOGIN);
        root.add(lobbyPanel, LOBBY);
        root.add(gamePanel, GAME);
        setContentPane(root);
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                if (session.isConnected()) {
                    session.logout();
                }
                dispose();
            }
        });
        setSize(820, 560);
        setLocationByPlatform(true);
    }

    public ClientSession getSession() {
        return session;
    }

    void show(String card) {
        current = card;
        cards.show(root, card);
    }

    /**
     * Connects (if needed) in a background thread, then runs the action
     * (login or register). The GUI stays responsive while connecting.
     */
    void connectThen(String h, int p, Runnable action) {
        this.host = h;
        this.port = p;
        loginPanel.setBusy(true, "Connecting to " + h + ":" + p + " ...");
        new SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() {
                try {
                    session.connect(h, p);
                    return null;
                } catch (IOException e) {
                    return e.getMessage();
                }
            }

            @Override
            protected void done() {
                String err;
                try {
                    err = get();
                } catch (Exception e) {
                    err = e.getMessage();
                }
                if (err != null) {
                    reconnecting = false;
                    loginPanel.setBusy(false, err);
                    // keep the Reconnect button if an account was logged in before
                    loginPanel.showReconnect(session.getLastPassword() != null);
                } else {
                    action.run();
                }
            }
        }.execute();
    }

    /** Reconnects and logs in again with the last used account. */
    void reconnect() {
        String user = session.getUsername();
        String pass = session.getLastPassword();
        if (user == null || pass == null) {
            show(LOGIN);
            return;
        }
        reconnecting = true;
        connectThen(host, port, () -> session.login(user, pass));
    }

    void logout() {
        session.logout();
        lobbyPanel.clear();
        loginPanel.setBusy(false, "You have logged out.");
        loginPanel.showReconnect(false);
        show(LOGIN);
    }

    private static void ui(Runnable r) {
        if (SwingUtilities.isEventDispatchThread()) {
            r.run();
        } else {
            SwingUtilities.invokeLater(r);
        }
    }

    // ---------------------------------------------------------- events

    @Override
    public void onConnectionLost(String reason) {
        ui(() -> {
            reconnecting = false;
            lobbyPanel.clear();
            gamePanel.closeDialogs();
            show(LOGIN);
            loginPanel.setBusy(false, reason);
            loginPanel.showReconnect(session.getLastPassword() != null);
            int choice = JOptionPane.showOptionDialog(this,
                    reason + "\n\nYou can try to reconnect now, or later with the Reconnect button.",
                    "Connection lost", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE, null,
                    new Object[] {"Reconnect", "Close"}, "Reconnect");
            if (choice == 0) {
                reconnect();
            }
        });
    }

    @Override
    public void onRegisterResult(boolean ok, String message) {
        ui(() -> loginPanel.setBusy(false, ok ? message : "Register failed: " + message));
    }

    @Override
    public void onLoginResult(boolean ok, String message) {
        ui(() -> {
            if (ok) {
                loginPanel.setBusy(false, " ");
                loginPanel.showReconnect(false);
                lobbyPanel.setUser(session.getUsername(), message);
                setTitle("Tic-Tac-Toe Online - " + session.getUsername());
                show(LOBBY);
                if (reconnecting) {
                    lobbyPanel.appendChat("* Reconnected to the server.");
                }
            } else {
                loginPanel.setBusy(false, "Login failed: " + message);
            }
            reconnecting = false;
        });
    }

    @Override
    public void onUsersChanged(List<OnlineUser> users) {
        ui(() -> lobbyPanel.setUsers(users, session.getUsername()));
    }

    @Override
    public void onLobbyChat(String from, String text) {
        ui(() -> lobbyPanel.appendChat(from + ": " + text));
    }

    @Override
    public void onInfo(String text) {
        ui(() -> lobbyPanel.appendChat("* " + text));
    }

    @Override
    public void onInvited(String from) {
        ui(() -> lobbyPanel.showInvite(from));
    }

    @Override
    public void onInviteResult(String text) {
        ui(() -> lobbyPanel.setStatus(text));
    }

    @Override
    public void onGameStart(String opponent, Mark myMark) {
        ui(() -> {
            lobbyPanel.closeInviteDialogs();
            gamePanel.startGame(opponent, myMark);
            show(GAME);
        });
    }

    @Override
    public void onBoardChanged(Board board, boolean myTurn) {
        ui(() -> gamePanel.updateBoard(board, myTurn));
    }

    @Override
    public void onMoveRejected(String reason) {
        ui(() -> gamePanel.setStatus("Move rejected: " + reason));
    }

    @Override
    public void onGameOver(String result, String reason, int[] line) {
        ui(() -> gamePanel.gameOver(result, reason, line));
    }

    @Override
    public void onRoomChat(String from, String text) {
        ui(() -> gamePanel.appendChat(from + ": " + text));
    }

    @Override
    public void onRematchRequested(String from) {
        ui(() -> gamePanel.rematchRequested(from));
    }

    @Override
    public void onRoomClosed(String reason) {
        ui(() -> {
            gamePanel.closeDialogs();
            show(LOBBY);
            lobbyPanel.appendChat("* Game room closed: " + reason);
            lobbyPanel.setStatus("Back in the lobby. " + reason + ".");
            lobbyPanel.updateStats(session.getUsername(), session.getStatsText());
        });
    }

    @Override
    public void onLeaderboard(List<String[]> rows) {
        ui(() -> lobbyPanel.leaderboardArrived(rows));
    }

    @Override
    public void onHistory(List<String[]> rows) {
        ui(() -> lobbyPanel.historyArrived(rows));
    }

    @Override
    public void onError(String reason) {
        ui(() -> {
            if (GAME.equals(current)) {
                gamePanel.setStatus("Server: " + reason);
            } else if (LOBBY.equals(current)) {
                lobbyPanel.setStatus("Server: " + reason);
            } else {
                loginPanel.setBusy(false, "Server: " + reason);
            }
        });
    }
}
