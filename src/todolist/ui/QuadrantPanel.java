package todolist.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Window;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;

import todolist.exception.TaskException;
import todolist.model.Task;
import todolist.service.Quadrant;
import todolist.service.QuadrantClassifier;
import todolist.service.TaskChangeListener;
import todolist.service.TaskChangeSet;
import todolist.service.TaskService;

/**
 * 四象限面板：重要=高优先级，紧急=未完成且截止日期不晚于今天。
 */
public class QuadrantPanel extends JPanel implements TaskChangeListener {

    private static final long serialVersionUID = 1L;

    private final Window owner;
    private final TaskService service;
    private final Map<Quadrant, QuadrantColumn> columns =
            new EnumMap<Quadrant, QuadrantColumn>(Quadrant.class);
    private final TaskCardPanel.Callback cardCallback;

    public QuadrantPanel(Window owner, TaskService service) {
        this.owner = owner;
        this.service = service;
        setLayout(new GridLayout(2, 2, 14, 14));
        setBackground(Theme.BG);
        setBorder(BorderFactory.createEmptyBorder(14, 18, 14, 18));
        cardCallback = new TaskCardPanel.Callback() {
            @Override
            public void onToggle(Task task) {
                try {
                    service.toggleComplete(task.getId());
                } catch (todolist.exception.TaskValidationException ignored) {
                    // 任务已被删除时静默忽略
                } catch (Exception ex) {
                    showError(ex);
                }
            }

            @Override
            public void onEdit(Task task) {
                new TaskEditorDialog(QuadrantPanel.this.owner, service, task).setVisible(true);
            }

            @Override
            public void onDelete(Task task) {
                try {
                    service.removeTask(task.getId());
                } catch (Exception ex) {
                    showError(ex);
                }
            }
        };
        for (Quadrant quadrant : Quadrant.values()) {
            QuadrantColumn column = new QuadrantColumn(quadrant);
            columns.put(quadrant, column);
            add(column);
        }
        refresh();
    }

    @Override
    public void onTasksChanged(TaskChangeSet changes) {
        refresh();
    }

    private void refresh() {
        Map<Quadrant, List<Task>> grouped =
                new EnumMap<Quadrant, List<Task>>(Quadrant.class);
        for (Quadrant quadrant : Quadrant.values()) {
            grouped.put(quadrant, new ArrayList<Task>());
        }
        LocalDateTime now = LocalDateTime.now(service.getClock());
        for (Task task : service.query(null)) {
            Quadrant quadrant = QuadrantClassifier.of(task, now);
            if (quadrant != null) {
                grouped.get(quadrant).add(task);
            }
        }
        for (Quadrant quadrant : Quadrant.values()) {
            columns.get(quadrant).setTasks(grouped.get(quadrant));
        }
    }

    private void showError(Exception ex) {
        javax.swing.JOptionPane.showMessageDialog(this, ex.getMessage(),
                "操作失败", javax.swing.JOptionPane.WARNING_MESSAGE);
    }

    private final class QuadrantColumn extends JPanel {

        private static final long serialVersionUID = 1L;
        private final JLabel countLabel = new JLabel("0 项");
        private final JPanel body = new JPanel();
        private final Map<Integer, TaskCardPanel> cardsById =
                new LinkedHashMap<Integer, TaskCardPanel>();

        QuadrantColumn(Quadrant quadrant) {
            setLayout(new BorderLayout(0, 8));
            setBackground(Theme.CARD);
            setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(Theme.LINE, 1, true),
                    BorderFactory.createEmptyBorder(12, 12, 10, 8)));

            JPanel header = new JPanel(new BorderLayout());
            header.setOpaque(false);
            Color accent = quadrantColor(quadrant);
            JLabel title = new JLabel(quadrant.getLabel());
            title.setFont(Theme.font(Font.BOLD, 14));
            title.setForeground(accent);
            JLabel hint = new JLabel("  " + quadrant.getHint());
            hint.setFont(Theme.font(Font.PLAIN, 12));
            hint.setForeground(Theme.TEXT_SUB);
            JPanel titles = new JPanel();
            titles.setLayout(new BoxLayout(titles, BoxLayout.X_AXIS));
            titles.setOpaque(false);
            titles.add(title);
            titles.add(hint);
            header.add(titles, BorderLayout.WEST);
            countLabel.setFont(Theme.font(Font.PLAIN, 12));
            countLabel.setForeground(Theme.TEXT_SUB);
            header.add(countLabel, BorderLayout.EAST);
            add(header, BorderLayout.NORTH);

            body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
            body.setBackground(Theme.CARD);
            body.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 4));
            JScrollPane scroll = new JScrollPane(body);
            scroll.setBorder(null);
            scroll.getVerticalScrollBar().setUnitIncrement(18);
            scroll.getViewport().setBackground(Theme.CARD);
            add(scroll, BorderLayout.CENTER);
        }

        void setTasks(List<Task> tasks) {
            countLabel.setText(tasks.size() + " 项");
            body.removeAll();
            Map<Integer, TaskCardPanel> nextCards =
                    new LinkedHashMap<Integer, TaskCardPanel>();
            if (tasks.isEmpty()) {
                JLabel empty = new JLabel("暂无任务", JLabel.CENTER);
                empty.setAlignmentX(CENTER_ALIGNMENT);
                empty.setFont(Theme.font(Font.PLAIN, 13));
                empty.setForeground(Theme.TEXT_SUB);
                empty.setBorder(BorderFactory.createEmptyBorder(30, 0, 0, 0));
                body.add(empty);
            } else {
                for (Task task : tasks) {
                    TaskCardPanel card = cardsById.get(Integer.valueOf(task.getId()));
                    if (card == null || !card.getTask().equals(task)) {
                        card = new TaskCardPanel(task, cardCallback);
                    }
                    nextCards.put(Integer.valueOf(task.getId()), card);
                    card.setPreferredSize(new Dimension(0, TaskCardPanel.CARD_HEIGHT));
                    card.setMaximumSize(new Dimension(Integer.MAX_VALUE,
                            TaskCardPanel.CARD_HEIGHT));
                    body.add(card);
                    body.add(Box.createVerticalStrut(TaskCardPanel.CARD_GAP));
                }
            }
            cardsById.clear();
            cardsById.putAll(nextCards);
            body.revalidate();
            body.repaint();
        }
    }

    private Color quadrantColor(Quadrant quadrant) {
        switch (quadrant) {
            case URGENT_IMPORTANT:
                return Theme.OVERDUE;
            case IMPORTANT_NOT_URGENT:
                return Theme.PRIMARY;
            case URGENT_NOT_IMPORTANT:
                return Theme.DUE_TODAY;
            default:
                return Theme.TEXT_SUB;
        }
    }
}
