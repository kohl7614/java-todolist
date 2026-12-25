package todolist.reminder;

import java.time.LocalDateTime;

public final class Reminder {

    private final int taskId;
    private final String title;
    private final LocalDateTime dueAt;

    public Reminder(int taskId, String title, LocalDateTime dueAt) {
        this.taskId = taskId;
        this.title = title == null ? "" : title;
        this.dueAt = dueAt;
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
}
