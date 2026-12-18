package tictactoe.client;

import java.awt.BorderLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import tictactoe.common.Validation;

/** Login and register screen, with server address and a Reconnect button. */
class LoginPanel extends JPanel {

    private final MainFrame frame;
    final JTextField hostField;
    final JTextField portField;
    final JTextField userField = new JTextField(16);
    final JPasswordField passField = new JPasswordField(16);
    final JButton loginButton = new JButton("Login");
    final JButton registerButton = new JButton("Register");
    final JButton reconnectButton = new JButton("Reconnect");
    private final JLabel status = new JLabel(" ", SwingConstants.CENTER);

    LoginPanel(MainFrame frame, String host, int port) {
        super(new BorderLayout());
        this.frame = frame;
        hostField = new JTextField(host, 16);
        portField = new JTextField(String.valueOf(port), 6);

        JLabel title = new JLabel("Tic-Tac-Toe Online", SwingConstants.CENTER);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 26f));
        title.setBorder(BorderFactory.createEmptyBorder(40, 10, 10, 10));
        add(title, BorderLayout.NORTH);

        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(5, 5, 5, 5);
        c.anchor = GridBagConstraints.WEST;
        addRow(form, c, 0, "Server", hostField);
        addRow(form, c, 1, "Port", portField);
        addRow(form, c, 2, "Username", userField);
        addRow(form, c, 3, "Password", passField);

        JPanel buttons = new JPanel();
        buttons.add(loginButton);
        buttons.add(registerButton);
        buttons.add(reconnectButton);
        reconnectButton.setVisible(false);
        c.gridx = 0;
        c.gridy = 4;
        c.gridwidth = 2;
        c.anchor = GridBagConstraints.CENTER;
        form.add(buttons, c);
        add(form, BorderLayout.CENTER);

        status.setBorder(BorderFactory.createEmptyBorder(10, 10, 40, 10));
        add(status, BorderLayout.SOUTH);

        loginButton.addActionListener(e -> submit(true));
        registerButton.addActionListener(e -> submit(false));
        passField.addActionListener(e -> submit(true));
        reconnectButton.addActionListener(e -> frame.reconnect());
    }

    private static void addRow(JPanel p, GridBagConstraints c, int row, String label, java.awt.Component field) {
        c.gridx = 0;
        c.gridy = row;
        c.gridwidth = 1;
        p.add(new JLabel(label), c);
        c.gridx = 1;
        p.add(field, c);
    }

    private void submit(boolean login) {
        String user = userField.getText().trim();
        String pass = new String(passField.getPassword());
        if (!Validation.isValidUsername(user)) {
            setBusy(false, "Username must be 3-16 letters, digits or _");
            return;
        }
        if (!Validation.isValidPassword(pass)) {
            setBusy(false, "Password must be 4-64 characters");
            return;
        }
        int port;
        try {
            port = Integer.parseInt(portField.getText().trim());
        } catch (NumberFormatException ex) {
            setBusy(false, "Port must be a number");
            return;
        }
        ClientSession s = frame.getSession();
        frame.connectThen(hostField.getText().trim(), port, () -> {
            if (login) {
                setBusy(true, "Logging in ...");
                s.login(user, pass);
            } else {
                setBusy(true, "Creating account ...");
                s.register(user, pass);
            }
        });
    }

    void setBusy(boolean busy, String text) {
        loginButton.setEnabled(!busy);
        registerButton.setEnabled(!busy);
        reconnectButton.setEnabled(!busy);
        status.setText(text);
    }

    void showReconnect(boolean visible) {
        reconnectButton.setVisible(visible);
    }

    String getStatusText() {
        return status.getText();
    }
}
