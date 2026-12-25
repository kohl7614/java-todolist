package todolist.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.swing.JPanel;
import javax.swing.JScrollPane;

import todolist.model.Task;
import todolist.service.TaskChangeListener;
import todolist.service.TaskChangeSet;
import todolist.service.TaskService;

/**
 * 任务列表面板：用垂直滚动的卡片列表展示筛选后的任务。
 * <p>实现了 TaskChangeListener 接口（观察者）。变化后用查询结果复用
 * 未变化的卡片实例，只创建、替换或移除发生变化的卡片。</p>
 */
public class TaskListPanel extends JPanel implements TaskChangeListener {

    private static final long serialVersionUID = 1L;

    /** 卡片点击事件的回调实现（勾选/编辑/删除转交给业务层处理） */
    private final TaskCardPanel.Callback cardCallback = new TaskCardPanel.Callback() {
        @Override
        public void onToggle(Task task) {
            try {
                service.toggleComplete(task.getId());
            } catch (todolist.exception.TaskValidationException ex) {
                // 勾选闪现期间任务可能已被删除（并发操作），此时静默忽略即可
            } catch (Exception ex) {
                showError(ex);
            }
        }

        @Override
        public void onEdit(Task task) {
            // 弹出编辑对话框（传入已有任务，确定后由对话框回调业务层）
            new TaskEditorDialog(owner, service, task).setVisible(true);
        }

        @Override
        public void onDelete(Task task) {
            try {
                service.removeTask(task.getId());
            } catch (Exception ex) {
                showError(ex);
            }
        }

        @Override
        public void onSelect(Task task) {
            toggleSelection(task.getId());
        }
    };

    /** 当前生效的筛选器（null = 全部） */
    private todolist.filter.TaskFilter currentFilter;
    /** 空状态提示文字（不同视图不同） */
    private String emptyHint = "暂无任务，点击右上角「新建任务」开始记录吧！";

    private final TaskService service;
    private final java.awt.Window owner;
    /** 承载卡片的内层容器 */
    private final JPanel listBody = new JPanel();
    /** 上一次显示的卡片，按任务 id 复用，避免整表重建 */
    private final Map<Integer, TaskCardPanel> cardsById =
            new LinkedHashMap<Integer, TaskCardPanel>();
    /** 今日聚焦等视图的附加排序；null 表示沿用服务默认顺序 */
    private Comparator<Task> sortComparator;
    /** 批量选择模式；只在当前列表可见任务范围内有效。 */
    private boolean selectionMode;
    private final Set<Integer> selectedIds = new LinkedHashSet<Integer>();
    private final List<Integer> visibleTaskIds = new ArrayList<Integer>();
    private Runnable selectionChangedListener;

    public TaskListPanel(java.awt.Window owner, TaskService service) {
        this.owner = owner;
        this.service = service;
        setLayout(new BorderLayout());
        setBackground(Theme.BG);

        listBody.setLayout(new javax.swing.BoxLayout(listBody, javax.swing.BoxLayout.Y_AXIS));
        listBody.setBackground(Theme.BG);
        listBody.setBorder(javax.swing.BorderFactory.createEmptyBorder(14, 18, 14, 18));

        JScrollPane scroll = new JScrollPane(listBody);
        scroll.setBorder(null);
        scroll.getVerticalScrollBar().setUnitIncrement(18);   // 滚轮更顺滑
        scroll.getViewport().setBackground(Theme.BG);
        add(scroll, BorderLayout.CENTER);

        rebuild();
    }

    /** 更换筛选条件并立即重建列表。 */
    public void applyFilter(todolist.filter.TaskFilter filter, String emptyHint) {
        this.currentFilter = filter;
        this.emptyHint = emptyHint;
        selectedIds.clear();
        rebuild();
    }

    public void setSortComparator(Comparator<Task> sortComparator) {
        this.sortComparator = sortComparator;
        rebuild();
    }

    public void setSelectionMode(boolean enabled) {
        if (selectionMode == enabled) {
            return;
        }
        selectionMode = enabled;
        selectedIds.clear();
        rebuild();
    }

    public boolean isSelectionMode() {
        return selectionMode;
    }

    public void setSelectionChangedListener(Runnable listener) {
        selectionChangedListener = listener;
    }

    /** 返回当前选择 id 的副本；批量调用方可以安全地用于服务调用。 */
    public List<Integer> getSelectedTaskIds() {
        return new ArrayList<Integer>(selectedIds);
    }

    public int getSelectedCount() {
        return selectedIds.size();
    }

    public int getVisibleCount() {
        return visibleTaskIds.size();
    }

    public boolean areAllVisibleSelected() {
        return !visibleTaskIds.isEmpty() && selectedIds.containsAll(visibleTaskIds);
    }

    public void selectAllVisible() {
        if (!selectionMode || visibleTaskIds.isEmpty()) {
            return;
        }
        selectedIds.addAll(visibleTaskIds);
        applySelectionToCards();
        notifySelectionChanged();
    }

    public void clearSelection() {
        if (selectedIds.isEmpty()) {
            return;
        }
        selectedIds.clear();
        applySelectionToCards();
        notifySelectionChanged();
    }

    /** 观察者回调：重新查询顺序，但只替换真正变化的卡片实例。 */
    @Override
    public void onTasksChanged(TaskChangeSet changes) {
        rebuild();
    }

    /** 按当前筛选条件重新生成卡片列表。 */
    private void rebuild() {
        List<Task> shown = service.query(currentFilter);
        if (sortComparator != null) {
            Collections.sort(shown, sortComparator);
        }
        List<Integer> nextVisibleIds = new ArrayList<Integer>();
        Set<Integer> visibleSet = new HashSet<Integer>();
        for (Task task : shown) {
            nextVisibleIds.add(Integer.valueOf(task.getId()));
            visibleSet.add(Integer.valueOf(task.getId()));
        }
        if (selectionMode) {
            selectedIds.retainAll(visibleSet);
        } else {
            selectedIds.clear();
        }
        visibleTaskIds.clear();
        visibleTaskIds.addAll(nextVisibleIds);
        listBody.removeAll();
        Map<Integer, TaskCardPanel> nextCards = new LinkedHashMap<Integer, TaskCardPanel>();
        for (Task t : shown) {
            TaskCardPanel card = cardsById.get(Integer.valueOf(t.getId()));
            if (card == null || !card.getTask().equals(t)) {
                card = new TaskCardPanel(t, cardCallback);
            }
            nextCards.put(Integer.valueOf(t.getId()), card);
            card.configureSelection(selectionMode, selectedIds.contains(Integer.valueOf(t.getId())));
            card.setPreferredSize(new Dimension(0, TaskCardPanel.CARD_HEIGHT));
            card.setMaximumSize(new Dimension(Integer.MAX_VALUE, TaskCardPanel.CARD_HEIGHT));
            listBody.add(card);
            // 卡片之间留 10px 间距（用透明刚性区实现）
            listBody.add(javax.swing.Box.createVerticalStrut(TaskCardPanel.CARD_GAP));
        }
        cardsById.clear();
        cardsById.putAll(nextCards);
        if (shown.isEmpty()) {
            // 空状态：添加一个自绘的提示面板占满剩余空间
            listBody.add(new EmptyHintPanel(emptyHint));
        }
        listBody.revalidate();
        listBody.repaint();
        notifySelectionChanged();
    }

    private void toggleSelection(int taskId) {
        if (!selectionMode) {
            return;
        }
        Integer id = Integer.valueOf(taskId);
        boolean nowSelected;
        if (selectedIds.contains(id)) {
            selectedIds.remove(id);
            nowSelected = false;
        } else {
            selectedIds.add(id);
            nowSelected = true;
        }
        TaskCardPanel card = cardsById.get(id);
        if (card != null) {
            card.configureSelection(true, nowSelected);
        }
        notifySelectionChanged();
    }

    private void applySelectionToCards() {
        for (Map.Entry<Integer, TaskCardPanel> entry : cardsById.entrySet()) {
            entry.getValue().configureSelection(selectionMode,
                    selectedIds.contains(entry.getKey()));
        }
    }

    private void notifySelectionChanged() {
        if (selectionChangedListener != null) {
            selectionChangedListener.run();
        }
    }

    private void showError(Exception ex) {
        javax.swing.JOptionPane.showMessageDialog(this, ex.getMessage(),
                "操作失败", javax.swing.JOptionPane.WARNING_MESSAGE);
    }

    /** 空列表提示面板（居中绘制淡色图标与文字）。 */
    private static class EmptyHintPanel extends JPanel {
        private static final long serialVersionUID = 1L;
        private final String hint;

        EmptyHintPanel(String hint) {
            setOpaque(false);
            this.hint = hint;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(0, 260);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                    RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();

            // 手绘一个简笔「清单」图标
            int ix = w / 2 - 28, iy = h / 2 - 64;
            g2.setColor(new Color(0xD7DCEA));
            g2.fillRoundRect(ix, iy, 56, 68, 10, 10);
            g2.setColor(Theme.CARD);
            for (int i = 0; i < 3; i++) {
                int ly = iy + 16 + i * 16;
                g2.fillRect(ix + 10, ly, 10, 4);
                g2.fillRect(ix + 26, ly, 18, 4);
            }
            g2.setFont(Theme.font(Font.PLAIN, 14));
            g2.setColor(Theme.TEXT_SUB);
            java.awt.FontMetrics fm = g2.getFontMetrics();
            g2.drawString(hint, (w - fm.stringWidth(hint)) / 2, iy + 96);
            g2.dispose();
        }
    }
}
