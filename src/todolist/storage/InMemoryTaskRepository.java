package todolist.storage;

import java.util.ArrayList;
import java.util.List;

import todolist.exception.TaskStorageException;
import todolist.model.Task;

/**
 * 内存版任务仓库实现。
 * <p>数据只保存在内存里，程序退出即消失。它不落盘、速度极快，
 * 主要用于：单元测试、演示截图时构造样例数据，以及文件读写失败时
 * 作为兜底方案，保证程序仍可启动。与 JsonTaskRepository 一样实现
 * TaskRepository 接口，业务层可以通过多态无缝切换。</p>
 */
public class InMemoryTaskRepository implements TaskRepository {

    /** 内存中的任务列表 */
    private final List<Task> tasks = new ArrayList<Task>();

    /** 预置若干样例任务（用于演示）。 */
    public InMemoryTaskRepository seed(List<Task> seedTasks) {
        tasks.addAll(seedTasks);
        return this;
    }

    @Override
    public List<Task> load() throws TaskStorageException {
        // 返回副本，避免外部修改影响内部状态
        return new ArrayList<Task>(tasks);
    }

    @Override
    public void save(List<Task> tasks) throws TaskStorageException {
        this.tasks.clear();
        this.tasks.addAll(tasks);
    }
}
