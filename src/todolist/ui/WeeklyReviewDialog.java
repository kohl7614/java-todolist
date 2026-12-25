package todolist.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Window;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JDialog;
import javax.swing.JEditorPane;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;

import todolist.model.FocusSession;
import todolist.model.Task;
import todolist.service.TaskService;
import todolist.service.WeeklyReview;
import todolist.storage.FocusHistoryStore;

/**
 * 周复盘弹窗：本周完成、专注时长与预计耗时对照、按天分布、任务与专注记录。
 */
public class WeeklyReviewDialog extends JDialog {

    private static final long serialVersionUID = 1L;
    private static final String[] WEEKDAYS = {
            "周一", "周二", "周三", "周四", "周五", "周六", "周日"
    };
    private static final DateTimeFormatter RANGE_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter SESSION_FORMAT =
            DateTimeFormatter.ofPattern("MM-dd HH:mm");

    public WeeklyReviewDialog(Window owner, TaskService service,
                              FocusHistoryStore historyStore) {
        super(owner, "周复盘", ModalityType.MODELESS);
        FocusHistoryStore store = historyStore == null
                ? FocusHistoryStore.inMemory() : historyStore;
        WeeklyReview review = WeeklyReview.of(service, store.getAll(),
                LocalDateTime.now(service.getClock()));
        setSize(760, 760);
        setLocationRelativeTo(owner);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        getContentPane().setBackground(Theme.CARD);
        getContentPane().setLayout(new BorderLayout());
        getContentPane().add(buildHeader(review), BorderLayout.NORTH);
        JPanel center = new JPanel(new BorderLayout(0, 6));
        center.setBackground(Theme.CARD);
        center.setBorder(BorderFactory.createEmptyBorder(8, 16, 0, 16));
        center.add(buildSummary(review), BorderLayout.NORTH);

        JEditorPane body = new JEditorPane("text/html", buildHtml(review));
        body.setEditable(false);
        body.setBackground(Theme.CARD);
        body.setForeground(Theme.TEXT_MAIN);
        body.setFont(Theme.font(Font.PLAIN, 13));
        body.putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, Boolean.TRUE);
        body.getAccessibleContext().setAccessibleName("周复盘内容");
        JScrollPane scroll = new JScrollPane(body);
        scroll.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 6));
        scroll.getViewport().setBackground(Theme.CARD);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        center.add(scroll, BorderLayout.CENTER);
        getContentPane().add(center, BorderLayout.CENTER);
        getContentPane().add(buildFooter(), BorderLayout.SOUTH);
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                scroll.getVerticalScrollBar().setValue(0);
                body.setCaretPosition(0);
            }
        });
    }

    private JPanel buildSummary(WeeklyReview review) {
        JPanel summary = new JPanel(new BorderLayout(0, 6));
        summary.setOpaque(false);
        JPanel cards = new JPanel(new GridLayout(1, 5, 8, 0));
        cards.setOpaque(false);
        cards.add(statCard("本周完成", review.getCompletedCount() + " 项", Theme.PRIMARY));
        cards.add(statCard("专注次数", review.getFocusSessionCount() + " 次", Theme.PRIMARY));
        cards.add(statCard("专注时长", formatDuration(review.getFocusSeconds()),
                Theme.ACCENT));
        cards.add(statCard("预计耗时", review.getEstimatedMinutes() + " 分钟",
                Theme.TEXT_SUB));
        cards.add(statCard("差异",
                formatDelta(review.getDeltaMinutes()), Theme.PRIMARY));
        summary.add(cards, BorderLayout.NORTH);
        JLabel compare = new JLabel(compareText(review));
        compare.setFont(Theme.font(Font.PLAIN, 13));
        compare.setForeground(Theme.TEXT_MAIN);
        compare.setBorder(BorderFactory.createEmptyBorder(2, 2, 4, 2));
        summary.add(compare, BorderLayout.SOUTH);
        return summary;
    }

    private JPanel statCard(String label, String value, Color accent) {
        JPanel card = new JPanel(new GridLayout(2, 1, 0, 2));
        card.setBackground(Theme.FIELD_BG);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Theme.LINE, 1, true),
                BorderFactory.createEmptyBorder(8, 10, 8, 10)));
        JLabel valueLabel = new JLabel(value);
        valueLabel.setFont(Theme.font(Font.BOLD, 20));
        valueLabel.setForeground(accent);
        JLabel nameLabel = new JLabel(label);
        nameLabel.setFont(Theme.font(Font.PLAIN, 12));
        nameLabel.setForeground(Theme.TEXT_SUB);
        card.add(valueLabel);
        card.add(nameLabel);
        return card;
    }

    private static String formatDelta(int delta) {
        return delta > 0 ? "+" + delta + " 分钟"
                : (delta < 0 ? "-" + (-delta) + " 分钟" : "0 分钟");
    }

    private JPanel buildHeader(WeeklyReview review) {
        JPanel header = new JPanel(new BorderLayout(0, 4));
        header.setBackground(Theme.CARD);
        header.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.LINE),
                BorderFactory.createEmptyBorder(18, 22, 12, 22)));
        JLabel title = new JLabel("▦ 周复盘");
        title.setFont(Theme.font(Font.BOLD, 20));
        title.setForeground(Theme.TEXT_MAIN);
        header.add(title, BorderLayout.NORTH);
        JLabel range = new JLabel(review.getWeekStart().format(RANGE_FORMAT) + " 至 "
                + review.getWeekEndExclusive().minusDays(1).format(RANGE_FORMAT)
                + " · 周一为一周起点");
        range.setFont(Theme.font(Font.PLAIN, 12));
        range.setForeground(Theme.TEXT_SUB);
        header.add(range, BorderLayout.SOUTH);
        return header;
    }

    private JPanel buildFooter() {
        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 10));
        footer.setBackground(Theme.CARD);
        PillButton close = new PillButton("关闭", false);
        close.setPreferredSize(new Dimension(80, 32));
        close.onClick(new Runnable() {
            @Override
            public void run() {
                dispose();
            }
        });
        footer.add(close);
        return footer;
    }

    static String buildHtml(WeeklyReview review) {
        String card = hex(Theme.CARD);
        String bg = hex(Theme.BG);
        String text = hex(Theme.TEXT_MAIN);
        String sub = hex(Theme.TEXT_SUB);
        String accent = hex(Theme.PRIMARY);
        StringBuilder sb = new StringBuilder();
        sb.append("<html><body style='font-family:sans-serif; background-color:")
                .append(bg).append("; color:").append(text).append("'>");
        sb.append("<h3 style='color:").append(accent).append("'>按天分布</h3>");
        sb.append("<table width='100%' cellspacing='0' cellpadding='4' border='1'>")
                .append("<tr style='background-color:").append(card).append("'>")
                .append("<th align='left'>日期</th><th>完成</th><th>专注</th></tr>");
        for (int i = 0; i < 7; i++) {
            sb.append("<tr><td>").append(WEEKDAYS[i]).append("</td><td align='center'>")
                    .append(review.getCompletedByDay()[i])
                    .append(" 项</td><td align='center'>")
                    .append(formatDuration(review.getFocusSecondsByDay()[i]))
                    .append("</td></tr>");
        }
        sb.append("</table>");
        sb.append("<h3 style='color:").append(accent).append("'>本周完成的任务</h3>");
        List<Task> completed = review.getCompletedTasks();
        if (completed.isEmpty()) {
            sb.append("<p style='color:").append(sub).append("'>本周还没有完成的任务。</p>");
        } else {
            sb.append("<ul>");
            int limit = Math.min(20, completed.size());
            for (int i = 0; i < limit; i++) {
                Task task = completed.get(i);
                sb.append("<li>").append(escape(task.getTitle()));
                if (task.getEstimatedMinutes() > 0) {
                    sb.append(" <span style='color:").append(sub).append("'>· 预计 ")
                            .append(task.getEstimatedMinutes()).append(" 分钟</span>");
                }
                sb.append("</li>");
            }
            sb.append("</ul>");
            if (completed.size() > limit) {
                sb.append("<p style='color:").append(sub).append("'>还有 ")
                        .append(completed.size() - limit).append(" 项…</p>");
            }
        }
        sb.append("<h3 style='color:").append(accent).append("'>最近专注记录</h3>");
        List<FocusSession> sessions = review.getFocusSessions();
        if (sessions.isEmpty()) {
            sb.append("<p style='color:").append(sub)
                    .append("'>本周还没有完成的专注记录。打开「专注」并完成一次计时后会出现在这里。</p>");
        } else {
            sb.append("<ul>");
            int limit = Math.min(12, sessions.size());
            for (int i = 0; i < limit; i++) {
                FocusSession session = sessions.get(i);
                sb.append("<li>").append(session.getStartedAt().format(SESSION_FORMAT))
                        .append(" · ").append(formatDuration(session.getFocusedSeconds()))
                        .append(" · ").append(escape(session.getTaskTitle())).append("</li>");
            }
            sb.append("</ul>");
            if (sessions.size() > limit) {
                sb.append("<p style='color:").append(sub).append("'>还有 ")
                        .append(sessions.size() - limit).append(" 条…</p>");
            }
        }
        sb.append("<p style='color:").append(sub)
                .append("'>专注时长包含自由专注；与预计耗时对照仅作投入参考。</p>");
        sb.append("</body></html>");
        return sb.toString();
    }

    private static String compareText(WeeklyReview review) {
        int focus = review.getFocusMinutes();
        int estimate = review.getEstimatedMinutes();
        int delta = review.getDeltaMinutes();
        if (estimate == 0 && focus == 0) {
            return "本周还没有预计耗时和专注记录可用于对照。";
        }
        if (estimate == 0) {
            return "本周已完成任务没有填写预计耗时；已记录专注 " + focus + " 分钟。";
        }
        if (focus == 0) {
            return "本周完成任务预计 " + estimate + " 分钟；暂时没有专注记录。";
        }
        String relation = delta > 0 ? "多 " + delta + " 分钟"
                : (delta < 0 ? "少 " + (-delta) + " 分钟" : "持平");
        return "本周完成任务预计 " + estimate + " 分钟，已记录专注 " + focus
                + " 分钟，专注比预计" + relation + "。";
    }

    private static String formatDuration(int seconds) {
        if (seconds >= 60) {
            int minutes = seconds / 60;
            int rest = seconds % 60;
            return rest == 0 ? minutes + " 分钟" : minutes + " 分 " + rest + " 秒";
        }
        return seconds + " 秒";
    }

    private static String hex(Color color) {
        return String.format("#%02x%02x%02x", color.getRed(), color.getGreen(), color.getBlue());
    }

    private static String escape(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
