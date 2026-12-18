package tictactoe.client;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;
import java.awt.GridLayout;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import tictactoe.common.Board;
import tictactoe.common.Mark;
import tictactoe.common.Protocol;

/** Game room: 3x3 board, turn/result text, room chat, rematch and leave buttons. */
class GamePanel extends JPanel {

    private static final Color WIN_BG = new Color(200, 200, 200);

    private final MainFrame frame;
    private final ClientSession session;
    final JButton[] cells = new JButton[Board.SIZE];
    final JLabel title = new JLabel(" ", SwingConstants.CENTER);
    final JLabel status = new JLabel(" ", SwingConstants.CENTER);
    final JTextArea chatArea = new JTextArea();
    final JTextField chatField = new JTextField();
    final JButton sendButton = new JButton("Send");
    final JButton rematchButton = new JButton("Rematch");
    final JButton leaveButton = new JButton("Leave room");
    private Color normalBg;
    private JDialog rematchDialog;

    GamePanel(MainFrame frame, ClientSession session) {
        super(new BorderLayout(8, 8));
        this.frame = frame;
        this.session = session;
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        JPanel top = new JPanel(new GridLayout(2, 1));
        title.setFont(title.getFont().deriveFont(Font.BOLD, 18f));
        status.setFont(status.getFont().deriveFont(Font.PLAIN, 15f));
        top.add(title);
        top.add(status);
        add(top, BorderLayout.NORTH);

        JPanel grid = new JPanel(new GridLayout(3, 3, 4, 4));
        grid.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        for (int i = 0; i < Board.SIZE; i++) {
            JButton b = new JButton("");
            b.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 56));
            b.setFocusPainted(false);
            int cell = i;
            b.addActionListener(e -> clickCell(cell));
            cells[i] = b;
            grid.add(b);
        }
        normalBg = cells[0].getBackground();
        grid.setPreferredSize(new java.awt.Dimension(420, 420));
        add(grid, BorderLayout.CENTER);

        JPanel right = new JPanel(new BorderLayout(4, 4));
        right.setBorder(BorderFactory.createTitledBorder("Room chat"));
        right.setPreferredSize(new java.awt.Dimension(300, 0));
        chatArea.setEditable(false);
        chatArea.setLineWrap(true);
        chatArea.setWrapStyleWord(true);
        right.add(new JScrollPane(chatArea), BorderLayout.CENTER);
        JPanel input = new JPanel(new BorderLayout(4, 4));
        input.add(chatField, BorderLayout.CENTER);
        input.add(sendButton, BorderLayout.EAST);
        right.add(input, BorderLayout.SOUTH);
        add(right, BorderLayout.EAST);

        JPanel bottom = new JPanel();
        bottom.add(rematchButton);
        bottom.add(leaveButton);
        add(bottom, BorderLayout.SOUTH);

        sendButton.addActionListener(e -> sendChat());
        chatField.addActionListener(e -> sendChat());
        rematchButton.addActionListener(e -> {
            session.rematch(true);
            rematchButton.setEnabled(false);
            setStatus("Rematch requested. Waiting for " + session.getOpponent() + " ...");
        });
        leaveButton.addActionListener(e -> leave());
    }

    void clickCell(int cell) {
        if (session.isGameOver()) {
            setStatus("The game is over. Press Rematch or Leave room.");
        } else if (!session.isMyTurn()) {
            setStatus("Wait for your turn.");
        } else if (session.move(cell)) {
            setStatus("Move sent ...");
        }
    }

    private void sendChat() {
        String t = chatField.getText().trim();
        if (!t.isEmpty()) {
            session.roomChat(t);
            chatField.setText("");
        }
    }

    private void leave() {
        if (!session.isGameOver()) {
            int r = JOptionPane.showConfirmDialog(frame,
                    "The game is still running. If you leave now you lose. Leave?",
                    "Leave room", JOptionPane.YES_NO_OPTION);
            if (r != JOptionPane.YES_OPTION) {
                return;
            }
        }
        session.leaveRoom();
    }

    void startGame(String opponent, Mark myMark) {
        closeDialogs();
        title.setText(session.getUsername() + " (" + myMark + ")  vs  " + opponent + " (" + myMark.opponent() + ")");
        chatArea.setText("");
        appendChat("* New game against " + opponent + ". You play " + myMark + ". X starts.");
        rematchButton.setEnabled(false);
        for (JButton b : cells) {
            b.setText("");
            b.setBackground(normalBg);
        }
        updateBoard(new Board(), myMark == Mark.X);
    }

    void updateBoard(Board board, boolean myTurn) {
        for (int i = 0; i < Board.SIZE; i++) {
            Mark m = board.get(i);
            cells[i].setText(m == Mark.EMPTY ? "" : String.valueOf(m.symbol()));
        }
        if (!board.isOver()) {
            setStatus(myTurn ? "Your turn" : "Waiting for " + session.getOpponent() + " ...");
        }
    }

    void gameOver(String result, String reason, int[] line) {
        if (line != null) {
            for (int c : line) {
                cells[c].setBackground(WIN_BG);
            }
        }
        String text;
        switch (result) {
            case Protocol.RESULT_WIN: text = "You win"; break;
            case Protocol.RESULT_LOSE: text = "You lose"; break;
            default: text = "Draw"; break;
        }
        switch (reason) {
            case Protocol.REASON_FORFEIT: text += " - " + session.getOpponent() + " disconnected"; break;
            case Protocol.REASON_LEFT: text += " - a player left the room"; break;
            case Protocol.REASON_FULL: text += " - the board is full"; break;
            default: text += " - three in a row"; break;
        }
        setStatus(text + ". Press Rematch to play again.");
        appendChat("* " + text + ".");
        rematchButton.setEnabled(true);
    }

    void rematchRequested(String from) {
        appendChat("* " + from + " wants a rematch.");
        if (!rematchButton.isEnabled()) {
            return; // we already asked, the server starts the game
        }
        JOptionPane pane = new JOptionPane(from + " wants a rematch. Play again?",
                JOptionPane.QUESTION_MESSAGE, JOptionPane.YES_NO_OPTION, null,
                new Object[] {"Yes", "No"}, "Yes");
        rematchDialog = pane.createDialog(frame, "Rematch");
        rematchDialog.setModal(false);
        pane.addPropertyChangeListener(JOptionPane.VALUE_PROPERTY, e -> {
            Object v = pane.getValue();
            if ("Yes".equals(v)) {
                rematchButton.setEnabled(false);
                session.rematch(true);
            } else if ("No".equals(v)) {
                session.rematch(false);
            } else {
                return;
            }
            closeDialogs();
        });
        rematchDialog.setVisible(true);
    }

    void closeDialogs() {
        if (rematchDialog != null) {
            rematchDialog.dispose();
            rematchDialog = null;
        }
    }

    JDialog getRematchDialog() {
        return rematchDialog;
    }

    void appendChat(String line) {
        chatArea.append(line + "\n");
        chatArea.setCaretPosition(chatArea.getDocument().getLength());
    }

    void setStatus(String text) {
        status.setText(text);
    }
}
