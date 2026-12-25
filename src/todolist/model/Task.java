package todolist.model;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 任务实体（不可变）。v2 在原有字段上增加截止时刻、完成时刻、子任务、标签、
 * 重复规则、预计耗时、软删除与重复链父 id。所有修改通过 Builder 生成新对象。
 */
public class Task {

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter DATE_TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final int id;
    private final String title;
    private final String note;
    private final Priority priority;
    private final String category;
    private final LocalDateTime dueAt;
    private final boolean completed;
    private final LocalDateTime createdAt;
    private final LocalDateTime completedAt;
    private final List<Subtask> subtasks;
    private final List<String> tags;
    private final RecurrenceRule recurrenceRule;
    private final int estimatedMinutes;
    private final int remindBeforeMinutes;
    private final boolean deleted;
    private final LocalDateTime deletedAt;
    private final int recurrenceParentId;

    /**
     * 兼容 v1 界面的构造方法：旧 dueDate 扩成当天 23:59。
     */
    public Task(int id, String title, String note, Priority priority,
                String category, LocalDate dueDate, boolean completed,
                LocalDateTime createdAt) {
        this(id, title, note, priority, category,
                dueDate == null ? null : dueDate.atTime(23, 59), completed,
                createdAt, null,
                Collections.<Subtask>emptyList(), Collections.<String>emptyList(),
                RecurrenceRule.simple(Recurrence.NONE), 0, 0, false, null, 0);
    }

    private Task(int id, String title, String note, Priority priority,
                 String category, LocalDateTime dueAt, boolean completed,
                 LocalDateTime createdAt, LocalDateTime completedAt,
                 List<Subtask> subtasks, List<String> tags, RecurrenceRule recurrenceRule,
                 int estimatedMinutes, int remindBeforeMinutes, boolean deleted,
                 LocalDateTime deletedAt, int recurrenceParentId) {
        this.id = id;
        this.title = title == null ? "" : title;
        this.note = note == null ? "" : note;
        this.priority = priority == null ? Priority.MEDIUM : priority;
        this.category = category == null || category.trim().isEmpty() ? "其他" : category;
        this.dueAt = dueAt;
        this.completed = completed;
        this.createdAt = createdAt == null ? LocalDateTime.now() : createdAt;
        this.completedAt = completedAt;
        this.subtasks = copySubtasks(subtasks);
        this.tags = copyStrings(tags);
        this.recurrenceRule = recurrenceRule == null
                ? RecurrenceRule.simple(Recurrence.NONE) : recurrenceRule;
        this.estimatedMinutes = estimatedMinutes;
        this.remindBeforeMinutes = remindBeforeMinutes;
        this.deleted = deleted;
        this.deletedAt = deletedAt;
        this.recurrenceParentId = recurrenceParentId;
    }

    /** 返回以当前任务全部字段为初值的 Builder。 */
    public Builder toBuilder() {
        return new Builder(id)
                .title(title)
                .note(note)
                .priority(priority)
                .category(category)
                .dueAt(dueAt)
                .completed(completed)
                .createdAt(createdAt)
                .completedAt(completedAt)
                .subtasks(subtasks)
                .tags(tags)
                .recurrenceRule(recurrenceRule)
                .estimatedMinutes(estimatedMinutes)
                .remindBeforeMinutes(remindBeforeMinutes)
                .deleted(deleted)
                .deletedAt(deletedAt)
                .recurrenceParentId(recurrenceParentId);
    }

    /**
     * 完成/取消完成。完成时记录此刻，取消完成时清空完成时刻。
     */
    public Task withCompleted(boolean newCompleted, LocalDateTime now) {
        LocalDateTime stamp = now == null ? LocalDateTime.now() : now;
        return toBuilder()
                .completed(newCompleted)
                .completedAt(newCompleted ? stamp : null)
                .build();
    }

    public Task withCompleted(boolean newCompleted) {
        return withCompleted(newCompleted, LocalDateTime.now());
    }

    /** 软删除/恢复。 */
    public Task withDeleted(boolean newDeleted, LocalDateTime now) {
        LocalDateTime stamp = now == null ? LocalDateTime.now() : now;
        return toBuilder()
                .deleted(newDeleted)
                .deletedAt(newDeleted ? stamp : null)
                .build();
    }

    /**
     * 根据重复规则创建下一个任务。至少推进一个周期，并继续推进直到晚于 now。
     * 子任务重置为未完成，完成/删除状态清空，新任务 id 由调用方传入。
     */
    public Task nextOccurrence(int newId, LocalDateTime now) {
        if (!recurrenceRule.repeats() || dueAt == null) {
            return null;
        }
        LocalDateTime next = recurrenceRule.next(dueAt);
        while (next != null && !next.isAfter(now)) {
            LocalDateTime after = recurrenceRule.next(next);
            if (after == null) {
                return null;
            }
            next = after;
        }
        if (next == null) {
            return null;
        }
        List<Subtask> reset = new ArrayList<Subtask>();
        for (Subtask subtask : subtasks) {
            reset.add(subtask.withCompleted(false));
        }
        return new Builder(newId)
                .title(title)
                .note(note)
                .priority(priority)
                .category(category)
                .dueAt(next)
                .completed(false)
                .createdAt(now)
                .completedAt(null)
                .subtasks(reset)
                .tags(tags)
                .recurrenceRule(recurrenceRule)
                .estimatedMinutes(estimatedMinutes)
                .remindBeforeMinutes(remindBeforeMinutes)
                .deleted(false)
                .deletedAt(null)
                .recurrenceParentId(id)
                .build();
    }

    public boolean isOverdue(LocalDateTime now) {
        return !completed && !deleted && dueAt != null && dueAt.isBefore(now);
    }

    public boolean isOverdue() {
        return isOverdue(LocalDateTime.now());
    }

    public boolean isDueToday(LocalDateTime now) {
        return !completed && !deleted && dueAt != null
                && dueAt.toLocalDate().equals(now.toLocalDate());
    }

    /** 距离截止日期的人性化描述。传入 now 便于规则测试。 */
    public String dueText(LocalDateTime now) {
        if (dueAt == null) {
            return "无期限";
        }
        if (completed) {
            if (dueAt.toLocalTime().equals(LocalTime.of(23, 59))) {
                return dueAt.format(DATE_FORMAT);
            }
            return dueAt.format(DATE_TIME_FORMAT);
        }
        if (dueAt.isBefore(now)) {
            Duration duration = Duration.between(dueAt, now);
            long days = duration.toDays();
            if (days > 0) {
                return "已逾期 " + days + " 天";
            }
            long hours = duration.toHours();
            if (hours > 0) {
                return "已逾期 " + hours + " 小时";
            }
            long minutes = duration.toMinutes();
            if (minutes > 0) {
                return "已逾期 " + minutes + " 分钟";
            }
            return "刚刚逾期";
        }
        if (dueAt.toLocalDate().equals(now.toLocalDate())) {
            return "今天到期";
        }
        long days = java.time.temporal.ChronoUnit.DAYS.between(
                now.toLocalDate(), dueAt.toLocalDate());
        if (days > 0) {
            return "还剩 " + days + " 天";
        }
        return "今天到期";
    }

    public String dueText() {
        return dueText(LocalDateTime.now());
    }

    public int getId() {
        return id;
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

    /** 兼容 v1 的日期读取：只取截止时刻的本地日期。 */
    public LocalDate getDueDate() {
        return dueAt == null ? null : dueAt.toLocalDate();
    }

    public boolean isCompleted() {
        return completed;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getCompletedAt() {
        return completedAt;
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

    public java.util.List<Integer> getRecurrenceWeekdays() {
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

    public boolean isDeleted() {
        return deleted;
    }

    public LocalDateTime getDeletedAt() {
        return deletedAt;
    }

    public int getRecurrenceParentId() {
        return recurrenceParentId;
    }

    /** 截止日期的 yyyy-MM-dd 文本，无期限时返回空串。 */
    public String dueDateText() {
        return dueAt == null ? "" : dueAt.toLocalDate().format(DATE_FORMAT);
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
        if (!(other instanceof Task)) {
            return false;
        }
        Task that = (Task) other;
        return id == that.id && completed == that.completed && deleted == that.deleted
                && estimatedMinutes == that.estimatedMinutes
                && recurrenceParentId == that.recurrenceParentId
                && Objects.equals(title, that.title)
                && Objects.equals(note, that.note)
                && priority == that.priority
                && Objects.equals(category, that.category)
                && Objects.equals(dueAt, that.dueAt)
                && Objects.equals(createdAt, that.createdAt)
                && Objects.equals(completedAt, that.completedAt)
                && Objects.equals(subtasks, that.subtasks)
                && Objects.equals(tags, that.tags)
                && Objects.equals(recurrenceRule, that.recurrenceRule)
                && remindBeforeMinutes == that.remindBeforeMinutes
                && Objects.equals(deletedAt, that.deletedAt);
    }

    @Override
    public int hashCode() {
        return Objects.hash(Integer.valueOf(id), title, note, priority, category, dueAt,
                Boolean.valueOf(completed), createdAt, completedAt, subtasks, tags,
                recurrenceRule, Integer.valueOf(estimatedMinutes),
                Integer.valueOf(remindBeforeMinutes), Boolean.valueOf(deleted),
                deletedAt, Integer.valueOf(recurrenceParentId));
    }

    @Override
    public String toString() {
        return "#" + id + " [" + priority.getLabel() + "][" + category + "] "
                + title + (completed ? "（已完成）" : "") + dueDateText();
    }

    /** Task 的流式构造器，也可从既有任务复制。 */
    public static final class Builder {

        private final int id;
        private String title = "";
        private String note = "";
        private Priority priority = Priority.MEDIUM;
        private String category = "其他";
        private LocalDateTime dueAt;
        private boolean completed;
        private LocalDateTime createdAt;
        private LocalDateTime completedAt;
        private List<Subtask> subtasks = Collections.emptyList();
        private List<String> tags = Collections.emptyList();
        private RecurrenceRule recurrenceRule = RecurrenceRule.simple(Recurrence.NONE);
        private int estimatedMinutes;
        private int remindBeforeMinutes;
        private boolean deleted;
        private LocalDateTime deletedAt;
        private int recurrenceParentId;

        public Builder(int id) {
            this.id = id;
        }

        public Builder title(String value) {
            this.title = value;
            return this;
        }

        public Builder note(String value) {
            this.note = value;
            return this;
        }

        public Builder priority(Priority value) {
            this.priority = value;
            return this;
        }

        public Builder category(String value) {
            this.category = value;
            return this;
        }

        public Builder dueAt(LocalDateTime value) {
            this.dueAt = value;
            return this;
        }

        public Builder dueDate(LocalDate value) {
            this.dueAt = value == null ? null : value.atTime(23, 59);
            return this;
        }

        public Builder completed(boolean value) {
            this.completed = value;
            return this;
        }

        public Builder createdAt(LocalDateTime value) {
            this.createdAt = value;
            return this;
        }

        public Builder completedAt(LocalDateTime value) {
            this.completedAt = value;
            return this;
        }

        public Builder subtasks(List<Subtask> value) {
            this.subtasks = value;
            return this;
        }

        public Builder tags(List<String> value) {
            this.tags = value;
            return this;
        }

        public Builder recurrence(Recurrence value) {
            this.recurrenceRule = RecurrenceRule.simple(value);
            return this;
        }

        public Builder recurrenceRule(RecurrenceRule value) {
            this.recurrenceRule = value == null
                    ? RecurrenceRule.simple(Recurrence.NONE) : value;
            return this;
        }

        public Builder remindBeforeMinutes(int value) {
            this.remindBeforeMinutes = value;
            return this;
        }

        public Builder estimatedMinutes(int value) {
            this.estimatedMinutes = value;
            return this;
        }

        public Builder deleted(boolean value) {
            this.deleted = value;
            return this;
        }

        public Builder deletedAt(LocalDateTime value) {
            this.deletedAt = value;
            return this;
        }

        public Builder recurrenceParentId(int value) {
            this.recurrenceParentId = value;
            return this;
        }

        public Task build() {
            return new Task(id, title, note, priority, category, dueAt, completed,
                    createdAt, completedAt, subtasks, tags, recurrenceRule,
                    estimatedMinutes, remindBeforeMinutes, deleted, deletedAt,
                    recurrenceParentId);
        }
    }
}
