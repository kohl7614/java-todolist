package todolist.command;

import java.time.LocalDateTime;
import java.util.List;

import todolist.exception.TaskValidationException;
import todolist.model.Recurrence;
import todolist.model.Task;
import todolist.service.TaskCommand;

public final class ToggleCompleteCommand implements TaskCommand {

    private final int id;

    public ToggleCompleteCommand(int id) {
        this.id = id;
    }

    @Override
    public String description() {
        return "切换完成状态";
    }

    @Override
    public List<Task> apply(List<Task> tasks, LocalDateTime now) throws TaskValidationException {
        int index = CommandSupport.activeIndex(tasks, id);
        Task old = tasks.get(index);
        boolean newCompleted = !old.isCompleted();
        Task updated = old.withCompleted(newCompleted, now);
        List<Task> next = CommandSupport.copy(tasks);
        next.set(index, updated);
        if (newCompleted && old.getRecurrence() != Recurrence.NONE && old.getDueAt() != null
                && !hasSuccessor(tasks, old.getId())) {
            Task successor = old.nextOccurrence(CommandSupport.nextId(tasks), now);
            if (successor != null) {
                next.add(successor);
            }
        }
        return next;
    }

    private boolean hasSuccessor(List<Task> tasks, int parentId) {
        for (Task task : tasks) {
            if (task.getRecurrenceParentId() == parentId) {
                return true;
            }
        }
        return false;
    }
}
