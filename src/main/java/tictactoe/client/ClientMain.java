package tictactoe.client;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import tictactoe.common.Protocol;

/**
 * Entry point of client.jar.
 * Usage: java -jar client.jar [host] [port]
 */
public final class ClientMain {

    private ClientMain() {
    }

    public static void main(String[] args) {
        String host = args.length > 0 ? args[0] : "localhost";
        int port = Protocol.DEFAULT_PORT;
        if (args.length > 1) {
            try {
                port = Integer.parseInt(args[1]);
            } catch (NumberFormatException e) {
                System.err.println("Invalid port '" + args[1] + "', using " + Protocol.DEFAULT_PORT);
            }
        }
        try {
            UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
        } catch (Exception e) {
            // default look and feel is fine
        }
        String h = host;
        int p = port;
        SwingUtilities.invokeLater(() -> new MainFrame(h, p).setVisible(true));
    }
}
