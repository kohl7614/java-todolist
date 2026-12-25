package todolist.command;

import java.util.ArrayList;
import java.util.List;

import todolist.exception.TaskValidationException;
import todolist.model.Task;

final class CommandSupport {

    private CommandSupport() {
    }

    static List<Task> copy(List<Task> tasks) {
        return new ArrayList<Task>(tasks);
    }

    static int activeIndex(List<Task> tasks, int id) throws TaskValidationException {
        for (int i = 0; i < tasks.size(); i++) {
            Task task = tasks.get(i);
            if (task.getId() == id && !task.isDeleted()) {
                return i;
            }
        }
        throw new TaskValidationException("任务不存在或已移入回收站（id=" + id + "）");
    }

    static int deletedIndex(List<Task> tasks, int id) throws TaskValidationException {
        for (int i = 0; i < tasks.size(); i++) {
            Task task = tasks.get(i);
            if (task.getId() == id && task.isDeleted()) {
                return i;
            }
        }
        throw new TaskValidationException("回收站中没有该任务（id=" + id + "）");
    }

    static int nextId(List<Task> tasks) {
        int max = 0;
        for (Task task : tasks) {
            if (task.getId() > max) {
                max = task.getId();
            }
        }
        return max + 1;
    }

    static String validSubtaskTitle(String raw) throws TaskValidationException {
        String title = raw == null ? "" : raw.trim();
        if (title.isEmpty()) {
            throw new TaskValidationException("子任务标题不能为空。");
        }
        if (title.length() > 100) {
            throw new TaskValidationException("单个子任务不能超过 100 个字符。");
        }
        return title;
    }
}
