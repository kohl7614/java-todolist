package todolist.storage;

import java.util.List;

import todolist.exception.TaskStorageException;
import todolist.model.Task;

/**
 * 任务数据的存取接口。
 * <p>业务层（TaskService）只依赖本接口，而不关心数据到底存在文件里
 * 还是内存里。这样更换存储方案（例如以后改成数据库）时，
 * 业务层代码完全不用改动，是「面向接口编程 + 可扩展性」的体现。</p>
 */
public interface TaskRepository {

    /**
     * 从存储介质中读取全部任务。
     *
     * @return 任务列表；首次运行没有任何数据时返回空列表
     * @throws TaskStorageException 读取失败（文件损坏、无法访问等）
     */
    List<Task> load() throws TaskStorageException;

    /**
     * 将全部任务写入存储介质（整体覆盖保存）。
     *
     * @param tasks 要保存的任务列表
     * @throws TaskStorageException 写入失败
     */
    void save(List<Task> tasks) throws TaskStorageException;
}
