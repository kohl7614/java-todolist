package todolist.command;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import todolist.exception.TaskValidationException;
import todolist.model.Priority;
import todolist.model.Task;
import todolist.model.TaskDetails;
import todolist.model.TaskValidator;
import todolist.service.TaskCommand;

/**
 * 对一批有效任务应用同一个字段修改；每个目标都经 TaskValidator 校验。
 * 任一目标校验失败时异常中止，调用方不会提交部分结果。
 */
public final class BatchEditCommand implements TaskCommand {

    public interface DetailsEdit {
        TaskDetails edit(Task task) throws TaskValidationException;
    }

    private final List<Integer> ids;
    private final String description;
    private final DetailsEdit edit;

    private BatchEditCommand(Collection<Integer> ids, String description, DetailsEdit edit) {
        Set<Integer> unique = new LinkedHashSet<Integer>();
        if (ids != null) {
            for (Integer id : ids) {
                if (id != null) {
                    unique.add(id);
                }
            }
        }
        this.ids = new ArrayList<Integer>(unique);
        this.description = description == null || description.trim().isEmpty()
                ? "批量编辑" : description;
        this.edit = edit;
    }

    public static BatchEditCommand setPriority(Collection<Integer> ids,
                                               final Priority priority,
                                               String description) {
        return new BatchEditCommand(ids, description, new DetailsEdit() {
            @Override
            public TaskDetails edit(Task task) {
                TaskDetails old = TaskDetails.fromTask(task);
                return new TaskDetails(old.getTitle(), old.getNote(), priority,
                        old.getCategory(), old.getDueAt(), old.getSubtasks(),
                        old.getTags(), old.getRecurrenceRule(),
                        old.getEstimatedMinutes(), old.getRemindBeforeMinutes());
            }
        });
    }

    public static BatchEditCommand setDueAt(Collection<Integer> ids,
                                            final LocalDateTime dueAt,
                                            String description) {
        return new BatchEditCommand(ids, description, new DetailsEdit() {
            @Override
            public TaskDetails edit(Task task) {
                TaskDetails old = TaskDetails.fromTask(task);
                return new TaskDetails(old.getTitle(), old.getNote(), old.getPriority(),
                        old.getCategory(), dueAt, old.getSubtasks(), old.getTags(),
                        old.getRecurrenceRule(), old.getEstimatedMinutes(),
                        old.getRemindBeforeMinutes());
            }
        });
    }

    public static BatchEditCommand addTag(Collection<Integer> ids,
                                          final String normalizedTag,
                                          String description) {
        return new BatchEditCommand(ids, description, new DetailsEdit() {
            @Override
            public TaskDetails edit(Task task) {
                TaskDetails old = TaskDetails.fromTask(task);
                List<String> tags = new ArrayList<String>(old.getTags());
                if (!tags.contains(normalizedTag)) {
                    tags.add(normalizedTag);
                }
                return new TaskDetails(old.getTitle(), old.getNote(), old.getPriority(),
                        old.getCategory(), old.getDueAt(), old.getSubtasks(), tags,
                        old.getRecurrenceRule(), old.getEstimatedMinutes(),
                        old.getRemindBeforeMinutes());
            }
        });
    }

    @Override
    public String description() {
        return description;
    }

    @Override
    public List<Task> apply(List<Task> tasks, LocalDateTime now)
            throws TaskValidationException {
        List<Task> next = CommandSupport.copy(tasks);
        for (Integer id : ids) {
            int index = CommandSupport.activeIndex(next, id.intValue());
            Task old = next.get(index);
            TaskDetails valid = TaskValidator.validate(edit.edit(old));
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
            next.set(index, updated);
        }
        return next;
    }
}
