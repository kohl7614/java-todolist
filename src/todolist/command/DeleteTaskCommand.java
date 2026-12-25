package todolist.command;

import java.time.LocalDateTime;
import java.util.List;

import todolist.exception.TaskValidationException;
import todolist.model.Task;
import todolist.service.TaskCommand;

public final class DeleteTaskCommand implements TaskCommand {

    private final int id;

    public DeleteTaskCommand(int id) {
        this.id = id;
    }

    @Override
    public String description() {
        return "移入回收站";
    }

    @Override
    public List<Task> apply(List<Task> tasks, LocalDateTime now) throws TaskValidationException {
        int index = CommandSupport.activeIndex(tasks, id);
        List<Task> next = CommandSupport.copy(tasks);
        next.set(index, tasks.get(index).withDeleted(true, now));
        return next;
    }
}
