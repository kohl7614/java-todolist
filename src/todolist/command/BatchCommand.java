package todolist.command;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import todolist.exception.TaskValidationException;
import todolist.model.Task;
import todolist.service.TaskCommand;

/**
 * 顺序执行一组命令，作为一个原子任务命令提交。
 * 任一子命令失败都会向上抛出，TaskService 不会替换内存状态或记入撤销历史。
 */
public final class BatchCommand implements TaskCommand {

    private final List<TaskCommand> commands;
    private final String description;

    public BatchCommand(List<TaskCommand> commands, String description) {
        this.commands = commands == null
                ? Collections.<TaskCommand>emptyList()
                : Collections.unmodifiableList(new ArrayList<TaskCommand>(commands));
        this.description = description == null || description.trim().isEmpty()
                ? "批量操作" : description;
    }

    @Override
    public String description() {
        return description;
    }

    @Override
    public List<Task> apply(List<Task> tasks, LocalDateTime now)
            throws TaskValidationException {
        List<Task> next = CommandSupport.copy(tasks);
        for (TaskCommand command : commands) {
            next = command.apply(next, now);
        }
        return next;
    }
}
