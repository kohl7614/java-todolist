package todolist.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import todolist.command.AddSubtaskCommand;
import todolist.command.AddTaskCommand;
import todolist.command.BatchCommand;
import todolist.command.BatchEditCommand;
import todolist.command.ClearCompletedCommand;
import todolist.command.DeleteTaskCommand;
import todolist.command.EditTaskCommand;
import todolist.command.EmptyTrashCommand;
import todolist.command.PurgeTaskCommand;
import todolist.command.RemoveSubtaskCommand;
import todolist.command.RestoreTaskCommand;
import todolist.command.ToggleCompleteCommand;
import todolist.command.ToggleSubtaskCommand;
import todolist.exception.TaskStorageException;
import todolist.exception.TaskValidationException;
import todolist.filter.TaskFilter;
import todolist.model.Priority;
import todolist.model.Recurrence;
import todolist.model.Task;
import todolist.model.TaskDetails;
import todolist.model.TaskValidator;
import todolist.storage.BackupService;
import todolist.storage.BackupEntry;
import todolist.storage.JsonTaskRepository;
import todolist.storage.TaskRepository;

/**
 * 任务内核：应用 TaskCommand、维护快照与撤销/重做历史、产出前后差异事件，
 * 并将完整快照异步交给 TaskRepository。完全不依赖 Swing。
 */
public class TaskService {

    private static final int HISTORY_LIMIT = 100;

    private static final Comparator<Task> DEFAULT_ORDER = new Comparator<Task>() {
        @Override
        public int compare(Task a, Task b) {
            if (a.isDeleted() != b.isDeleted()) {
                return a.isDeleted() ? 1 : -1;
            }
            if (a.isCompleted() != b.isCompleted()) {
                return a.isCompleted() ? 1 : -1;
            }
            if (!a.isCompleted()) {
                LocalDateTime da = a.getDueAt();
                LocalDateTime db = b.getDueAt();
                if (da == null && db != null) {
                    return 1;
                }
                if (da != null && db == null) {
                    return -1;
                }
                if (da != null) {
                    int byDue = da.compareTo(db);
                    if (byDue != 0) {
                        return byDue;
                    }
                }
                int byPriority = Integer.compare(
                        a.getPriority().getWeight(), b.getPriority().getWeight());
                if (byPriority != 0) {
                    return byPriority;
                }
            } else {
                LocalDateTime ca = a.getCompletedAt();
                LocalDateTime cb = b.getCompletedAt();
                if (ca == null && cb != null) {
                    return 1;
                }
                if (ca != null && cb == null) {
                    return -1;
                }
                if (ca != null) {
                    int byCompleted = cb.compareTo(ca);
                    if (byCompleted != 0) {
                        return byCompleted;
                    }
                }
            }
            int byCreated = b.getCreatedAt().compareTo(a.getCreatedAt());
            if (byCreated != 0) {
                return byCreated;
            }
            return Integer.compare(a.getId(), b.getId());
        }
    };

    private List<Task> tasks = new ArrayList<Task>();
    private final TaskRepository repository;
    private final Clock clock;
    private final List<TaskChangeListener> listeners = new ArrayList<TaskChangeListener>();
    private final List<HistoryEntry> undoStack = new ArrayList<HistoryEntry>();
    private final List<HistoryEntry> redoStack = new ArrayList<HistoryEntry>();
    private int revision;

    private final ExecutorService persistExecutor = Executors.newSingleThreadExecutor(new ThreadFactory() {
        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "easytodo-persist");
            t.setDaemon(true);
            return t;
        }
    });

    private volatile Consumer<String> saveFailureHandler;
    private volatile boolean saveFailureWarned;
    private volatile String lastSaveFailure;
    /** 恢复/导入写入后若内存重载失败，禁止旧状态继续写入磁盘，避免覆盖刚写入的数据。 */
    private volatile boolean saveBlocked;

    public TaskService(TaskRepository repository) throws TaskStorageException {
        this(repository, Clock.systemDefaultZone());
    }

    public TaskService(TaskRepository repository, Clock clock) throws TaskStorageException {
        this.repository = repository;
        this.clock = clock == null ? Clock.systemDefaultZone() : clock;
        this.tasks.addAll(repository.load());
        sortByDefaultRule();
    }

    public Clock getClock() {
        return clock;
    }

    // ==================== 监听者 ====================

    public void addChangeListener(TaskChangeListener l) {
        if (l != null && !listeners.contains(l)) {
            listeners.add(l);
        }
    }

    public void removeChangeListener(TaskChangeListener l) {
        listeners.remove(l);
    }

    public void setSaveFailureHandler(Consumer<String> handler) {
        this.saveFailureHandler = handler;
    }

    private void notifyAndPersist(TaskChangeSet changeSet) {
        final List<Task> snapshot = new ArrayList<Task>(tasks);
        persistExecutor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    repository.save(snapshot);
                    saveFailureWarned = false;
                    lastSaveFailure = null;
                } catch (TaskStorageException e) {
                    lastSaveFailure = e.getMessage();
                    Consumer<String> handler = saveFailureHandler;
                    if (handler != null && !saveFailureWarned) {
                        saveFailureWarned = true;
                        handler.accept(e.getMessage());
                    }
                }
            }
        });
        notifyListeners(changeSet);
    }

    private void notifyListeners(TaskChangeSet changeSet) {
        for (TaskChangeListener listener : new ArrayList<TaskChangeListener>(listeners)) {
            try {
                listener.onTasksChanged(changeSet);
            } catch (RuntimeException brokenListener) {
                // 一个视图的异常不能阻止保存，也不能饿死其他观察者。
                brokenListener.printStackTrace();
            }
        }
    }

    /**
     * 等待单线程保存队列中已有任务全部完成（不关闭执行器）。
     * 备份/导出之前调用它，确保快照包含刚刚确认的修改。
     */
    public void flushPendingSaves() {
        final CountDownLatch barrier = new CountDownLatch(1);
        try {
            persistExecutor.execute(new Runnable() {
                @Override
                public void run() {
                    barrier.countDown();
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException e) {
            return;
        }
        boolean interrupted = false;
        for (;;) {
            try {
                barrier.await();
                break;
            } catch (InterruptedException e) {
                interrupted = true;
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    /** 仅 JSON 文件仓库提供备份目录能力；内存仓库返回 null。 */
    public BackupService getBackupService() {
        if (repository instanceof JsonTaskRepository) {
            return new BackupService((JsonTaskRepository) repository);
        }
        return null;
    }

    /**
     * 在外部恢复/导入成功后重新加载数据文件，并丢弃旧内存状态与撤销历史。
     * 该调用不再排队保存，避免把即将丢弃的内存状态写回刚恢复的文件。
     */
    public void reloadFromRepository() throws TaskStorageException {
        List<Task> before = new ArrayList<Task>(tasks);
        List<Task> loaded;
        try {
            loaded = repository.load();
        } catch (TaskStorageException reloadError) {
            saveBlocked = true;
            undoStack.clear();
            redoStack.clear();
            revision++;
            notifyListeners(TaskChangeSet.empty(revision, TaskChangeSet.Origin.RELOAD));
            throw reloadError;
        }
        sortTasks(loaded);
        saveBlocked = false;
        undoStack.clear();
        redoStack.clear();
        revision++;
        tasks = loaded;
        TaskChangeSet changeSet = TaskChangeSet.diff(revision,
                TaskChangeSet.Origin.RELOAD, before, tasks);
        notifyListeners(changeSet);
    }

    /**
     * 依次执行 flush → 恢复备份 → 重载；任一步失败都返回异常给界面。
     * 恢复写入之后的重载若失败，reloadFromRepository 会进入禁止保存的保护状态。
     */
    public int restoreFromBackup(BackupEntry entry) throws TaskStorageException {
        BackupService backupService = getBackupService();
        if (backupService == null) {
            throw new TaskStorageException("当前数据源没有可用的文件备份。");
        }
        flushPendingSaves();
        int count = backupService.restore(entry);
        try {
            reloadFromRepository();
        } catch (TaskStorageException reloadError) {
            throw new TaskStorageException("数据已恢复，但重新载入失败："
                    + reloadError.getMessage()
                    + "。已禁止继续修改和自动保存，请重启应用或重新恢复数据。",
                    reloadError);
        }
        return count;
    }

    /**
     * 依次执行 flush → 只读导入 → 重载；与 restoreFromBackup 相同的失败保护。
     */
    public int importFromFile(Path source) throws TaskStorageException {
        BackupService backupService = getBackupService();
        if (backupService == null) {
            throw new TaskStorageException("当前数据源没有可用的文件备份。");
        }
        flushPendingSaves();
        int count = backupService.importData(source);
        try {
            reloadFromRepository();
        } catch (TaskStorageException reloadError) {
            throw new TaskStorageException("数据已导入，但重新载入失败："
                    + reloadError.getMessage()
                    + "。已禁止继续修改和自动保存，请重启应用或重新恢复数据。",
                    reloadError);
        }
        return count;
    }

    /**
     * 等待所有已排队的保存任务真正落盘后再返回。关闭阶段不能只等固定几秒，
     * 否则最后一批已向用户确认的修改可能在后台线程里被截断。
     */
    public void shutdown() {
        persistExecutor.shutdown();
        boolean interrupted = false;
        for (;;) {
            try {
                if (persistExecutor.awaitTermination(Long.MAX_VALUE, TimeUnit.NANOSECONDS)) {
                    break;
                }
            } catch (InterruptedException e) {
                interrupted = true;
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
        String failure = lastSaveFailure;
        if (failure != null) {
            System.err.println("EasyToDo：退出前仍有保存失败，最近的错误：" + failure);
        }
    }

    // ==================== 命令入口 ====================

    private TaskChangeSet execute(TaskCommand command) throws TaskValidationException {
        if (saveBlocked) {
            throw new TaskValidationException(
                    "数据重载失败，当前已禁止修改和自动保存；请重启应用或重新恢复数据。");
        }
        List<Task> before = new ArrayList<Task>(tasks);
        List<Task> after = command.apply(new ArrayList<Task>(before),
                LocalDateTime.now(clock));
        sortTasks(after);
        TaskChangeSet probe = TaskChangeSet.diff(revision + 1,
                TaskChangeSet.Origin.USER, before, after);
        if (probe.isEmpty()) {
            return TaskChangeSet.empty(revision, TaskChangeSet.Origin.USER);
        }
        revision++;
        tasks = after;
        undoStack.add(new HistoryEntry(command.description(), before, after));
        while (undoStack.size() > HISTORY_LIMIT) {
            undoStack.remove(0);
        }
        redoStack.clear();
        TaskChangeSet changeSet = new TaskChangeSet(revision,
                TaskChangeSet.Origin.USER, probe.getChanges());
        notifyAndPersist(changeSet);
        return changeSet;
    }

    public Task addTask(TaskDetails details) throws TaskValidationException {
        TaskChangeSet changeSet = execute(new AddTaskCommand(details));
        for (TaskChange change : changeSet.getChanges()) {
            if (change.isAdded()) {
                return change.getAfter();
            }
        }
        throw new IllegalStateException("新增任务没有产生 ADDED 事件");
    }

    /**
     * 原子批量新增（例如思考任务规划 Agent 确认后的步骤）。全部 AddTaskCommand
     * 包在一条 BatchCommand 中：只产生一条撤销历史；任一任务校验失败时整批不变。
     */
    public int addTasks(List<TaskDetails> detailsList, String description)
            throws TaskValidationException {
        if (detailsList == null || detailsList.isEmpty()) {
            return 0;
        }
        List<TaskCommand> commands = new ArrayList<TaskCommand>();
        for (TaskDetails details : detailsList) {
            commands.add(new AddTaskCommand(details));
        }
        String label = description == null || description.trim().isEmpty()
                ? "AI 拆解并添加 " + detailsList.size() + " 条待办" : description;
        execute(new BatchCommand(commands, label));
        return detailsList.size();
    }

    /**
     * 兼容原界面的新建入口。LocalDate 语义仍是截止日当天 23:59。
     */
    public Task addTask(String title, String note, todolist.model.Priority priority,
                        String category, LocalDate dueDate)
            throws TaskValidationException {
        LocalDateTime dueAt = dueDate == null ? null : dueDate.atTime(23, 59);
        return addTask(new TaskDetails(title, note, priority, category, dueAt,
                null, null, Recurrence.NONE, 0));
    }

    public Task editTask(int id, TaskDetails details) throws TaskValidationException {
        TaskChangeSet changeSet = execute(new EditTaskCommand(id, details));
        TaskChange change = changeSet.getChangeFor(id);
        if (change != null && change.getAfter() != null) {
            return change.getAfter();
        }
        Task current = getTaskById(id);
        if (current == null) {
            throw new IllegalStateException("编辑任务没有产生可见变化");
        }
        return current;
    }

    /** 兼容旧界面：把已有 Task 的可编辑字段整体写回。 */
    public Task updateTask(Task updated) throws TaskValidationException {
        return editTask(updated.getId(), TaskDetails.fromTask(updated));
    }

    public void removeTask(int id) throws TaskValidationException {
        execute(new DeleteTaskCommand(id));
    }

    public void restoreTask(int id) throws TaskValidationException {
        execute(new RestoreTaskCommand(id));
    }

    public void purgeTask(int id) throws TaskValidationException {
        execute(new PurgeTaskCommand(id));
    }

    public int emptyTrash() throws TaskValidationException {
        int count = getDeletedTasks().size();
        if (count == 0) {
            return 0;
        }
        execute(new EmptyTrashCommand());
        return count;
    }

    public void toggleComplete(int id) throws TaskValidationException {
        execute(new ToggleCompleteCommand(id));
    }

    public int clearCompleted() throws TaskValidationException {
        int count = 0;
        for (Task task : tasks) {
            if (!task.isDeleted() && task.isCompleted()) {
                count++;
            }
        }
        if (count == 0) {
            return 0;
        }
        execute(new ClearCompletedCommand());
        return count;
    }

    // ==================== 批量操作 ====================

    /**
     * 将选中的未完成任务标记为完成（已完成的目标不反勾）。
     * 仍通过 ToggleCompleteCommand 完成，重复任务的后继语义保持不变。
     */
    public int completeTasks(Collection<Integer> ids) throws TaskValidationException {
        List<Task> targets = new ArrayList<Task>();
        for (Task task : activeTasks(ids)) {
            if (!task.isCompleted()) {
                targets.add(task);
            }
        }
        if (targets.isEmpty()) {
            return 0;
        }
        List<TaskCommand> commands = new ArrayList<TaskCommand>();
        for (Task task : targets) {
            commands.add(new ToggleCompleteCommand(task.getId()));
        }
        execute(new BatchCommand(commands, "批量完成 " + targets.size() + " 项"));
        return targets.size();
    }

    public int deleteTasks(Collection<Integer> ids) throws TaskValidationException {
        List<Task> targets = activeTasks(ids);
        if (targets.isEmpty()) {
            return 0;
        }
        List<TaskCommand> commands = new ArrayList<TaskCommand>();
        for (Task task : targets) {
            commands.add(new DeleteTaskCommand(task.getId()));
        }
        execute(new BatchCommand(commands, "批量移入回收站 " + targets.size() + " 项"));
        return targets.size();
    }

    public int setPriorityForTasks(Collection<Integer> ids, Priority priority)
            throws TaskValidationException {
        if (priority == null) {
            throw new TaskValidationException("优先级不能为空。");
        }
        List<Task> targets = new ArrayList<Task>();
        for (Task task : activeTasks(ids)) {
            if (task.getPriority() != priority) {
                targets.add(task);
            }
        }
        if (targets.isEmpty()) {
            return 0;
        }
        execute(BatchEditCommand.setPriority(idsOf(targets), priority,
                "批量设置优先级 " + targets.size() + " 项"));
        return targets.size();
    }

    public int setDueAtForTasks(Collection<Integer> ids, LocalDateTime dueAt)
            throws TaskValidationException {
        List<Task> targets = new ArrayList<Task>();
        for (Task task : activeTasks(ids)) {
            if (!Objects.equals(task.getDueAt(), dueAt)) {
                targets.add(task);
            }
        }
        if (targets.isEmpty()) {
            return 0;
        }
        execute(BatchEditCommand.setDueAt(idsOf(targets), dueAt,
                "批量设置截止时间 " + targets.size() + " 项"));
        return targets.size();
    }

    public int addTagToTasks(Collection<Integer> ids, String tag)
            throws TaskValidationException {
        List<String> normalized = TaskValidator.normalizeTags(
                tag == null ? Collections.<String>emptyList()
                        : Collections.singletonList(tag));
        if (normalized.isEmpty()) {
            throw new TaskValidationException("标签不能为空。");
        }
        String value = normalized.get(0);
        List<Task> targets = new ArrayList<Task>();
        for (Task task : activeTasks(ids)) {
            if (!task.getTags().contains(value)) {
                targets.add(task);
            }
        }
        if (targets.isEmpty()) {
            return 0;
        }
        execute(BatchEditCommand.addTag(idsOf(targets), value,
                "批量添加标签 " + targets.size() + " 项"));
        return targets.size();
    }

    private List<Task> activeTasks(Collection<Integer> ids) {
        List<Task> result = new ArrayList<Task>();
        if (ids == null) {
            return result;
        }
        Set<Integer> seen = new HashSet<Integer>();
        for (Integer id : ids) {
            if (id == null || !seen.add(id)) {
                continue;
            }
            Task task = getTaskById(id.intValue());
            if (task != null && !task.isDeleted()) {
                result.add(task);
            }
        }
        return result;
    }

    private static List<Integer> idsOf(List<Task> tasks) {
        List<Integer> result = new ArrayList<Integer>();
        for (Task task : tasks) {
            result.add(Integer.valueOf(task.getId()));
        }
        return result;
    }

    public void addSubtask(int taskId, String title) throws TaskValidationException {
        execute(new AddSubtaskCommand(taskId, title));
    }

    public void toggleSubtask(int taskId, int index) throws TaskValidationException {
        execute(new ToggleSubtaskCommand(taskId, index));
    }

    public void removeSubtask(int taskId, int index) throws TaskValidationException {
        execute(new RemoveSubtaskCommand(taskId, index));
    }

    // ==================== 撤销 / 重做 ====================

    public boolean canUndo() {
        return !saveBlocked && !undoStack.isEmpty();
    }

    public boolean canRedo() {
        return !saveBlocked && !redoStack.isEmpty();
    }

    public String undoDescription() {
        return undoStack.isEmpty() ? null : undoStack.get(undoStack.size() - 1).description;
    }

    public String redoDescription() {
        return redoStack.isEmpty() ? null : redoStack.get(redoStack.size() - 1).description;
    }

    public boolean undo() {
        if (saveBlocked || undoStack.isEmpty()) {
            return false;
        }
        HistoryEntry entry = undoStack.remove(undoStack.size() - 1);
        switchSnapshot(entry.before, TaskChangeSet.Origin.UNDO);
        redoStack.add(entry);
        return true;
    }

    public boolean redo() {
        if (saveBlocked || redoStack.isEmpty()) {
            return false;
        }
        HistoryEntry entry = redoStack.remove(redoStack.size() - 1);
        switchSnapshot(entry.after, TaskChangeSet.Origin.REDO);
        undoStack.add(entry);
        while (undoStack.size() > HISTORY_LIMIT) {
            undoStack.remove(0);
        }
        return true;
    }

    private void switchSnapshot(List<Task> target, TaskChangeSet.Origin origin) {
        List<Task> before = new ArrayList<Task>(tasks);
        List<Task> after = new ArrayList<Task>(target);
        sortTasks(after);
        revision++;
        tasks = after;
        TaskChangeSet changeSet = TaskChangeSet.diff(revision, origin, before, after);
        notifyAndPersist(changeSet);
    }

    // ==================== 查询、排序与统计 ====================

    /** 所有未删除任务（保持当前默认排序）的只读快照。 */
    public List<Task> getAllTasks() {
        List<Task> result = new ArrayList<Task>();
        for (Task task : tasks) {
            if (!task.isDeleted()) {
                result.add(task);
            }
        }
        return Collections.unmodifiableList(result);
    }

    /** 回收站中的任务，最近删除的在前。 */
    public List<Task> getDeletedTasks() {
        List<Task> result = new ArrayList<Task>();
        for (Task task : tasks) {
            if (task.isDeleted()) {
                result.add(task);
            }
        }
        Collections.sort(result, new Comparator<Task>() {
            @Override
            public int compare(Task a, Task b) {
                LocalDateTime da = a.getDeletedAt();
                LocalDateTime db = b.getDeletedAt();
                if (da == null && db != null) {
                    return 1;
                }
                if (da != null && db == null) {
                    return -1;
                }
                if (da != null) {
                    int byDeleted = db.compareTo(da);
                    if (byDeleted != 0) {
                        return byDeleted;
                    }
                }
                return Integer.compare(a.getId(), b.getId());
            }
        });
        return Collections.unmodifiableList(result);
    }

    /** 按 id 查任意状态的任务，供界面与调试使用；找不到返回 null。 */
    public Task getTaskById(int id) {
        for (Task task : tasks) {
            if (task.getId() == id) {
                return task;
            }
        }
        return null;
    }

    /**
     * 按筛选规则查询未删除任务。返回新列表，界面可自行附加排序。
     */
    public List<Task> query(TaskFilter filter) {
        List<Task> result = new ArrayList<Task>();
        for (Task task : tasks) {
            if (!task.isDeleted() && (filter == null || filter.accept(task))) {
                result.add(task);
            }
        }
        return result;
    }

    public TaskStats statistics() {
        return new TaskStats(getAllTasks(), LocalDateTime.now(clock));
    }

    /** 最近 days 天（含今天）的未删除任务完成趋势。 */
    public CompletionTrend completionTrend(int days) {
        return CompletionTrend.lastDays(getAllTasks(), days, LocalDate.now(clock));
    }

    /** 默认排序：未完成在前、截止近/优先级高/新创建在前；删除放最后。 */
    public void sortByDefaultRule() {
        sortTasks(tasks);
    }

    private static void sortTasks(List<Task> list) {
        Collections.sort(list, DEFAULT_ORDER);
    }

    private static final class HistoryEntry {
        final String description;
        final List<Task> before;
        final List<Task> after;

        HistoryEntry(String description, List<Task> before, List<Task> after) {
            this.description = description;
            this.before = Collections.unmodifiableList(new ArrayList<Task>(before));
            this.after = Collections.unmodifiableList(new ArrayList<Task>(after));
        }
    }
}
