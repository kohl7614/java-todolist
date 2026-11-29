package todolist.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import todolist.exception.TaskStorageException;
import todolist.exception.TaskValidationException;
import todolist.filter.TaskFilter;
import todolist.model.Task;
import todolist.storage.TaskRepository;

/**
 * 任务业务服务类：整个系统的「大脑」。
 * <p>职责包括：增删改查任务、数据校验（抛出业务异常）、排序、统计、
 * 调用仓库持久化、以及通过观察者模式通知界面刷新。
 * 业务层只依赖 TaskRepository 接口，不关心存储细节。</p>
 */
public class TaskService {

    /** 任务列表的内存缓存（业务操作都在这份缓存上进行） */
    private final List<Task> tasks = new ArrayList<Task>();

    /** 数据存储方案（接口引用，可切换文件/内存等实现） */
    private final TaskRepository repository;

    /** 注册的界面监听者 */
    private final List<TaskChangeListener> listeners = new ArrayList<TaskChangeListener>();

    /** 后台持久化线程：单线程顺序执行。文件写入不再占用界面线程（EDT），
     *  勾选、删除等操作可得到即时反馈，同时保证多次保存按顺序落盘、互不覆盖。 */
    private final ExecutorService persistExecutor = Executors.newSingleThreadExecutor(new ThreadFactory() {
        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "easytodo-persist");
            t.setDaemon(true);   // 守护线程：不阻止 JVM 正常退出
            return t;
        }
    });

    /** 保存失败时的回调处理器（由界面层注入，避免业务层直接依赖 Swing 组件） */
    private volatile Consumer<String> saveFailureHandler;

    /** 本次运行期间是否已提示过保存失败（避免连续弹窗打扰用户） */
    private volatile boolean saveFailureWarned;

    /**
     * 创建服务并尝试从仓库加载数据。
     *
     * @param repository 存储实现
     * @throws TaskStorageException 加载失败时抛出，由调用方决定兜底策略
     */
    public TaskService(TaskRepository repository) throws TaskStorageException {
        this.repository = repository;
        this.tasks.addAll(repository.load());
    }

    // ==================== 观察者（监听者）管理 ====================

    public void addChangeListener(TaskChangeListener l) {
        if (l != null && !listeners.contains(l)) {
            listeners.add(l);
        }
    }

    public void removeChangeListener(TaskChangeListener l) {
        listeners.remove(l);
    }

    /**
     * 数据变化后的处理：先同步通知所有界面监听者（瞬时完成，用户立即看到反馈），
     * 再把数据快照交给后台线程写盘——磁盘 IO 不再阻塞界面线程。
     * 写盘前先复制快照，避免「界面线程继续修改任务列表」与
     * 「后台线程正在写盘」之间的读写竞争。
     */
    private void persistAndNotify() {
        for (TaskChangeListener l : listeners) {
            l.onTasksChanged();
        }
        final List<Task> snapshot = new ArrayList<Task>(tasks);
        persistExecutor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    repository.save(snapshot);
                    saveFailureWarned = false;   // 恢复正常后，下次失败会重新提醒
                } catch (TaskStorageException e) {
                    Consumer<String> handler = saveFailureHandler;
                    if (handler != null && !saveFailureWarned) {
                        saveFailureWarned = true;
                        handler.accept(e.getMessage());
                    }
                }
            }
        });
    }

    /** 注册「保存失败」提示回调（由界面层注入弹窗逻辑）。 */
    public void setSaveFailureHandler(Consumer<String> handler) {
        this.saveFailureHandler = handler;
    }

    /** 程序退出前调用：等待尚未完成的保存任务全部落盘，防止最后几次修改丢失。 */
    public void shutdown() {
        persistExecutor.shutdown();
        try {
            persistExecutor.awaitTermination(3, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();   // 恢复中断标记，交由调用方处理
        }
    }

    // ==================== 核心业务操作 ====================

    /**
     * 新增任务。标题做非空校验，不合法时抛出业务异常。
     */
    public Task addTask(String title, String note, todolist.model.Priority priority,
                        String category, java.time.LocalDate dueDate)
            throws TaskValidationException, TaskStorageException {
        validateTitle(title);
        Task task = new Task(nextId(), title.trim(), note, priority, category, dueDate,
                false, java.time.LocalDateTime.now());
        tasks.add(task);
        persistAndNotify();
        return task;
    }

    /**
     * 用新的任务对象整体替换同编号的旧任务（编辑操作的底层实现）。
     */
    public Task updateTask(Task updated) throws TaskValidationException, TaskStorageException {
        validateTitle(updated.getTitle());
        int index = indexOf(updated.getId());
        if (index < 0) {
            throw new TaskValidationException("要编辑的任务不存在（id=" + updated.getId() + "）");
        }
        tasks.set(index, updated);
        persistAndNotify();
        return updated;
    }

    /** 删除指定编号的任务；任务不存在时抛出业务异常。 */
    public void removeTask(int id) throws TaskValidationException, TaskStorageException {
        Integer index = indexOf(id);
        if (index == null || index < 0) {
            throw new TaskValidationException("要删除的任务不存在（id=" + id + "）");
        }
        tasks.remove(index.intValue());
        persistAndNotify();
    }

    /** 勾选/取消勾选完成状态：内部生成新任务对象并替换。 */
    public void toggleComplete(int id) throws TaskValidationException, TaskStorageException {
        int index = indexOf(id);
        if (index < 0) {
            throw new TaskValidationException("任务不存在（id=" + id + "）");
        }
        Task old = tasks.get(index);
        tasks.set(index, old.withCompleted(!old.isCompleted()));
        persistAndNotify();
    }

    /** 一键清除所有已完成的任务，返回清除数量。 */
    public int clearCompleted() throws TaskStorageException {
        int before = tasks.size();
        List<Task> remain = new ArrayList<Task>();
        for (Task t : tasks) {
            if (!t.isCompleted()) {
                remain.add(t);
            }
        }
        tasks.clear();
        tasks.addAll(remain);
        int removed = before - tasks.size();
        if (removed > 0) {
            persistAndNotify();
        }
        return removed;
    }

    // ==================== 查询、排序与统计 ====================

    /** 返回全部任务的只读视图。 */
    public List<Task> getAllTasks() {
        return Collections.unmodifiableList(tasks);
    }

    /**
     * 按筛选规则查询任务。
     *
     * @param filter 筛选器；传入 null 表示不做筛选
     * @return 通过筛选的任务副本（对副本排序不影响原数据）
     */
    public List<Task> query(TaskFilter filter) {
        List<Task> result = new ArrayList<Task>();
        for (Task t : tasks) {
            if (filter == null || filter.accept(t)) {   // 多态分派到具体子类
                result.add(t);
            }
        }
        return result;
    }

    /**
     * 智能排序：未完成的在前、已完成的在后；未完成的再按
     * 「截止日期近的优先 -> 优先级高的优先 -> 新创建的优先」排列。
     */
    public void sortByDefaultRule() {
        Collections.sort(tasks, new Comparator<Task>() {
            @Override
            public int compare(Task a, Task b) {
                if (a.isCompleted() != b.isCompleted()) {
                    return a.isCompleted() ? 1 : -1;      // 未完成的排前面
                }
                if (!a.isCompleted()) {
                    // 都未完成：先比截止日期（无期限的排最后）
                    java.time.LocalDate da = a.getDueDate();
                    java.time.LocalDate db = b.getDueDate();
                    if (da == null && db != null) return 1;
                    if (da != null && db == null) return -1;
                    if (da != null && db != null && !da.equals(db)) {
                        return da.isBefore(db) ? -1 : 1;
                    }
                    // 截止日期相同（或都无）：优先级高的在前
                    int byPriority = Integer.compare(
                            a.getPriority().getWeight(), b.getPriority().getWeight());
                    if (byPriority != 0) {
                        return byPriority;
                    }
                }
                // 最后按创建时间倒序（新的在前）
                return b.getCreatedAt().compareTo(a.getCreatedAt());
            }
        });
    }

    /** 统计任务的整体完成情况（计算逻辑封装在 TaskStats 中）。 */
    public TaskStats statistics() {
        return new TaskStats(getAllTasks());
    }

    // ==================== 内部辅助方法 ====================

    /** 生成下一个可用编号：当前最大编号 + 1。 */
    private int nextId() {
        int max = 0;
        for (Task t : tasks) {
            if (t.getId() > max) {
                max = t.getId();
            }
        }
        return max + 1;
    }

    /** 按编号查找任务在列表中的下标，找不到返回 -1。 */
    private int indexOf(int id) {
        for (int i = 0; i < tasks.size(); i++) {
            if (tasks.get(i).getId() == id) {
                return i;
            }
        }
        return -1;
    }

    /** 标题校验：去掉首尾空白后不能为空，长度不超过 50 个字符。 */
    private void validateTitle(String title) throws TaskValidationException {
        if (title == null || title.trim().isEmpty()) {
            throw new TaskValidationException("任务标题不能为空，请填写后再保存！");
        }
        if (title.trim().length() > 50) {
            throw new TaskValidationException("任务标题不能超过 50 个字符！");
        }
    }
}
