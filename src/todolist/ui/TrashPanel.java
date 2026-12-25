package todolist.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Window;
import java.time.format.DateTimeFormatter;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;

import todolist.exception.TaskValidationException;
import todolist.model.Task;
import todolist.service.TaskChangeListener;
import todolist.service.TaskChangeSet;
import todolist.service.TaskService;

/**
 * 回收站面板：软删除的任务可以恢复、彻底删除或整体清空。
 */
public class TrashPanel extends JPanel implements TaskChangeListener {

    private static final long serialVersionUID = 1L;
    private static final DateTimeFormatter DELETED_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final Window owner;
    private final TaskService service;
    private final JPanel rows = new JPanel();
    private final JLabel summary = new JLabel();
    private final JButton emptyButton = new JButton("清空回收站");

    public TrashPanel(Window owner, TaskService service) {
        this.owner = owner;
        this.service = service;
        setLayout(new BorderLayout());
        setBackground(Theme.BG);
        setBorder(BorderFactory.createEmptyBorder(14, 18, 14, 18));

        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.setBorder(BorderFactory.createEmptyBorder(0, 0, 10, 0));
        summary.setFont(Theme.font(Font.PLAIN, 13));
        summary.setForeground(Theme.TEXT_SUB);
        header.add(summary, BorderLayout.WEST);
        styleButton(emptyButton, Theme.OVERDUE);
        emptyButton.addActionListener(new java.awt.event.ActionListener() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                emptyTrash();
            }
        });
        header.add(emptyButton, BorderLayout.EAST);
        add(header, BorderLayout.NORTH);

        rows.setLayout(new BoxLayout(rows, BoxLayout.Y_AXIS));
        rows.setBackground(Theme.BG);
        JScrollPane scroll = new JScrollPane(rows);
        scroll.setBorder(null);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        scroll.getViewport().setBackground(Theme.BG);
        add(scroll, BorderLayout.CENTER);
        refresh();
    }

    @Override
    public void onTasksChanged(TaskChangeSet changes) {
        refresh();
    }

    private void refresh() {
        List<Task> deleted = service.getDeletedTasks();
        summary.setText("已删除 " + deleted.size() + " 项 · 恢复后回到原列表");
        emptyButton.setEnabled(!deleted.isEmpty());
        rows.removeAll();
        if (deleted.isEmpty()) {
            JLabel empty = new JLabel("回收站是空的", JLabel.CENTER);
            empty.setAlignmentX(CENTER_ALIGNMENT);
            empty.setFont(Theme.font(Font.PLAIN, 14));
            empty.setForeground(Theme.TEXT_SUB);
            empty.setBorder(BorderFactory.createEmptyBorder(80, 0, 0, 0));
            rows.add(empty);
        } else {
            for (final Task task : deleted) {
                rows.add(buildRow(task));
                rows.add(Box.createVerticalStrut(10));
            }
        }
        rows.revalidate();
        rows.repaint();
    }

    private JPanel buildRow(final Task task) {
        JPanel row = new JPanel(new BorderLayout(12, 0));
        row.setBackground(Theme.CARD);
        row.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Theme.LINE, 1, true),
                BorderFactory.createEmptyBorder(10, 14, 10, 12)));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 64));
        row.setAlignmentX(LEFT_ALIGNMENT);

        JPanel text = new JPanel();
        text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
        text.setOpaque(false);
        JLabel title = new JLabel(task.getTitle());
        title.setFont(Theme.font(Font.BOLD, 14));
        title.setForeground(Theme.TEXT_MAIN);
        JLabel meta = new JLabel("删除于 "
                + (task.getDeletedAt() == null ? "未知时间"
                : task.getDeletedAt().format(DELETED_FORMAT))
                + " · " + task.getPriority().getLabel() + "优先级 · " + task.getCategory());
        meta.setFont(Theme.font(Font.PLAIN, 12));
        meta.setForeground(Theme.TEXT_SUB);
        text.add(title);
        text.add(Box.createVerticalStrut(4));
        text.add(meta);
        row.add(text, BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        actions.setOpaque(false);
        JButton restore = new JButton("恢复");
        styleButton(restore, Theme.PRIMARY);
        restore.addActionListener(new java.awt.event.ActionListener() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                try {
                    service.restoreTask(task.getId());
                } catch (TaskValidationException ex) {
                    showError(ex);
                }
            }
        });
        JButton purge = new JButton("彻底删除");
        styleButton(purge, Theme.OVERDUE);
        purge.addActionListener(new java.awt.event.ActionListener() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                int answer = JOptionPane.showConfirmDialog(owner,
                        "彻底删除「" + task.getTitle() + "」后无法恢复，确定吗？",
                        "彻底删除", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
                if (answer == JOptionPane.YES_OPTION) {
                    try {
                        service.purgeTask(task.getId());
                    } catch (TaskValidationException ex) {
                        showError(ex);
                    }
                }
            }
        });
        actions.add(restore);
        actions.add(purge);
        row.add(actions, BorderLayout.EAST);
        return row;
    }

    private void emptyTrash() {
        int count = service.getDeletedTasks().size();
        if (count == 0) {
            return;
        }
        int answer = JOptionPane.showConfirmDialog(owner,
                "确定彻底删除回收站中的 " + count + " 项任务吗？此操作无法恢复。",
                "清空回收站", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (answer == JOptionPane.YES_OPTION) {
            try {
                service.emptyTrash();
            } catch (TaskValidationException ex) {
                showError(ex);
            }
        }
    }

    private void styleButton(JButton button, java.awt.Color foreground) {
        button.setFont(Theme.font(Font.PLAIN, 12));
        button.setForeground(foreground);
        button.setBackground(Theme.FIELD_BG);
        button.setFocusPainted(false);
        button.setBorder(BorderFactory.createEmptyBorder(5, 10, 5, 10));
    }

    private void showError(Exception ex) {
        JOptionPane.showMessageDialog(owner, ex.getMessage(), "操作失败",
                JOptionPane.WARNING_MESSAGE);
    }
}
