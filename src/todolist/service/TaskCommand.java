package todolist.service;

import java.time.LocalDateTime;
import java.util.List;

import todolist.exception.TaskValidationException;
import todolist.model.Task;

/**
 * 所有任务写入操作的统一形状。命令不依赖界面，不直接落盘。
 */
public interface TaskCommand {

    /** 供撤销按钮、提示条与测试使用的简短描述。 */
    String description();

    /**
     * 基于当前任务快照生成新快照。实现不得修改传入的列表或任务。
     */
    List<Task> apply(List<Task> tasks, LocalDateTime now) throws TaskValidationException;
}
