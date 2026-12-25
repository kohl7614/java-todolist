package todolist.reminder;

/** 到期提醒的展示接口，可由系统托盘、弹窗或测试替身实现。 */
public interface ReminderNotifier {

    void notify(Reminder reminder);
}
