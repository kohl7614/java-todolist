package todolist.reminder;

/** 提醒展示接口，可由弹窗或测试替身实现。 */
public interface ReminderNotifier {

    void notify(Reminder reminder);
}
