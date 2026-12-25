package todolist.reminder;

import java.time.LocalDateTime;

public final class Reminder {

    private final int taskId;
    private final String title;
    private final LocalDateTime dueAt;
    private final String stateKey;
    private final int remindBeforeMinutes;

    public Reminder(int taskId, String title, LocalDateTime dueAt) {
        this(taskId, title, dueAt, "", 0);
    }

    public Reminder(int taskId, String title, LocalDateTime dueAt, String stateKey,
                    int remindBeforeMinutes) {
        this.taskId = taskId;
        this.title = title == null ? "" : title;
        this.dueAt = dueAt;
        this.stateKey = stateKey == null ? "" : stateKey;
        this.remindBeforeMinutes = remindBeforeMinutes;
    }

    public int getTaskId() {
        return taskId;
    }

    public String getTitle() {
        return title;
    }

    public LocalDateTime getDueAt() {
        return dueAt;
    }

    public String getStateKey() {
        return stateKey;
    }

    public int getRemindBeforeMinutes() {
        return remindBeforeMinutes;
    }
}
