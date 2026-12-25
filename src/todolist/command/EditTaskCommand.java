package todolist.command;

import java.time.LocalDateTime;
import java.util.List;

import todolist.exception.TaskValidationException;
import todolist.model.Task;
import todolist.model.TaskDetails;
import todolist.model.TaskValidator;
import todolist.service.TaskCommand;

public final class EditTaskCommand implements TaskCommand {

    private final int id;
    private final TaskDetails details;

    public EditTaskCommand(int id, TaskDetails details) {
        this.id = id;
        this.details = details;
    }

    @Override
    public String description() {
        return "编辑任务";
    }

    @Override
    public List<Task> apply(List<Task> tasks, LocalDateTime now) throws TaskValidationException {
        int index = CommandSupport.activeIndex(tasks, id);
        TaskDetails valid = TaskValidator.validate(details);
        Task old = tasks.get(index);
        Task updated = old.toBuilder()
                .title(valid.getTitle())
                .note(valid.getNote())
                .priority(valid.getPriority())
                .category(valid.getCategory())
                .dueAt(valid.getDueAt())
                .subtasks(valid.getSubtasks())
                .tags(valid.getTags())
                .recurrenceRule(valid.getRecurrenceRule())
                .estimatedMinutes(valid.getEstimatedMinutes())
                .remindBeforeMinutes(valid.getRemindBeforeMinutes())
                .build();
        List<Task> next = CommandSupport.copy(tasks);
        next.set(index, updated);
        return next;
    }
}
