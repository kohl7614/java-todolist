package todolist.command;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import todolist.exception.TaskValidationException;
import todolist.model.Subtask;
import todolist.model.Task;
import todolist.model.TaskValidator;
import todolist.service.TaskCommand;

public final class AddSubtaskCommand implements TaskCommand {

    private final int taskId;
    private final String title;

    public AddSubtaskCommand(int taskId, String title) {
        this.taskId = taskId;
        this.title = title;
    }

    @Override
    public String description() {
        return "添加子任务";
    }

    @Override
    public List<Task> apply(List<Task> tasks, LocalDateTime now) throws TaskValidationException {
        int index = CommandSupport.activeIndex(tasks, taskId);
        Task task = tasks.get(index);
        if (task.getSubtasks().size() >= TaskValidator.MAX_SUBTASKS) {
            throw new TaskValidationException("一个任务最多有 50 个子任务。");
        }
        List<Subtask> subtasks = new ArrayList<Subtask>(task.getSubtasks());
        subtasks.add(new Subtask(CommandSupport.validSubtaskTitle(title), false));
        List<Task> next = CommandSupport.copy(tasks);
        next.set(index, task.toBuilder().subtasks(subtasks).build());
        return next;
    }
}
