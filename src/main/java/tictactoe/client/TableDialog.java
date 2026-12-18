package tictactoe.client;

import java.awt.BorderLayout;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.table.DefaultTableModel;

/** Simple read-only table window used for the leaderboard and the history. */
class TableDialog extends JDialog {

    final JTable table;

    TableDialog(JFrame owner, String title, String[] columns, List<Object[]> rows) {
        super(owner, title, false);
        DefaultTableModel model = new DefaultTableModel(columns, 0) {
            @Override
            public boolean isCellEditable(int r, int c) {
                return false;
            }
        };
        for (Object[] r : rows) {
            model.addRow(r);
        }
        table = new JTable(model);
        table.setFillsViewportHeight(true);
        JPanel p = new JPanel(new BorderLayout(5, 5));
        p.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        if (rows.isEmpty()) {
            p.add(new JLabel("No data yet."), BorderLayout.NORTH);
        }
        p.add(new JScrollPane(table), BorderLayout.CENTER);
        JButton close = new JButton("Close");
        close.addActionListener(e -> dispose());
        JPanel south = new JPanel();
        south.add(close);
        p.add(south, BorderLayout.SOUTH);
        setContentPane(p);
        setSize(580, 320);
        setLocationRelativeTo(owner);
    }
}
