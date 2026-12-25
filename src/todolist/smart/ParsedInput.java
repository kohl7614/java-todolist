package todolist.smart;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import todolist.model.Priority;
import todolist.model.Recurrence;
import todolist.model.TaskDetails;

/** 规则解析结果；默认为普通任务（中优先级、无截止、无重复、无标签）。 */
public final class ParsedInput {

    private final String title;
    private final LocalDateTime dueAt;
    private final Priority priority;
    private final List<String> tags;
    private final String category;
    private final Recurrence recurrence;
    private final int estimatedMinutes;

    ParsedInput(String title, LocalDateTime dueAt, Priority priority, List<String> tags,
                String category, Recurrence recurrence, int estimatedMinutes) {
        this.title = title == null ? "" : title;
        this.dueAt = dueAt;
        this.priority = priority == null ? Priority.MEDIUM : priority;
        this.tags = tags == null ? Collections.<String>emptyList()
                : Collections.unmodifiableList(new ArrayList<String>(tags));
        this.category = category == null ? "其他" : category;
        this.recurrence = recurrence == null ? Recurrence.NONE : recurrence;
        this.estimatedMinutes = estimatedMinutes;
    }

    public String getTitle() {
        return title;
    }

    public LocalDateTime getDueAt() {
        return dueAt;
    }

    public Priority getPriority() {
        return priority;
    }

    public List<String> getTags() {
        return tags;
    }

    public String getCategory() {
        return category;
    }

    public Recurrence getRecurrence() {
        return recurrence;
    }

    public int getEstimatedMinutes() {
        return estimatedMinutes;
    }

    /** 交给 TaskService.addTask()，由统一校验器做最后一道检查。 */
    public TaskDetails toTaskDetails() {
        return new TaskDetails(title, "", priority, category, dueAt,
                null, tags, recurrence, estimatedMinutes);
    }
}
