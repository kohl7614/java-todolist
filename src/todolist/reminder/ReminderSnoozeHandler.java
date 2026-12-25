package todolist.reminder;

/** 用户在提醒弹窗选择“稍后提醒”后的回调。分钟数只表示正数延后。 */
public interface ReminderSnoozeHandler {

    void onSnooze(Reminder reminder, int minutes);
}
