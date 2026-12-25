package todolist.command;

import java.time.LocalDateTime;
import java.util.List;

import todolist.exception.TaskValidationException;
import todolist.model.Task;
import todolist.service.TaskCommand;

public final class PurgeTaskCommand implements TaskCommand {

    private final int id;

    public PurgeTaskCommand(int id) {
        this.id = id;
    }

    @Override
    public String description() {
        return "彻底删除";
    }

    @Override
    public List<Task> apply(List<Task> tasks, LocalDateTime now) throws TaskValidationException {
        int index = CommandSupport.deletedIndex(tasks, id);
        List<Task> next = CommandSupport.copy(tasks);
        next.remove(index);
        return next;
    }
}
