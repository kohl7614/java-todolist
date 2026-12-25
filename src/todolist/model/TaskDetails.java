package todolist.model;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 可编辑的任务内容。不携带 id、完成/删除状态与历史时间。
 */
public final class TaskDetails {

    private final String title;
    private final String note;
    private final Priority priority;
    private final String category;
    private final LocalDateTime dueAt;
    private final List<Subtask> subtasks;
    private final List<String> tags;
    private final Recurrence recurrence;
    private final int estimatedMinutes;

    public TaskDetails(String title, String note, Priority priority, String category,
                       LocalDateTime dueAt, List<Subtask> subtasks, List<String> tags,
                       Recurrence recurrence, int estimatedMinutes) {
        this.title = title;
        this.note = note == null ? "" : note;
        this.priority = priority == null ? Priority.MEDIUM : priority;
        this.category = category == null ? "其他" : category;
        this.dueAt = dueAt;
        this.subtasks = copySubtasks(subtasks);
        this.tags = copyStrings(tags);
        this.recurrence = recurrence == null ? Recurrence.NONE : recurrence;
        this.estimatedMinutes = estimatedMinutes;
    }

    public String getTitle() {
        return title;
    }

    public String getNote() {
        return note;
    }

    public Priority getPriority() {
        return priority;
    }

    public String getCategory() {
        return category;
    }

    public LocalDateTime getDueAt() {
        return dueAt;
    }

    public List<Subtask> getSubtasks() {
        return subtasks;
    }

    public List<String> getTags() {
        return tags;
    }

    public Recurrence getRecurrence() {
        return recurrence;
    }

    public int getEstimatedMinutes() {
        return estimatedMinutes;
    }

    public static TaskDetails fromTask(Task task) {
        return new TaskDetails(task.getTitle(), task.getNote(), task.getPriority(),
                task.getCategory(), task.getDueAt(), task.getSubtasks(), task.getTags(),
                task.getRecurrence(), task.getEstimatedMinutes());
    }

    private static List<Subtask> copySubtasks(List<Subtask> source) {
        if (source == null || source.isEmpty()) {
            return Collections.emptyList();
        }
        return Collections.unmodifiableList(new ArrayList<Subtask>(source));
    }

    private static List<String> copyStrings(List<String> source) {
        if (source == null || source.isEmpty()) {
            return Collections.emptyList();
        }
        return Collections.unmodifiableList(new ArrayList<String>(source));
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof TaskDetails)) {
            return false;
        }
        TaskDetails that = (TaskDetails) other;
        return estimatedMinutes == that.estimatedMinutes
                && Objects.equals(title, that.title)
                && Objects.equals(note, that.note)
                && priority == that.priority
                && Objects.equals(category, that.category)
                && Objects.equals(dueAt, that.dueAt)
                && Objects.equals(subtasks, that.subtasks)
                && Objects.equals(tags, that.tags)
                && recurrence == that.recurrence;
    }

    @Override
    public int hashCode() {
        return Objects.hash(title, note, priority, category, dueAt, subtasks, tags,
                recurrence, Integer.valueOf(estimatedMinutes));
    }
}
