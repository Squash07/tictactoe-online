package tictactoe.client;

import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import javax.imageio.ImageIO;
import javax.swing.JDialog;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import tictactoe.server.GameServer;
import tictactoe.server.ServerConfig;
import tictactoe.server.StubClient;

/**
 * Not a unit test: drives two real client windows against a real server and
 * saves screenshots for the user documentation. Run it on a desktop or under
 * Xvfb:  xvfb-run -s "-screen 0 1800x700x24" java -cp ... tictactoe.client.GuiScreenshotTour docs/screenshots
 */
public final class GuiScreenshotTour {

    private static Robot robot;
    private static File outDir;

    public static void main(String[] args) throws Exception {
        outDir = new File(args.length > 0 ? args[0] : "docs/screenshots");
        outDir.mkdirs();
        UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
        robot = new Robot();
        Path dbDir = Files.createTempDirectory("tour");
        String db = dbDir.resolve("tour.db").toString();
        GameServer server = new GameServer(new ServerConfig().port(0).dbPath(db));
        server.start();
        int port = server.getPort();

        // some history so the leaderboard is not empty
        BotClient c1 = new BotClient("carol", "pw1234", null, 6);
        BotClient c2 = new BotClient("dave", "pw1234", "carol", 6);
        Thread t = new Thread(() -> {
            try {
                c1.run("localhost", port, 30);
            } catch (Exception e) {
                e.printStackTrace();
            }
        });
        t.start();
        c2.run("localhost", port, 30);
        t.join();
        new StubClient(port).login("alice").send("LOGOUT");
        new StubClient(port).login("bob").send("LOGOUT");
        Thread.sleep(300);

        MainFrame a = onEdt(() -> new MainFrame("localhost", port));
        MainFrame b = onEdt(() -> new MainFrame("localhost", port));
        onEdt(() -> {
            a.setBounds(0, 0, 840, 580);
            b.setBounds(900, 0, 840, 580);
            a.setVisible(true);
            b.setVisible(true);
            return null;
        });
        onEdt(() -> {
            a.loginPanel.userField.setText("alice");
            a.loginPanel.passField.setText("pw1234");
            b.loginPanel.userField.setText("bob");
            b.loginPanel.passField.setText("pw1234");
            return null;
        });
        shot(a, "01_login.png");

        onEdt(() -> {
            a.loginPanel.loginButton.doClick();
            return null;
        });
        waitFor(() -> a.getSession().getState() == ClientSession.State.LOBBY);
        onEdt(() -> {
            b.loginPanel.loginButton.doClick();
            return null;
        });
        waitFor(() -> b.getSession().getState() == ClientSession.State.LOBBY);
        Thread.sleep(300);
        onEdt(() -> {
            a.lobbyPanel.chatField.setText("Hi everyone");
            a.lobbyPanel.sendButton.doClick();
            return null;
        });
        Thread.sleep(200);
        onEdt(() -> {
            b.lobbyPanel.chatField.setText("hello alice, want to play a game?");
            b.lobbyPanel.sendButton.doClick();
            return null;
        });
        Thread.sleep(300);
        onEdt(() -> {
            for (int i = 0; i < a.lobbyPanel.usersModel.size(); i++) {
                if (a.lobbyPanel.usersModel.get(i).getName().equals("bob")) {
                    a.lobbyPanel.usersList.setSelectedIndex(i);
                }
            }
            return null;
        });
        shot(a, "02_lobby.png");

        onEdt(() -> {
            a.lobbyPanel.inviteButton.doClick();
            return null;
        });
        waitFor(() -> !b.lobbyPanel.getInviteDialogs().isEmpty());
        Thread.sleep(400);
        shot(b, "03_invite.png");
        onEdt(() -> {
            JDialog d = b.lobbyPanel.getInviteDialogs().get(0);
            ((JOptionPane) d.getContentPane().getComponent(0)).setValue("Accept");
            return null;
        });
        waitFor(() -> a.getSession().getState() == ClientSession.State.IN_ROOM
                && b.getSession().getState() == ClientSession.State.IN_ROOM);
        Thread.sleep(300);

        int[][] moves = {{0, 4}, {1, 0}, {0, 2}, {1, 6}};   // {player, cell}
        for (int[] m : moves) {
            MainFrame f = m[0] == 0 ? a : b;
            waitFor(() -> f.getSession().isMyTurn());
            onEdt(() -> {
                f.gamePanel.cells[m[1]].doClick();
                return null;
            });
            Thread.sleep(150);
        }
        onEdt(() -> {
            a.gamePanel.chatField.setText("nice block");
            a.gamePanel.sendButton.doClick();
            return null;
        });
        Thread.sleep(150);
        onEdt(() -> {
            b.gamePanel.chatField.setText("thanks, your turn");
            b.gamePanel.sendButton.doClick();
            return null;
        });
        waitFor(() -> a.getSession().isMyTurn());
        Thread.sleep(300);
        shot(a, "04_game.png");
        for (int[] m : new int[][] {{0, 3}, {1, 8}, {0, 5}}) {
            MainFrame f = m[0] == 0 ? a : b;
            waitFor(() -> f.getSession().isMyTurn());
            onEdt(() -> {
                f.gamePanel.cells[m[1]].doClick();
                return null;
            });
            Thread.sleep(150);
        }
        waitFor(() -> a.getSession().isGameOver() && b.getSession().isGameOver());
        Thread.sleep(300);
        shot(a, "05_win.png");
        shot(b, "06_lose.png");

        onEdt(() -> {
            b.gamePanel.rematchButton.doClick();
            return null;
        });
        waitFor(() -> a.gamePanel.getRematchDialog() != null);
        Thread.sleep(400);
        shot(a, "07_rematch.png");
        onEdt(() -> {
            ((JOptionPane) a.gamePanel.getRematchDialog().getContentPane().getComponent(0)).setValue("No");
            return null;
        });
        waitFor(() -> a.getSession().getState() == ClientSession.State.LOBBY);
        Thread.sleep(300);
        shot(a, "08_room_closed.png");

        onEdt(() -> {
            a.lobbyPanel.leaderboardButton.doClick();
            return null;
        });
        waitFor(() -> a.lobbyPanel.lastTableDialog != null && a.lobbyPanel.lastTableDialog.isShowing());
        Thread.sleep(400);
        shotWindow(a.lobbyPanel.lastTableDialog, "09_leaderboard.png");
        onEdt(() -> {
            a.lobbyPanel.lastTableDialog.dispose();
            a.lobbyPanel.lastTableDialog = null;
            a.lobbyPanel.historyButton.doClick();
            return null;
        });
        waitFor(() -> a.lobbyPanel.lastTableDialog != null && a.lobbyPanel.lastTableDialog.isShowing());
        Thread.sleep(400);
        shotWindow(a.lobbyPanel.lastTableDialog, "10_history.png");
        onEdt(() -> {
            a.lobbyPanel.lastTableDialog.dispose();
            return null;
        });

        // client down: bob's window is closed in the middle of a game
        onEdt(() -> {
            b.lobbyPanel.usersList.clearSelection();
            for (int i = 0; i < b.lobbyPanel.usersModel.size(); i++) {
                if (b.lobbyPanel.usersModel.get(i).getName().equals("alice")) {
                    b.lobbyPanel.usersList.setSelectedIndex(i);
                }
            }
            b.lobbyPanel.inviteButton.doClick();
            return null;
        });
        waitFor(() -> !a.lobbyPanel.getInviteDialogs().isEmpty());
        onEdt(() -> {
            ((JOptionPane) a.lobbyPanel.getInviteDialogs().get(0).getContentPane().getComponent(0)).setValue("Accept");
            return null;
        });
        waitFor(() -> a.getSession().getState() == ClientSession.State.IN_ROOM);
        waitFor(() -> b.getSession().isMyTurn());
        onEdt(() -> {
            b.gamePanel.cells[4].doClick();
            return null;
        });
        Thread.sleep(300);
        // simulate a crash: close the socket without LOGOUT
        java.lang.reflect.Field f = ClientSession.class.getDeclaredField("connection");
        f.setAccessible(true);
        ServerConnection conn = (ServerConnection) f.get(b.getSession());
        java.lang.reflect.Field cf = ServerConnection.class.getDeclaredField("conn");
        cf.setAccessible(true);
        ((tictactoe.common.LineConnection) cf.get(conn)).close();
        waitFor(() -> a.getSession().getState() == ClientSession.State.LOBBY);
        Thread.sleep(400);
        shot(a, "11_opponent_disconnected.png");
        onEdt(() -> {
            closeOptionDialogs(b);
            b.setVisible(false);
            return null;
        });

        // server down
        server.stop();
        waitFor(() -> a.getSession().getState() == ClientSession.State.DISCONNECTED);
        Thread.sleep(600);
        shotArea(a, "12_server_down.png");
        onEdt(() -> {
            closeOptionDialogs(a);
            return null;
        });
        Thread.sleep(300);
        shot(a, "13_reconnect_button.png");
        // Reconnect while the server is still down: clear message, button stays
        onEdt(() -> {
            a.loginPanel.reconnectButton.doClick();
            return null;
        });
        waitFor(() -> a.loginPanel.getStatusText().startsWith("Cannot connect"));
        waitFor(() -> a.loginPanel.reconnectButton.isVisible() && a.loginPanel.reconnectButton.isEnabled());
        Thread.sleep(300);
        shot(a, "13b_reconnect_failed.png");
        GameServer server2 = new GameServer(new ServerConfig().port(port).dbPath(db));
        server2.start();
        onEdt(() -> {
            a.loginPanel.reconnectButton.doClick();
            return null;
        });
        waitFor(() -> a.getSession().getState() == ClientSession.State.LOBBY);
        Thread.sleep(400);
        shot(a, "14_reconnected.png");
        server2.stop();
        System.out.println("screenshots written to " + outDir);
        System.exit(0);
    }

    private static void closeOptionDialogs(MainFrame f) {
        for (Window w : f.getOwnedWindows()) {
            if (w instanceof JDialog && w.isShowing()) {
                w.dispose();
            }
        }
    }

    private static <T> T onEdt(Callable<T> c) throws Exception {
        AtomicReference<T> r = new AtomicReference<>();
        AtomicReference<Exception> err = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                r.set(c.call());
            } catch (Exception e) {
                err.set(e);
            }
        });
        if (err.get() != null) {
            throw err.get();
        }
        return r.get();
    }

    private static void waitFor(java.util.function.BooleanSupplier cond) throws Exception {
        long until = System.currentTimeMillis() + 10000;
        while (System.currentTimeMillis() < until) {
            boolean[] ok = new boolean[1];
            SwingUtilities.invokeAndWait(() -> ok[0] = cond.getAsBoolean());
            if (ok[0]) {
                return;
            }
            Thread.sleep(50);
        }
        throw new IllegalStateException("timeout in screenshot tour");
    }

    private static void shot(Window w, String name) throws Exception {
        robot.waitForIdle();
        Thread.sleep(200);
        Rectangle r = onEdt(w::getBounds);
        save(robot.createScreenCapture(r), name);
    }

    private static void shotWindow(Window w, String name) throws Exception {
        shot(w, name);
    }

    /** Frame plus any dialog on top of it. */
    private static void shotArea(Window w, String name) throws Exception {
        shot(w, name);
    }

    private static void save(BufferedImage img, String name) throws Exception {
        ImageIO.write(img, "png", new File(outDir, name));
        System.out.println("saved " + name);
    }
}
