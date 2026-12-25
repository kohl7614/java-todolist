package todolist.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.time.format.DateTimeFormatter;
import java.util.Map;

import javax.swing.JPanel;

import todolist.model.Priority;
import todolist.service.CompletionTrend;
import todolist.service.TaskChangeListener;
import todolist.service.TaskChangeSet;
import todolist.service.TaskService;
import todolist.service.TaskStats;

/**
 * 统计分析面板：指标卡、完成率圆环、分类/优先级分布、近 7 天完成趋势。
 * 全用 Graphics2D 自绘，不依赖图表库。
 */
public class StatsPanel extends JPanel implements TaskChangeListener {

    private static final long serialVersionUID = 1L;
    private static final DateTimeFormatter DAY_FORMAT = DateTimeFormatter.ofPattern("MM-dd");

    private final TaskService service;
    private TaskStats stats;
    private CompletionTrend trend;

    public StatsPanel(TaskService service) {
        this.service = service;
        setBackground(Theme.BG);
        setOpaque(true);
        refresh();
    }

    @Override
    public void onTasksChanged(TaskChangeSet changes) {
        refresh();
    }

    private void refresh() {
        this.stats = service.statistics();
        this.trend = service.completionTrend(7);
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
        int cardW = Math.max(80, (w - pad * 2 - 16 * 3) / 4);

        drawStatCard(g2, pad, 24, cardW, 96, "任务总数", String.valueOf(stats.getTotal()),
                Theme.PRIMARY);
        drawStatCard(g2, pad + (cardW + 16), 24, cardW, 96, "已完成",
                String.valueOf(stats.getDoneCount()), Theme.ACCENT);
        drawStatCard(g2, pad + (cardW + 16) * 2, 24, cardW, 96, "待办中",
                String.valueOf(stats.getTodoCount()), Theme.DUE_TODAY);
        drawStatCard(g2, pad + (cardW + 16) * 3, 24, cardW, 96, "已逾期",
                String.valueOf(stats.getOverdueCount()), Theme.OVERDUE);

        int ringSize = 190;
        int ringX = pad + 36;
        int ringY = 156;
        Theme.fillRound(g2, pad, ringY - 24, 260, 248, 14, Theme.CARD);
        drawProgressRing(g2, ringX, ringY, ringSize, stats.getCompletionRate());

        int rightPanelX = pad + 276;
        int rightPanelW = Math.max(180, w - rightPanelX - pad);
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
        drawTrend(g2, pad, priPanelY + 216, w - pad * 2, 244);
        g2.dispose();
    }

    private void drawTrend(Graphics2D g2, int x, int y, int width, int height) {
        Theme.fillRound(g2, x, y, width, height, 14, Theme.CARD);
        g2.setColor(Theme.TEXT_MAIN);
        g2.setFont(Theme.font(Font.BOLD, 14));
        g2.drawString("最近 7 天完成趋势", x + 20, y + 28);
        g2.setColor(Theme.TEXT_SUB);
        g2.setFont(Theme.font(Font.PLAIN, 12));
        String totalText = "共完成 " + trend.getTotal() + " 项";
        FontMetrics totalMetrics = g2.getFontMetrics();
        g2.drawString(totalText, x + width - 20 - totalMetrics.stringWidth(totalText), y + 28);

        int left = x + 30;
        int right = x + width - 24;
        int top = y + 58;
        int bottom = y + height - 34;
        int plotHeight = bottom - top;
        int n = Math.max(1, trend.getDays().size());
        int step = (right - left) / n;
        int max = Math.max(1, trend.getMaxCount());
        g2.setColor(Theme.LINE);
        g2.drawLine(left, bottom, right, bottom);
        if (trend.getMaxCount() == 0) {
            g2.setColor(Theme.TEXT_SUB);
            g2.setFont(Theme.font(Font.PLAIN, 13));
            String empty = "最近 7 天还没有完成记录";
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(empty, x + (width - fm.stringWidth(empty)) / 2, top + plotHeight / 2);
            return;
        }
        for (int i = 0; i < trend.getDays().size(); i++) {
            CompletionTrend.DayCount day = trend.getDays().get(i);
            int slotX = left + i * step;
            int barW = Math.min(34, Math.max(8, step - 16));
            int barX = slotX + (step - barW) / 2;
            int barH = (int) Math.round(plotHeight * (day.getCount() / (double) max));
            if (barH > 0) {
                Theme.fillRound(g2, barX, bottom - barH, barW, barH, Math.min(6, barH), Theme.PRIMARY);
            }
            g2.setFont(Theme.font(Font.PLAIN, 11));
            g2.setColor(Theme.TEXT_SUB);
            String date = day.getDate().format(DAY_FORMAT);
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(date, slotX + (step - fm.stringWidth(date)) / 2, bottom + 17);
            if (day.getCount() > 0) {
                String count = String.valueOf(day.getCount());
                g2.setFont(Theme.font(Font.BOLD, 11));
                g2.setColor(Theme.TEXT_MAIN);
                g2.drawString(count, slotX + (step - g2.getFontMetrics().stringWidth(count)) / 2,
                        bottom - barH - 6);
            }
        }
    }

    private void drawStatCard(Graphics2D g2, int x, int y, int w, int h,
                              String label, String value, Color accent) {
        Theme.fillRound(g2, x, y, w, h, 14, Theme.CARD);
        g2.setColor(accent);
        g2.fillRoundRect(x + 16, y + 14, 22, 4, 2, 2);
        g2.setFont(Theme.font(Font.PLAIN, 13));
        g2.setColor(Theme.TEXT_SUB);
        g2.drawString(label, x + 16, y + 40);
        g2.setFont(Theme.font(Font.BOLD, 30));
        g2.setColor(Theme.TEXT_MAIN);
        g2.drawString(value, x + 16, y + 76);
    }

    private void drawProgressRing(Graphics2D g2, int cx, int cy, int size, double rate) {
        int diameter = size - 28;
        g2.setStroke(new BasicStroke(16f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_BEVEL));
        g2.setColor(Theme.FIELD_BG);
        g2.drawOval(cx + 14, cy + 14, diameter, diameter);
        if (rate > 0) {
            g2.setPaint(new GradientPaint(cx, cy, Theme.PRIMARY,
                    cx + size, cy + size, Theme.ACCENT));
            double angle = 360.0 * Math.min(rate, 1.0);
            g2.drawArc(cx + 14, cy + 14, diameter, diameter, 90, -(int) angle);
        }
        g2.setColor(Theme.TEXT_MAIN);
        g2.setFont(Theme.font(Font.BOLD, 30));
        String pct = (int) Math.round(rate * 100) + "%";
        FontMetrics fm = g2.getFontMetrics();
        g2.drawString(pct, cx + size / 2 - fm.stringWidth(pct) / 2 + 14, cy + size / 2 + 4);
        g2.setFont(Theme.font(Font.PLAIN, 13));
        g2.setColor(Theme.TEXT_SUB);
        g2.drawString("任务完成率", cx + size / 2
                        - g2.getFontMetrics().stringWidth("任务完成率") / 2 + 14,
                cy + size / 2 + 30);
    }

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
        Theme.fillRound(g2, barX, y + 6, barW, barH, 6, Theme.FIELD_BG);
        int fillW = total == 0 ? 0 : Math.max((int) (barW * ((double) count / total)),
                count > 0 ? 8 : 0);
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
        return new java.awt.Dimension(0, 900);
    }
}
