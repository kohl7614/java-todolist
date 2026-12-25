package todolist.command;

import java.time.LocalDateTime;
import java.util.List;

import todolist.exception.TaskValidationException;
import todolist.model.Task;
import todolist.service.TaskCommand;

public final class ClearCompletedCommand implements TaskCommand {

    @Override
    public String description() {
        return "清除已完成任务";
    }

    @Override
    public List<Task> apply(List<Task> tasks, LocalDateTime now) throws TaskValidationException {
        List<Task> next = CommandSupport.copy(tasks);
        for (int i = 0; i < next.size(); i++) {
            Task task = next.get(i);
            if (!task.isDeleted() && task.isCompleted()) {
                next.set(i, task.withDeleted(true, now));
            }
        }
        return next;
    }
}
