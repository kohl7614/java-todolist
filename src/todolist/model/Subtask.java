package todolist.model;

import java.util.Objects;

/**
 * 子任务值对象。标题与完成状态不可变，修改时创建新对象。
 */
public final class Subtask {

    private final String title;
    private final boolean completed;

    public Subtask(String title, boolean completed) {
        this.title = title == null ? "" : title;
        this.completed = completed;
    }

    public String getTitle() {
        return title;
    }

    public boolean isCompleted() {
        return completed;
    }

    public Subtask withCompleted(boolean newCompleted) {
        return new Subtask(title, newCompleted);
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof Subtask)) {
            return false;
        }
        Subtask that = (Subtask) other;
        return completed == that.completed && Objects.equals(title, that.title);
    }

    @Override
    public int hashCode() {
        return Objects.hash(title, Boolean.valueOf(completed));
    }

    @Override
    public String toString() {
        return (completed ? "[x] " : "[ ] ") + title;
    }
}
