package todolist.ui;

import java.awt.Color;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.time.LocalDateTime;

import javax.accessibility.AccessibleContext;
import javax.accessibility.AccessibleRole;
import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.KeyStroke;

import todolist.model.Task;

/**
 * 单条任务卡片（纯 Graphics2D 手绘的自定义组件）。
 * <p>一张卡片从左到右依次是：圆形勾选框、标题与标签行（优先级/分类/
 * 截止日期三个彩色小标签）、右侧的「编辑/删除」悬浮操作按钮。
 * 鼠标悬停时整卡高亮并显示操作按钮；点击勾选框切换完成状态，
 * 双击卡片可直接编辑。</p>
 */
public class TaskCardPanel extends JComponent {

    private static final long serialVersionUID = 1L;

    /** 卡片固定高度 */
    public static final int CARD_HEIGHT = 78;
    /** 卡片之间的间距 */
    public static final int CARD_GAP = 10;

    private final Task task;
    private final Callback callback;

    /** 勾选框圆形区域（绘制基准） */
    private final Rectangle checkRect = new Rectangle(20, 24, 26, 26);
    /** 勾选框的命中区域：比可见圆四周放宽 4 像素，更容易点中 */
    private final Rectangle checkHit = new Rectangle(16, 20, 34, 34);
    /** 「编辑」按钮区域 */
    private final Rectangle editRect = new Rectangle();
    /** 「删除」按钮区域 */
    private final Rectangle delRect = new Rectangle();

    private boolean hover = false;
    /** 当前鼠标悬停在哪个操作按钮上 */
    private boolean hoverEdit = false;
    private boolean hoverDel = false;
    /** 批量选择模式：左侧勾选框改为方形选择框，不触发完成。 */
    private boolean selectionMode = false;
    private boolean selected = false;
    /** 按下勾选框后的预览状态：先闪现「切换后的效果」给用户即时反馈 */
    private boolean checkPreview = false;

    /** 勾选闪现的时长（毫秒）：足以看清勾选效果，又不至于让用户觉得迟滞 */
    private static final int CHECK_FLASH_MS = 160;
    /** 延时切换计时器：闪现勾选效果后再真正修改数据 */
    private final javax.swing.Timer checkFlashTimer;

    /** 卡片与外界的交互回调（由任务列表面板实现）。 */
    public interface Callback {
        /** 勾选框被点击，切换完成状态 */
        void onToggle(Task task);

        /** 点击了「编辑」 */
        void onEdit(Task task);

        /** 点击了「删除」 */
        void onDelete(Task task);

        /** 批量模式下点击选择框；默认无操作，其他列表视图不受影响。 */
        default void onSelect(Task task) {
        }
    }

    public TaskCardPanel(Task task, Callback callback) {
        this.task = task;
        this.callback = callback;
        setOpaque(false);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setToolTipText(buildTooltip());

        // 勾选闪现计时器：先闪现「已勾选」效果约 160 毫秒，再真正切换任务状态。
        // 先反馈、后切换，让用户确认点击已生效，同时几乎感觉不到延迟。
        checkFlashTimer = new javax.swing.Timer(CHECK_FLASH_MS, new java.awt.event.ActionListener() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                checkPreview = false;
                callback.onToggle(task);   // 真正切换：更新数据并刷新列表
            }
        });
        checkFlashTimer.setRepeats(false);

        addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                hover = true;
                repaint();
            }

            @Override
            public void mouseExited(MouseEvent e) {
                hover = false;
                hoverEdit = false;
                hoverDel = false;
                setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                repaint();
            }

            /** 按下勾选框的瞬间立即闪现勾选效果（无需等到松开），反馈更跟手 */
            @Override
            public void mousePressed(MouseEvent e) {
                if (checkHit.contains(e.getPoint())) {
                    if (selectionMode) {
                        callback.onSelect(task);
                        return;
                    }
                    if (checkFlashTimer.isRunning()) {
                        return;
                    }
                    toggleWithFlash();
                }
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                if (selectionMode) {
                    return;
                }
                if (hoverEdit) {
                    callback.onEdit(task);      // 点「编辑」按钮
                } else if (hoverDel) {
                    callback.onDelete(task);    // 点「删除」按钮
                } else if (!checkHit.contains(e.getPoint()) && e.getClickCount() == 2) {
                    callback.onEdit(task);       // 双击卡片：编辑
                }
            }
        });
        // 注意：mouseMoved 必须通过 addMouseMotionListener 注册才能收到事件
        addMouseMotionListener(new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                if (selectionMode) {
                    if (hoverEdit || hoverDel) {
                        hoverEdit = false;
                        hoverDel = false;
                        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                        repaint();
                    }
                    return;
                }
                boolean overEdit = editRect.contains(e.getPoint());
                boolean overDel = delRect.contains(e.getPoint());
                if (overEdit != hoverEdit || overDel != hoverDel) {
                    hoverEdit = overEdit;
                    hoverDel = overDel;
                    // 悬停在操作按钮上时换成箭头光标，提示可点击
                    setCursor(Cursor.getPredefinedCursor(
                            (overEdit || overDel) ? Cursor.DEFAULT_CURSOR : Cursor.HAND_CURSOR));
                    repaint();
                }
            }
        });
        setFocusable(true);
        updateAccessibleText();
        getInputMap(JComponent.WHEN_FOCUSED).put(
                KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0), "taskSpace");
        getInputMap(JComponent.WHEN_FOCUSED).put(
                KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "taskEnter");
        getInputMap(JComponent.WHEN_FOCUSED).put(
                KeyStroke.getKeyStroke(KeyEvent.VK_DELETE, 0), "taskDelete");
        getActionMap().put("taskSpace", new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                if (selectionMode) {
                    callback.onSelect(task);
                } else {
                    toggleWithFlash();
                }
            }
        });
        getActionMap().put("taskEnter", new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                if (selectionMode) {
                    callback.onSelect(task);
                } else {
                    callback.onEdit(task);
                }
            }
        });
        getActionMap().put("taskDelete", new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                if (!selectionMode) {
                    callback.onDelete(task);
                }
            }
        });
        addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                repaint();
            }

            @Override
            public void focusLost(FocusEvent e) {
                repaint();
            }
        });
    }

    @Override
    public AccessibleContext getAccessibleContext() {
        if (accessibleContext == null) {
            accessibleContext = new AccessibleJComponent() {
                private static final long serialVersionUID = 1L;

                @Override
                public AccessibleRole getAccessibleRole() {
                    return AccessibleRole.PUSH_BUTTON;
                }
            };
        }
        return accessibleContext;
    }

    private void toggleWithFlash() {
        if (checkFlashTimer.isRunning()) {
            return;
        }
        checkPreview = true;        // 预览切换后的效果
        repaint();
        checkFlashTimer.restart();  // 稍后真正执行切换
    }

    private void updateAccessibleText() {
        String status = task.isCompleted() ? "已完成" : "未完成";
        String due = task.getDueAt() == null ? "无截止时间"
                : task.dueText(LocalDateTime.now());
        String name = task.getTitle() + "，" + status + "，"
                + task.getPriority().getLabel() + "优先级，" + due
                + (selectionMode ? (selected ? "，已选中" : "，未选中") : "");
        getAccessibleContext().setAccessibleName(name);
        StringBuilder description = new StringBuilder(
                "空格切换完成，Enter 编辑，Delete 删除；批量模式下空格选择。");
        if (!task.getNote().isEmpty()) {
            description.append(" 备注：").append(task.getNote());
        }
        if (!task.getTags().isEmpty()) {
            description.append(" 标签：");
            for (int i = 0; i < task.getTags().size(); i++) {
                if (i > 0) {
                    description.append("、");
                }
                description.append(task.getTags().get(i));
            }
        }
        getAccessibleContext().setAccessibleDescription(description.toString());
    }

    /** 列表按 id 复用时可见当前快照是否已经过期。 */
    public Task getTask() {
        return task;
    }

    /** 由列表根据当前模式/选择集合下发状态；模式切换会取消未完成的完成闪现。 */
    public void configureSelection(boolean mode, boolean isSelected) {
        if (selectionMode != mode) {
            checkFlashTimer.stop();
            checkPreview = false;
            hoverEdit = false;
            hoverDel = false;
        }
        selectionMode = mode;
        selected = isSelected;
        if (mode) {
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }
        updateAccessibleText();
        repaint();
    }

    public boolean isSelected() {
        return selected;
    }

    /** 悬浮提示：完整标题 + 备注 + 创建时间。 */
    private String buildTooltip() {
        StringBuilder sb = new StringBuilder("<html><b>" + escape(task.getTitle()) + "</b>");
        if (!task.getNote().isEmpty()) {
            sb.append("<br>").append(escape(task.getNote()));
        }
        sb.append("<br><font color='#8A91A0'>分类：").append(task.getCategory())
          .append("&#160;&#160;创建于：").append(task.getCreatedAt().toLocalDate())
          .append("</font>");
        StringBuilder more = new StringBuilder();
        if (!task.getTags().isEmpty()) {
            more.append("<br>标签：");
            for (String tag : task.getTags()) {
                more.append("#").append(escape(tag)).append(" ");
            }
        }
        if (task.getEstimatedMinutes() > 0) {
            more.append("<br>预计耗时：").append(task.getEstimatedMinutes()).append(" 分钟");
        }
        if (task.getRecurrence() != todolist.model.Recurrence.NONE) {
            more.append("<br>重复：").append(task.getRecurrenceRule().describe());
        }
        if (task.getRemindBeforeMinutes() > 0) {
            more.append("<br>提醒：截止前 ").append(task.getRemindBeforeMinutes())
                    .append(" 分钟");
        }
        if (!task.getSubtasks().isEmpty()) {
            int done = 0;
            for (todolist.model.Subtask subtask : task.getSubtasks()) {
                if (subtask.isCompleted()) {
                    done++;
                }
            }
            more.append("<br>子任务：").append(done).append("/").append(task.getSubtasks().size());
        }
        return sb.append(more).append("</html>").toString();
    }

    private static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        int w = getWidth(), h = getHeight();

        LocalDateTime now = LocalDateTime.now();
        // ---------- 1. 卡片圆角底 ----------
        Color bg = hover ? mix(Theme.PRIMARY, Theme.CARD, 0.05f) : Theme.CARD;
        Theme.fillRound(g2, 0, 0, w, h, 12, bg);
        // 左侧色条：优先级主色，高度更高、更醒目
        g2.setColor(task.getPriority().getColor());
        g2.fillRoundRect(0, 10, 4, h - 20, 4, 4);
        // 细边框增强层次
        Theme.drawRound(g2, 0, 0, w - 1, h - 1, 12, Theme.LINE);

        // ---------- 2. 圆形勾选框 ----------
        paintCheckbox(g2);

        // ---------- 3. 标题（完成后加删除线） ----------
        Font titleFont = Theme.font(task.isCompleted() ? Font.PLAIN : Font.BOLD, 15);
        g2.setFont(titleFont);
        FontMetrics fm = g2.getFontMetrics();
        Color titleColor = task.isCompleted() ? Theme.TEXT_DONE : Theme.TEXT_MAIN;
        String title = ellipsis(g2, task.getTitle(), w - 220);
        int titleX = checkRect.x + checkRect.width + 8;
        int titleY = 30;
        g2.setColor(titleColor);
        g2.drawString(title, titleX, titleY);
        if (task.isCompleted()) {
            int ly = titleY - fm.getHeight() / 2 + 2;
            g2.setColor(Theme.TEXT_DONE);
            g2.drawLine(titleX, ly, titleX + fm.stringWidth(title), ly);
        }

        // ---------- 4. 标签行：优先级 / 分类 / 截止日期 ----------
        int chipY = 44;
        int x = titleX;
        x = drawChip(g2, x, chipY, "优先级·" + task.getPriority().getLabel(),
                task.getPriority().getColor(), Theme.tint(task.getPriority().getColor())) + 8;
        Color catColor = Theme.categoryColor(task.getCategory());
        x = drawChip(g2, x, chipY, task.getCategory(), catColor, Theme.tint(catColor)) + 8;
        // 截止日期标签：逾期红色、今日到期橙色、普通灰色
        if (task.getDueDate() != null) {
            boolean overdue = task.isOverdue(now);
            boolean today = task.isDueToday(now);
            Color dueFg = overdue ? Theme.OVERDUE : (today ? Theme.DUE_TODAY : Theme.TEXT_SUB);
            Color dueBg = overdue ? Theme.tint(Theme.OVERDUE)
                    : (today ? Theme.tint(Theme.DUE_TODAY) : Theme.FIELD_BG);
            String dueLabel = "\u2691 " + task.dueText(now);   // ⚑ 小旗图标
            if (task.getRecurrence() != todolist.model.Recurrence.NONE) {
                dueLabel += " · " + task.getRecurrence().getLabel();
            }
            x = drawChip(g2, x, chipY, dueLabel, dueFg, dueBg) + 8;
        }
        int maxChipX = w - 92;
        if (!task.getSubtasks().isEmpty()) {
            int done = 0;
            for (todolist.model.Subtask subtask : task.getSubtasks()) {
                if (subtask.isCompleted()) {
                    done++;
                }
            }
            String text = "子任务 " + done + "/" + task.getSubtasks().size();
            int width = chipWidth(g2, text) + 8;
            if (x + width <= maxChipX) {
                x = drawChip(g2, x, chipY, text, Theme.PRIMARY, Theme.tint(Theme.PRIMARY)) + 8;
            }
        }
        for (int i = 0; i < task.getTags().size(); i++) {
            String text = "#" + task.getTags().get(i);
            int width = chipWidth(g2, text) + 8;
            if (x + width > maxChipX) {
                int more = task.getTags().size() - i;
                if (more > 0 && x + chipWidth(g2, "+" + more) + 8 <= maxChipX) {
                    drawChip(g2, x, chipY, "+" + more, Theme.TEXT_SUB, Theme.FIELD_BG);
                }
                break;
            }
            x = drawChip(g2, x, chipY, text, Theme.TEXT_SUB, Theme.FIELD_BG) + 8;
        }

        // ---------- 5. 右侧悬浮操作按钮 ----------
        paintActions(g2, w, h);
        if (isFocusOwner()) {
            g2.setColor(Theme.PRIMARY);
            g2.setStroke(new java.awt.BasicStroke(2.2f));
            g2.drawRoundRect(1, 1, w - 2, h - 2, 12, 12);
        }
        g2.dispose();
    }

    /** 绘制圆形勾选框：未完成为空心圆，完成为实心蓝圆+白色对勾。 */
    private void paintCheckbox(Graphics2D g2) {
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        if (selectionMode) {
            paintSelectionBox(g2);
            return;
        }
        int cx = checkRect.x + checkRect.width / 2;
        int cy = checkRect.y + checkRect.height / 2;
        int r = checkRect.width / 2;
        // 按下勾选框后的闪现期间，按「切换后的状态」预览，让用户确认点击已生效
        boolean showChecked = checkPreview ? !task.isCompleted() : task.isCompleted();
        if (showChecked) {
            g2.setColor(Theme.PRIMARY);
            g2.fillOval(cx - r, cy - r, r * 2, r * 2);
            g2.setColor(Color.WHITE);
            g2.setStroke(new java.awt.BasicStroke(2.4f, java.awt.BasicStroke.CAP_ROUND,
                    java.awt.BasicStroke.JOIN_ROUND));
            g2.drawLine(cx - 6, cy, cx - 2, cy + 5);
            g2.drawLine(cx - 2, cy + 5, cx + 6, cy - 5);
        } else {
            g2.setStroke(new java.awt.BasicStroke(2f));
            g2.setColor(hover || checkPreview ? Theme.PRIMARY : Theme.TEXT_DONE);
            g2.drawOval(cx - r, cy - r, r * 2, r * 2);
        }
    }

    /** 批量模式下的方形选择框：选中为蓝底白勾，未选为空心方框。 */
    private void paintSelectionBox(Graphics2D g2) {
        int x = checkRect.x + 2;
        int y = checkRect.y + 2;
        int size = checkRect.width - 4;
        if (selected) {
            g2.setColor(Theme.PRIMARY);
            g2.fillRoundRect(x, y, size, size, 7, 7);
            g2.setColor(Color.WHITE);
            g2.setStroke(new java.awt.BasicStroke(2.4f, java.awt.BasicStroke.CAP_ROUND,
                    java.awt.BasicStroke.JOIN_ROUND));
            g2.drawLine(x + 6, y + size / 2, x + 10, y + size / 2 + 4);
            g2.drawLine(x + 10, y + size / 2 + 4, x + size - 6, y + 6);
        } else {
            g2.setStroke(new java.awt.BasicStroke(2f));
            g2.setColor(hover ? Theme.PRIMARY : Theme.TEXT_DONE);
            g2.drawRoundRect(x, y, size, size, 7, 7);
        }
    }

    /** 绘制右上角的「编辑 / 删除」文字按钮（仅悬停时显示）。 */
    private void paintActions(Graphics2D g2, int w, int h) {
        if (!hover || selectionMode) {
            return;
        }
        Font f = Theme.font(Font.PLAIN, 13);
        g2.setFont(f);
        FontMetrics fm = g2.getFontMetrics();
        int btnW = fm.stringWidth("编辑") + 16;
        int btnH = 26;
        int by = (h - btnH) / 2;
        delRect.setBounds(w - 14 - btnW, by, btnW, btnH);
        editRect.setBounds(delRect.x - btnW - 8, by, btnW, btnH);

        drawTextButton(g2, editRect, "编辑", hoverEdit ? Theme.PRIMARY : Theme.TEXT_SUB,
                hoverEdit ? Theme.tint(Theme.PRIMARY) : Theme.FIELD_BG);
        drawTextButton(g2, delRect, "删除", hoverDel ? Theme.OVERDUE : Theme.TEXT_SUB,
                hoverDel ? Theme.tint(Theme.OVERDUE) : Theme.FIELD_BG);
    }

    private void drawTextButton(Graphics2D g2, Rectangle rect, String text, Color fg, Color bg) {
        Theme.fillRound(g2, rect.x, rect.y, rect.width, rect.height, 8, bg);
        g2.setFont(Theme.font(Font.PLAIN, 13));
        FontMetrics fm = g2.getFontMetrics();
        g2.setColor(fg);
        g2.drawString(text,
                rect.x + (rect.width - fm.stringWidth(text)) / 2,
                rect.y + (rect.height - fm.getHeight()) / 2 + fm.getAscent());
    }

    /**
     * 绘制一个圆角小标签（如「优先级·高」「工作」「还剩3天」）。
     *
     * @return 标签右边界 x 坐标（方便串联绘制多个标签）
     */
    private int drawChip(Graphics2D g2, int x, int y, String text, Color fg, Color bg) {
        g2.setFont(Theme.font(Font.PLAIN, 12));
        FontMetrics fm = g2.getFontMetrics();
        int chipW = fm.stringWidth(text) + 16;
        int chipH = 20;
        Theme.fillRound(g2, x, y, chipW, chipH, 7, bg);
        g2.setColor(fg);
        g2.drawString(text, x + 8, y + chipH / 2 - fm.getHeight() / 2 + fm.getAscent());
        return x + chipW;
    }

    private int chipWidth(Graphics2D g2, String text) {
        g2.setFont(Theme.font(Font.PLAIN, 12));
        return g2.getFontMetrics().stringWidth(text) + 16;
    }

    /** 文本过长时截断并追加省略号。 */
    private String ellipsis(Graphics2D g2, String text, int maxWidth) {
        FontMetrics fm = g2.getFontMetrics();
        if (fm.stringWidth(text) <= maxWidth) {
            return text;
        }
        String trimmed = text;
        while (trimmed.length() > 1 && fm.stringWidth(trimmed + "…") > maxWidth) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed + "…";
    }

    /** 按比例混合两种颜色（用于生成标签浅色底）。 */
    private static Color mix(Color a, Color b, float ratio) {
        int r = (int) (a.getRed() * ratio + b.getRed() * (1 - ratio));
        int gg = (int) (a.getGreen() * ratio + b.getGreen() * (1 - ratio));
        int bl = (int) (a.getBlue() * ratio + b.getBlue() * (1 - ratio));
        return new Color(r, gg, bl);
    }
}
