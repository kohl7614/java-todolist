package todolist.reminder;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import todolist.model.Task;

/**
 * 纯规则提醒监视器。去重键是 taskId + dueAt，只在本次运行内保留。
 * 调用方按固定间隔传入当前任务与时间，不依赖 Swing Timer。
 */
public class ReminderMonitor {

    private final Set<String> notifiedKeys = new HashSet<String>();

    public List<Reminder> check(List<Task> tasks, LocalDateTime now) {
        List<Reminder> result = new ArrayList<Reminder>();
        if (tasks == null) {
            return result;
        }
        for (Task task : tasks) {
            if (task == null || task.isDeleted() || task.isCompleted()
                    || task.getDueAt() == null || task.getDueAt().isAfter(now)) {
                continue;
            }
            String key = task.getId() + "@" + task.getDueAt();
            if (notifiedKeys.add(key)) {
                result.add(new Reminder(task.getId(), task.getTitle(), task.getDueAt()));
            }
        }
        return result;
    }

    public int getNotifiedKeyCount() {
        return notifiedKeys.size();
    }
}
