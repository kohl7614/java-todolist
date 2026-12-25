package todolist.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.image.BufferedImage;
import java.time.format.DateTimeFormatter;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;

import todolist.reminder.Reminder;
import todolist.reminder.ReminderNotifier;

/**
 * Swing 提醒展示：优先用系统托盘消息，不支持托盘时退回模态提示。
 * 多个主窗口重建共用同一个托盘图标，不会重复添加。
 */
public class SwingReminderNotifier implements ReminderNotifier {

    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static TrayIcon trayIcon;
    private static boolean trayTried;

    @Override
    public void notify(final Reminder reminder) {
        if (reminder == null) {
            return;
        }
        Runnable task = new Runnable() {
            @Override
            public void run() {
                String text = "任务到期：" + reminder.getTitle()
                        + "\n截止时间：" + reminder.getDueAt().format(TIME_FORMAT);
                if (ensureTrayIcon()) {
                    try {
                        trayIcon.displayMessage("EasyToDo 到期提醒", text,
                                TrayIcon.MessageType.INFO);
                        return;
                    } catch (RuntimeException ignored) {
                        // 托盘调用失败则走弹窗兜底
                    }
                }
                JOptionPane.showMessageDialog(null, text, "EasyToDo 到期提醒",
                        JOptionPane.INFORMATION_MESSAGE);
            }
        };
        if (SwingUtilities.isEventDispatchThread()) {
            task.run();
        } else {
            SwingUtilities.invokeLater(task);
        }
    }

    private static synchronized boolean ensureTrayIcon() {
        if (trayTried) {
            return trayIcon != null;
        }
        trayTried = true;
        if (!SystemTray.isSupported()) {
            return false;
        }
        try {
            TrayIcon icon = new TrayIcon(createTrayImage(), "EasyToDo");
            icon.setImageAutoSize(true);
            icon.setToolTip("EasyToDo 任务清单");
            SystemTray.getSystemTray().add(icon);
            trayIcon = icon;
            return true;
        } catch (Exception e) {
            trayIcon = null;
            return false;
        }
    }

    private static BufferedImage createTrayImage() {
        BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = image.createGraphics();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setColor(Theme.PRIMARY);
        g2.fillRoundRect(1, 1, 14, 14, 7, 7);
        g2.setColor(Color.WHITE);
        g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2.drawLine(4, 8, 7, 11);
        g2.drawLine(7, 11, 12, 5);
        g2.dispose();
        return image;
    }
}
