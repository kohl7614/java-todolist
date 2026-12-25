package todolist.command;

import java.time.LocalDateTime;
import java.util.List;

import todolist.exception.TaskValidationException;
import todolist.model.Task;
import todolist.model.TaskDetails;
import todolist.model.TaskValidator;
import todolist.service.TaskCommand;

public final class AddTaskCommand implements TaskCommand {

    private final TaskDetails details;

    public AddTaskCommand(TaskDetails details) {
        this.details = details;
    }

    @Override
    public String description() {
        return "添加任务";
    }

    @Override
    public List<Task> apply(List<Task> tasks, LocalDateTime now) throws TaskValidationException {
        TaskDetails valid = TaskValidator.validate(details);
        Task task = new Task.Builder(CommandSupport.nextId(tasks))
                .title(valid.getTitle())
                .note(valid.getNote())
                .priority(valid.getPriority())
                .category(valid.getCategory())
                .dueAt(valid.getDueAt())
                .completed(false)
                .createdAt(now)
                .completedAt(null)
                .subtasks(valid.getSubtasks())
                .tags(valid.getTags())
                .recurrenceRule(valid.getRecurrenceRule())
                .estimatedMinutes(valid.getEstimatedMinutes())
                .remindBeforeMinutes(valid.getRemindBeforeMinutes())
                .deleted(false)
                .deletedAt(null)
                .recurrenceParentId(0)
                .build();
        List<Task> next = CommandSupport.copy(tasks);
        next.add(task);
        return next;
    }
}
