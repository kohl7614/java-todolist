package todolist.service;

import java.util.Objects;

import todolist.model.Task;

/**
 * 单条任务的前后差异。新增：before 为 null；删除：after 为 null。
 */
public final class TaskChange {

    public enum Kind {
        ADDED, UPDATED, REMOVED
    }

    private final Task before;
    private final Task after;

    public TaskChange(Task before, Task after) {
        if (before == null && after == null) {
            throw new IllegalArgumentException("before 与 after 不能同时为空");
        }
        if (before != null && after != null && before.getId() != after.getId()) {
            throw new IllegalArgumentException("单条变化必须属于同一个任务 id");
        }
        this.before = before;
        this.after = after;
    }

    public Task getBefore() {
        return before;
    }

    public Task getAfter() {
        return after;
    }

    public int getTaskId() {
        return before != null ? before.getId() : after.getId();
    }

    public Kind getKind() {
        if (before == null) {
            return Kind.ADDED;
        }
        if (after == null) {
            return Kind.REMOVED;
        }
        return Kind.UPDATED;
    }

    public boolean isAdded() {
        return before == null;
    }

    public boolean isRemoved() {
        return after == null;
    }

    public boolean isSoftDeleted() {
        return before != null && after != null
                && !before.isDeleted() && after.isDeleted();
    }

    public boolean isRestored() {
        return before != null && after != null
                && before.isDeleted() && !after.isDeleted();
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof TaskChange)) {
            return false;
        }
        TaskChange that = (TaskChange) other;
        return Objects.equals(before, that.before) && Objects.equals(after, that.after);
    }

    @Override
    public int hashCode() {
        return Objects.hash(before, after);
    }

    @Override
    public String toString() {
        return getKind() + "#" + getTaskId();
    }
}
