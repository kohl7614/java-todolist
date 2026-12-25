package todolist.command;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import todolist.exception.TaskValidationException;
import todolist.model.Subtask;
import todolist.model.Task;
import todolist.service.TaskCommand;

public final class ToggleSubtaskCommand implements TaskCommand {

    private final int taskId;
    private final int subtaskIndex;

    public ToggleSubtaskCommand(int taskId, int subtaskIndex) {
        this.taskId = taskId;
        this.subtaskIndex = subtaskIndex;
    }

    @Override
    public String description() {
        return "切换子任务";
    }

    @Override
    public List<Task> apply(List<Task> tasks, LocalDateTime now) throws TaskValidationException {
        int index = CommandSupport.activeIndex(tasks, taskId);
        Task task = tasks.get(index);
        if (subtaskIndex < 0 || subtaskIndex >= task.getSubtasks().size()) {
            throw new TaskValidationException("子任务不存在（index=" + subtaskIndex + "）");
        }
        List<Subtask> subtasks = new ArrayList<Subtask>(task.getSubtasks());
        Subtask current = subtasks.get(subtaskIndex);
        subtasks.set(subtaskIndex, current.withCompleted(!current.isCompleted()));
        List<Task> next = CommandSupport.copy(tasks);
        next.set(index, task.toBuilder().subtasks(subtasks).build());
        return next;
    }
}
