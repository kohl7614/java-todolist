package todolist.model;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * 一次完成的专注计时记录。taskId=0 表示自由专注；时间精确到秒。
 */
public final class FocusSession {

    private final int taskId;
    private final String taskTitle;
    private final int plannedSeconds;
    private final int focusedSeconds;
    private final LocalDateTime startedAt;
    private final LocalDateTime completedAt;

    public FocusSession(int taskId, String taskTitle, int plannedSeconds,
                        int focusedSeconds, LocalDateTime startedAt,
                        LocalDateTime completedAt) {
        this.taskId = Math.max(0, taskId);
        this.taskTitle = taskTitle == null ? "" : taskTitle;
        this.plannedSeconds = plannedSeconds;
        this.focusedSeconds = focusedSeconds;
        this.startedAt = startedAt == null ? completedAt : startedAt;
        this.completedAt = completedAt == null ? this.startedAt : completedAt;
    }

    public int getTaskId() {
        return taskId;
    }

    public String getTaskTitle() {
        return taskTitle;
    }

    public int getPlannedSeconds() {
        return plannedSeconds;
    }

    public int getFocusedSeconds() {
        return focusedSeconds;
    }

    public int getFocusedMinutes() {
        return focusedSeconds / 60;
    }

    public LocalDateTime getStartedAt() {
        return startedAt;
    }

    public LocalDateTime getCompletedAt() {
        return completedAt;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof FocusSession)) {
            return false;
        }
        FocusSession that = (FocusSession) other;
        return taskId == that.taskId
                && plannedSeconds == that.plannedSeconds
                && focusedSeconds == that.focusedSeconds
                && Objects.equals(taskTitle, that.taskTitle)
                && Objects.equals(startedAt, that.startedAt)
                && Objects.equals(completedAt, that.completedAt);
    }

    @Override
    public int hashCode() {
        return Objects.hash(Integer.valueOf(taskId), taskTitle,
                Integer.valueOf(plannedSeconds), Integer.valueOf(focusedSeconds),
                startedAt, completedAt);
    }
}
