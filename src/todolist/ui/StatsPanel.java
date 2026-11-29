package todolist.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.Map;

import javax.swing.JPanel;

import todolist.model.Priority;
import todolist.service.TaskChangeListener;
import todolist.service.TaskService;
import todolist.service.TaskStats;

/**
 * 统计分析面板（全部用 Graphics2D 手绘，不依赖第三方图表库）。
 * <p>布局自上而下：四个数字指标卡（总数/已完成/待办/逾期）、
 * 完成率圆环图、优先级分布与分类分布两幅横向条形图。
 * 实现观察者接口，任务数据变化时自动重绘。</p>
 */
public class StatsPanel extends JPanel implements TaskChangeListener {

    private static final long serialVersionUID = 1L;

    private final TaskService service;
    private TaskStats stats;

    public StatsPanel(TaskService service) {
        this.service = service;
        setBackground(Theme.BG);
        setOpaque(true);
        refresh();
    }

    /** 观察者回调：重新取数并重绘。 */
    @Override
    public void onTasksChanged() {
        refresh();
    }

    private void refresh() {
        this.stats = service.statistics();
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        int w = getWidth();
        int pad = 24;
        int cardW = (w - pad * 2 - 16 * 3) / 4;

        // ---------- 1. 四个指标卡 ----------
        drawStatCard(g2, pad, 24, cardW, 96, "任务总数", String.valueOf(stats.getTotal()),
                Theme.PRIMARY);
        drawStatCard(g2, pad + (cardW + 16), 24, cardW, 96, "已完成",
                String.valueOf(stats.getDoneCount()), new Color(0x2F9E44));
        drawStatCard(g2, pad + (cardW + 16) * 2, 24, cardW, 96, "待办中",
                String.valueOf(stats.getTodoCount()), Theme.DUE_TODAY);
        drawStatCard(g2, pad + (cardW + 16) * 3, 24, cardW, 96, "已逾期",
                String.valueOf(stats.getOverdueCount()), Theme.OVERDUE);

        // ---------- 2. 完成率圆环 ----------
        int ringSize = 190;
        int ringX = pad + 36;
        int ringY = 156;
        Theme.fillRound(g2, pad, ringY - 24, 260, 248, 14, Theme.CARD);
        drawProgressRing(g2, ringX, ringY, ringSize, stats.getCompletionRate());

        // ---------- 3. 分类分布 ----------
        int rightPanelX = pad + 276;
        int rightPanelW = w - rightPanelX - pad;
        Theme.fillRound(g2, rightPanelX, ringY - 24, rightPanelW, 248, 14, Theme.CARD);
        g2.setColor(Theme.TEXT_MAIN);
        g2.setFont(Theme.font(Font.BOLD, 14));
        g2.drawString("分类分布", rightPanelX + 20, ringY - 2);
        int barY = ringY + 16;
        for (Map.Entry<String, Integer> e : stats.getCategoryCounts().entrySet()) {
            barY = drawHBar(g2, rightPanelX + 20, barY, rightPanelW - 40, e.getKey(),
                    Theme.categoryColor(e.getKey()), e.getValue(), stats.getTotal()) + 8;
        }
        if (stats.getCategoryCounts().isEmpty()) {
            g2.setColor(Theme.TEXT_SUB);
            g2.setFont(Theme.font(Font.PLAIN, 13));
            g2.drawString("暂无数据", rightPanelX + 20, barY);
        }

        // ---------- 4. 优先级分布 ----------
        int priPanelY = ringY + 248;
        Theme.fillRound(g2, pad, priPanelY, w - pad * 2, 200, 14, Theme.CARD);
        g2.setColor(Theme.TEXT_MAIN);
        g2.setFont(Theme.font(Font.BOLD, 14));
        g2.drawString("优先级分布", pad + 20, priPanelY + 26);
        int pbarY = priPanelY + 44;
        for (Map.Entry<Priority, Integer> e : stats.getPriorityCounts().entrySet()) {
            pbarY = drawHBar(g2, pad + 20, pbarY, w - pad * 2 - 40,
                    e.getKey().getLabel() + "优先级", e.getKey().getColor(),
                    e.getValue(), stats.getTotal()) + 10;
        }
        g2.dispose();
    }

    /** 绘制一个指标卡：圆角白底 + 彩色数字 + 灰色标题。 */
    private void drawStatCard(Graphics2D g2, int x, int y, int w, int h,
                              String label, String value, Color accent) {
        Theme.fillRound(g2, x, y, w, h, 14, Theme.CARD);
        // 顶部彩色装饰条
        g2.setColor(accent);
        g2.fillRoundRect(x + 16, y + 14, 22, 4, 2, 2);
        g2.setFont(Theme.font(Font.PLAIN, 13));
        g2.setColor(Theme.TEXT_SUB);
        g2.drawString(label, x + 16, y + 40);
        g2.setFont(Theme.font(Font.BOLD, 30));
        g2.setColor(Theme.TEXT_MAIN);
        g2.drawString(value, x + 16, y + 76);
    }

    /**
     * 绘制完成率进度圆环：底环浅灰，进度环按完成率绘制圆弧，
     * 使用蓝→青渐变色，中心显示百分比数字。
     */
    private void drawProgressRing(Graphics2D g2, int cx, int cy, int size, double rate) {
        int diameter = size - 28;
        g2.setStroke(new BasicStroke(16f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_BEVEL));
        // 底环
        g2.setColor(new Color(0xE9ECF5));
        g2.drawOval(cx + 14, cy + 14, diameter, diameter);
        // 进度环（从顶部顺时针）
        if (rate > 0) {
            g2.setPaint(new GradientPaint(cx, cy, Theme.PRIMARY,
                    cx + size, cy + size, new Color(0x22B8A6)));
            double angle = 360.0 * Math.min(rate, 1.0);
            g2.drawArc(cx + 14, cy + 14, diameter, diameter, 90, -(int) angle);
        }
        // 中心文字：百分比 + 标题
        g2.setColor(Theme.TEXT_MAIN);
        g2.setFont(Theme.font(Font.BOLD, 30));
        String pct = (int) Math.round(rate * 100) + "%";
        FontMetrics fm = g2.getFontMetrics();
        g2.drawString(pct, cx + size / 2 - fm.stringWidth(pct) / 2 + 14, cy + size / 2 + 4);
        g2.setFont(Theme.font(Font.PLAIN, 13));
        g2.setColor(Theme.TEXT_SUB);
        g2.drawString("任务完成率", cx + size / 2 - g2.getFontMetrics().stringWidth("任务完成率") / 2 + 14,
                cy + size / 2 + 30);
    }

    /**
     * 绘制一行横向条形图：左侧标签、中间圆角条、右侧数量。
     *
     * @return 条形图底部的 y 坐标（方便连续绘制多行）
     */
    private int drawHBar(Graphics2D g2, int x, int y, int width,
                         String label, Color color, int count, int total) {
        g2.setFont(Theme.font(Font.PLAIN, 13));
        FontMetrics fm = g2.getFontMetrics();
        g2.setColor(Theme.TEXT_MAIN);
        g2.drawString(label, x, y + fm.getAscent() + 2);

        int labelW = Math.max(fm.stringWidth(label), 70);
        int countW = 44;
        int barX = x + labelW + 10;
        int barW = Math.max(width - labelW - countW - 20, 60);
        int barH = 12;
        // 轨道
        Theme.fillRound(g2, barX, y + 6, barW, barH, 6, new Color(0xEDEFF6));
        // 数据条（数量为 0 时画一个最小圆点宽度）
        int fillW = total == 0 ? 0 : Math.max((int) (barW * ((double) count / total)), count > 0 ? 8 : 0);
        if (fillW > 0) {
            Theme.fillRound(g2, barX, y + 6, fillW, barH, 6, color);
        }
        g2.setColor(Theme.TEXT_SUB);
        String cnt = count + " 项";
        g2.drawString(cnt, x + width - fm.stringWidth(cnt), y + fm.getAscent() + 2);
        return y + 34;
    }

    @Override
    public java.awt.Dimension getPreferredSize() {
        return new java.awt.Dimension(0, 660);
    }
}
