package todolist.ui;

import java.beans.PropertyChangeEvent;
import java.beans.PropertyChangeListener;
import java.time.format.DateTimeFormatter;

import javax.swing.JDialog;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;

import todolist.reminder.Reminder;
import todolist.reminder.ReminderNotifier;
import todolist.reminder.ReminderSnoozeHandler;

/**
 * Swing 提醒展示：非模态对话框带「10 分钟后提醒」「1 小时后提醒」「知道了」。
 * 选择稍后提醒后通过 {@link ReminderSnoozeHandler} 交回 MainFrame 持久化，
 * 不阻塞 EDT，也不依赖系统托盘。
 */
public class SwingReminderNotifier implements ReminderNotifier {

    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final ReminderSnoozeHandler snoozeHandler;

    public SwingReminderNotifier() {
        this(null);
    }

    public SwingReminderNotifier(ReminderSnoozeHandler snoozeHandler) {
        this.snoozeHandler = snoozeHandler;
    }

    @Override
    public void notify(final Reminder reminder) {
        if (reminder == null) {
            return;
        }
        if (SwingUtilities.isEventDispatchThread()) {
            showDialog(reminder);
        } else {
            SwingUtilities.invokeLater(new Runnable() {
                @Override
                public void run() {
                    showDialog(reminder);
                }
            });
        }
    }

    private void showDialog(final Reminder reminder) {
        String text = "任务提醒：" + reminder.getTitle()
                + "\n截止时间：" + reminder.getDueAt().format(TIME_FORMAT);
        if (reminder.getRemindBeforeMinutes() > 0) {
            text += "\n提前 " + reminder.getRemindBeforeMinutes() + " 分钟提醒";
        }
        Object[] options = {"10 分钟后提醒", "1 小时后提醒", "知道了"};
        final JOptionPane pane = new JOptionPane(text, JOptionPane.INFORMATION_MESSAGE,
                JOptionPane.DEFAULT_OPTION, null, options, options[2]);
        final JDialog dialog = pane.createDialog(null, "EasyToDo 任务提醒");
        dialog.setModal(false);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        pane.addPropertyChangeListener(new PropertyChangeListener() {
            @Override
            public void propertyChange(PropertyChangeEvent event) {
                if (!JOptionPane.VALUE_PROPERTY.equals(event.getPropertyName())) {
                    return;
                }
                Object value = pane.getValue();
                int choice = choiceOf(value, options);
                if (choice < 0) {
                    return;
                }
                int minutes = snoozeMinutesForChoice(choice);
                dialog.dispose();
                if (minutes > 0 && snoozeHandler != null) {
                    snoozeHandler.onSnooze(reminder, minutes);
                }
            }
        });
        dialog.setLocationRelativeTo(null);
        dialog.setVisible(true);
    }

    static int choiceOf(Object value, Object[] options) {
        if (value instanceof Integer) {
            return ((Integer) value).intValue();
        }
        for (int i = 0; i < options.length; i++) {
            if (options[i].equals(value)) {
                return i;
            }
        }
        return -1;
    }

    static int snoozeMinutesForChoice(int choice) {
        if (choice == 0) {
            return 10;
        }
        if (choice == 1) {
            return 60;
        }
        return 0;
    }
}
