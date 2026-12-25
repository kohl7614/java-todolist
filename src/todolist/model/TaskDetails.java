package todolist.model;

import java.time.LocalDateTime;
import java.time.LocalDate;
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
    private final RecurrenceRule recurrenceRule;
    private final int estimatedMinutes;
    private final int remindBeforeMinutes;

    public TaskDetails(String title, String note, Priority priority, String category,
                       LocalDateTime dueAt, List<Subtask> subtasks, List<String> tags,
                       Recurrence recurrence, int estimatedMinutes) {
        this(title, note, priority, category, dueAt, subtasks, tags,
                RecurrenceRule.simple(recurrence), estimatedMinutes, 0);
    }

    public TaskDetails(String title, String note, Priority priority, String category,
                       LocalDateTime dueAt, List<Subtask> subtasks, List<String> tags,
                       RecurrenceRule recurrenceRule, int estimatedMinutes,
                       int remindBeforeMinutes) {
        this.title = title;
        this.note = note == null ? "" : note;
        this.priority = priority == null ? Priority.MEDIUM : priority;
        this.category = category == null ? "其他" : category;
        this.dueAt = dueAt;
        this.subtasks = copySubtasks(subtasks);
        this.tags = copyStrings(tags);
        this.recurrenceRule = recurrenceRule == null
                ? RecurrenceRule.simple(Recurrence.NONE) : recurrenceRule;
        this.estimatedMinutes = estimatedMinutes;
        this.remindBeforeMinutes = remindBeforeMinutes;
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
        return recurrenceRule.getFrequency();
    }

    public RecurrenceRule getRecurrenceRule() {
        return recurrenceRule;
    }

    public int getRecurrenceInterval() {
        return recurrenceRule.getInterval();
    }

    public List<Integer> getRecurrenceWeekdays() {
        return recurrenceRule.getWeekdays();
    }

    public LocalDate getRecurrenceUntil() {
        return recurrenceRule.getUntil();
    }

    public int getEstimatedMinutes() {
        return estimatedMinutes;
    }

    public int getRemindBeforeMinutes() {
        return remindBeforeMinutes;
    }

    public static TaskDetails fromTask(Task task) {
        return new TaskDetails(task.getTitle(), task.getNote(), task.getPriority(),
                task.getCategory(), task.getDueAt(), task.getSubtasks(), task.getTags(),
                task.getRecurrenceRule(), task.getEstimatedMinutes(),
                task.getRemindBeforeMinutes());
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
                && Objects.equals(recurrenceRule, that.recurrenceRule)
                && remindBeforeMinutes == that.remindBeforeMinutes;
    }

    @Override
    public int hashCode() {
        return Objects.hash(title, note, priority, category, dueAt, subtasks, tags,
                recurrenceRule, Integer.valueOf(estimatedMinutes),
                Integer.valueOf(remindBeforeMinutes));
    }
}
