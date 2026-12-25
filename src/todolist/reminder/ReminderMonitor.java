package todolist.reminder;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import todolist.model.Task;

/**
 * 纯规则提醒监视器。去重键是 taskId + dueAt + 提前提醒分钟数，状态由
 * {@link ReminderStateStore} 保存（默认仅在内存中，Main 用文件存储）。
 * 调用方按固定间隔传入当前任务与时间，不依赖 Swing Timer。
 */
public class ReminderMonitor {

    private final ReminderStateStore stateStore;

    public ReminderMonitor() {
        this(ReminderStateStore.inMemory());
    }

    public ReminderMonitor(ReminderStateStore stateStore) {
        this.stateStore = stateStore == null ? ReminderStateStore.inMemory() : stateStore;
    }

    public List<Reminder> check(List<Task> tasks, LocalDateTime now) {
        List<Reminder> result = new ArrayList<Reminder>();
        if (tasks == null) {
            return result;
        }
        for (Task task : tasks) {
            if (task == null || task.isDeleted() || task.isCompleted()
                    || task.getDueAt() == null) {
                continue;
            }
            int remindBefore = Math.max(0, task.getRemindBeforeMinutes());
            LocalDateTime triggerAt = task.getDueAt().minusMinutes(remindBefore);
            if (now.isBefore(triggerAt)) {
                continue;
            }
            String key = task.getId() + "@" + task.getDueAt() + "@" + remindBefore;
            if (stateStore.shouldNotify(key, now)) {
                stateStore.markNotified(key);
                result.add(new Reminder(task.getId(), task.getTitle(), task.getDueAt(),
                        key, remindBefore));
            }
        }
        return result;
    }

    /**
     * 用户选择稍后提醒。状态落盘后，到期时沿用相同的 check 逻辑再次提醒。
     */
    public void snooze(Reminder reminder, int minutes, LocalDateTime now) {
        if (reminder == null || reminder.getStateKey().isEmpty()
                || minutes <= 0 || now == null) {
            return;
        }
        stateStore.snooze(reminder.getStateKey(), now.plusMinutes(minutes));
    }

    public int getNotifiedKeyCount() {
        return stateStore.entryCount();
    }
}
