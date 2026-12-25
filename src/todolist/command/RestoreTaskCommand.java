package todolist.command;

import java.time.LocalDateTime;
import java.util.List;

import todolist.exception.TaskValidationException;
import todolist.model.Task;
import todolist.service.TaskCommand;

public final class RestoreTaskCommand implements TaskCommand {

    private final int id;

    public RestoreTaskCommand(int id) {
        this.id = id;
    }

    @Override
    public String description() {
        return "恢复任务";
    }

    @Override
    public List<Task> apply(List<Task> tasks, LocalDateTime now) throws TaskValidationException {
        int index = CommandSupport.deletedIndex(tasks, id);
        List<Task> next = CommandSupport.copy(tasks);
        next.set(index, tasks.get(index).withDeleted(false, now));
        return next;
    }
}
