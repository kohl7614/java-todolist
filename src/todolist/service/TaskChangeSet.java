package todolist.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import todolist.model.Task;

/**
 * 一次操作的所有任务变化。事件只表达内容差异，不携带排序位置；视图可重新查询排序。
 */
public final class TaskChangeSet {

    public enum Origin {
        USER, UNDO, REDO, RELOAD
    }

    private final int revision;
    private final Origin origin;
    private final List<TaskChange> changes;

    public TaskChangeSet(int revision, Origin origin, List<TaskChange> changes) {
        this.revision = revision;
        this.origin = origin == null ? Origin.USER : origin;
        this.changes = changes == null ? Collections.<TaskChange>emptyList()
                : Collections.unmodifiableList(new ArrayList<TaskChange>(changes));
    }

    public static TaskChangeSet empty(int revision, Origin origin) {
        return new TaskChangeSet(revision, origin, Collections.<TaskChange>emptyList());
    }

    /**
     * 比较两个任务快照：新增/修改按 after 顺序，移除按 before 顺序。
     */
    public static TaskChangeSet diff(int revision, Origin origin,
                                     List<Task> before, List<Task> after) {
        Map<Integer, Task> beforeById = index(before);
        Map<Integer, Task> afterById = index(after);
        List<TaskChange> changes = new ArrayList<TaskChange>();
        for (Map.Entry<Integer, Task> entry : afterById.entrySet()) {
            Task oldTask = beforeById.get(entry.getKey());
            Task newTask = entry.getValue();
            if (oldTask == null) {
                changes.add(new TaskChange(null, newTask));
            } else if (!oldTask.equals(newTask)) {
                changes.add(new TaskChange(oldTask, newTask));
            }
        }
        for (Map.Entry<Integer, Task> entry : beforeById.entrySet()) {
            if (!afterById.containsKey(entry.getKey())) {
                changes.add(new TaskChange(entry.getValue(), null));
            }
        }
        return new TaskChangeSet(revision, origin, changes);
    }

    private static Map<Integer, Task> index(List<Task> tasks) {
        Map<Integer, Task> map = new LinkedHashMap<Integer, Task>();
        for (Task task : tasks) {
            map.put(Integer.valueOf(task.getId()), task);
        }
        return map;
    }

    public int getRevision() {
        return revision;
    }

    public Origin getOrigin() {
        return origin;
    }

    public List<TaskChange> getChanges() {
        return changes;
    }

    public boolean isEmpty() {
        return changes.isEmpty();
    }

    public TaskChange getChangeFor(int taskId) {
        for (TaskChange change : changes) {
            if (change.getTaskId() == taskId) {
                return change;
            }
        }
        return null;
    }

    @Override
    public String toString() {
        return "TaskChangeSet{revision=" + revision + ", origin=" + origin
                + ", changes=" + changes + "}";
    }
}
