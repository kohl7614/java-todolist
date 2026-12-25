package todolist.command;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import todolist.exception.TaskValidationException;
import todolist.model.Task;
import todolist.service.TaskCommand;

public final class EmptyTrashCommand implements TaskCommand {

    @Override
    public String description() {
        return "清空回收站";
    }

    @Override
    public List<Task> apply(List<Task> tasks, LocalDateTime now) throws TaskValidationException {
        List<Task> next = new ArrayList<Task>();
        for (Task task : tasks) {
            if (!task.isDeleted()) {
                next.add(task);
            }
        }
        return next;
    }
}
