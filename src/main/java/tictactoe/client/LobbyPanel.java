package tictactoe.client;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Font;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;

/** Lobby: online players, challenge button, general chat, leaderboard, history, logout. */
class LobbyPanel extends JPanel {

    private final MainFrame frame;
    private final ClientSession session;
    final DefaultListModel<OnlineUser> usersModel = new DefaultListModel<>();
    final JList<OnlineUser> usersList = new JList<>(usersModel);
    final JTextArea chatArea = new JTextArea();
    final JTextField chatField = new JTextField();
    final JButton sendButton = new JButton("Send");
    final JButton inviteButton = new JButton("Challenge");
    final JButton leaderboardButton = new JButton("Leaderboard");
    final JButton historyButton = new JButton("My history");
    final JButton logoutButton = new JButton("Logout");
    private final JLabel userLabel = new JLabel();
    private final JLabel status = new JLabel(" ");
    private final List<JDialog> inviteDialogs = new ArrayList<>();
    TableDialog lastTableDialog;

    LobbyPanel(MainFrame frame, ClientSession session) {
        super(new BorderLayout(8, 8));
        this.frame = frame;
        this.session = session;
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        JPanel top = new JPanel(new BorderLayout());
        userLabel.setFont(userLabel.getFont().deriveFont(Font.BOLD, 14f));
        top.add(userLabel, BorderLayout.WEST);
        JPanel topButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 5, 0));
        topButtons.add(leaderboardButton);
        topButtons.add(historyButton);
        topButtons.add(logoutButton);
        top.add(topButtons, BorderLayout.EAST);
        add(top, BorderLayout.NORTH);

        JPanel left = new JPanel(new BorderLayout(4, 4));
        left.setBorder(BorderFactory.createTitledBorder("Players online"));
        usersList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        left.add(new JScrollPane(usersList), BorderLayout.CENTER);
        left.add(inviteButton, BorderLayout.SOUTH);
        left.setPreferredSize(new java.awt.Dimension(220, 0));
        add(left, BorderLayout.WEST);

        JPanel center = new JPanel(new BorderLayout(4, 4));
        center.setBorder(BorderFactory.createTitledBorder("Lobby chat"));
        chatArea.setEditable(false);
        chatArea.setLineWrap(true);
        chatArea.setWrapStyleWord(true);
        center.add(new JScrollPane(chatArea), BorderLayout.CENTER);
        JPanel input = new JPanel(new BorderLayout(4, 4));
        input.add(chatField, BorderLayout.CENTER);
        input.add(sendButton, BorderLayout.EAST);
        center.add(input, BorderLayout.SOUTH);
        add(center, BorderLayout.CENTER);

        add(status, BorderLayout.SOUTH);

        sendButton.addActionListener(e -> sendChat());
        chatField.addActionListener(e -> sendChat());
        inviteButton.addActionListener(e -> inviteSelected());
        leaderboardButton.addActionListener(e -> session.requestLeaderboard());
        historyButton.addActionListener(e -> session.requestHistory());
        logoutButton.addActionListener(e -> frame.logout());
    }

    private void sendChat() {
        String t = chatField.getText().trim();
        if (!t.isEmpty()) {
            session.chat(t);
            chatField.setText("");
        }
    }

    void inviteSelected() {
        OnlineUser u = usersList.getSelectedValue();
        if (u == null) {
            setStatus("Select a player in the list first.");
        } else if (u.getName().equalsIgnoreCase(session.getUsername())) {
            setStatus("You cannot challenge yourself.");
        } else if (u.isPlaying()) {
            setStatus(u.getName() + " is playing right now.");
        } else {
            session.invite(u.getName());
        }
    }

    void setUser(String name, String stats) {
        updateStats(name, stats);
        chatArea.setText("");
        appendChat("* Welcome " + name + ". Select a player and press Challenge to start a game.");
        setStatus(" ");
    }

    void updateStats(String name, String stats) {
        userLabel.setText("Logged in as " + name + "   (" + stats + ")");
    }

    void setUsers(List<OnlineUser> users, String me) {
        String selected = usersList.getSelectedValue() == null ? null : usersList.getSelectedValue().getName();
        usersModel.clear();
        for (OnlineUser u : users) {
            usersModel.addElement(u);
            if (u.getName().equals(selected)) {
                usersList.setSelectedIndex(usersModel.size() - 1);
            }
        }
    }

    void appendChat(String line) {
        chatArea.append(line + "\n");
        chatArea.setCaretPosition(chatArea.getDocument().getLength());
    }

    void setStatus(String text) {
        status.setText(text);
    }

    void showInvite(String from) {
        JOptionPane pane = new JOptionPane(from + " challenges you to a game. Accept?",
                JOptionPane.QUESTION_MESSAGE, JOptionPane.YES_NO_OPTION, null,
                new Object[] {"Accept", "Decline"}, "Accept");
        JDialog d = pane.createDialog(frame, "Invitation");
        d.setModal(false);
        pane.addPropertyChangeListener(JOptionPane.VALUE_PROPERTY, e -> {
            Object v = pane.getValue();
            if ("Accept".equals(v)) {
                session.accept(from);
            } else if ("Decline".equals(v)) {
                session.decline(from);
            } else {
                return;
            }
            d.dispose();
            inviteDialogs.remove(d);
        });
        inviteDialogs.add(d);
        d.setVisible(true);
    }

    void closeInviteDialogs() {
        for (JDialog d : inviteDialogs) {
            d.dispose();
        }
        inviteDialogs.clear();
    }

    List<JDialog> getInviteDialogs() {
        return inviteDialogs;
    }

    void leaderboardArrived(List<String[]> rows) {
        List<Object[]> data = new ArrayList<>();
        int rank = 1;
        for (String[] r : rows) {
            if (r.length >= 4) {
                int w = Integer.parseInt(r[1]);
                int d = Integer.parseInt(r[3]);
                data.add(new Object[] {rank++, r[0], r[1], r[2], r[3], w * 3 + d});
            }
        }
        showTable("Leaderboard", new String[] {"#", "Player", "Wins", "Losses", "Draws", "Points"}, data);
    }

    void historyArrived(List<String[]> rows) {
        List<Object[]> data = new ArrayList<>();
        for (String[] r : rows) {
            if (r.length >= 4) {
                data.add(new Object[] {r[0], r[1], r[2], r[3]});
            }
        }
        showTable("Match history of " + session.getUsername(),
                new String[] {"Played at", "Opponent", "Result", "How it ended"}, data);
    }

    private void showTable(String title, String[] columns, List<Object[]> data) {
        if (lastTableDialog != null) {
            lastTableDialog.dispose();
        }
        lastTableDialog = new TableDialog(frame, title, columns, data);
        lastTableDialog.setVisible(true);
    }

    void clear() {
        usersModel.clear();
        closeInviteDialogs();
        if (lastTableDialog != null) {
            lastTableDialog.dispose();
        }
    }
}
