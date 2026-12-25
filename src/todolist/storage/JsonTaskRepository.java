package todolist.storage;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Clock;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import todolist.exception.TaskStorageException;
import todolist.exception.TaskValidationException;
import todolist.model.Priority;
import todolist.model.Recurrence;
import todolist.model.RecurrenceRule;
import todolist.model.Subtask;
import todolist.model.Task;
import todolist.model.TaskDetails;
import todolist.model.TaskValidator;

/**
 * JSON 文件仓库 v3。
 *
 * <ul>
 *   <li>读取 v1/v2 时先原样备份再迁移为 v3；</li>
 *   <li>保存时先做每日首份备份，再写临时文件、fsync、原子替换；</li>
 *   <li>任何一条记录不合法都会整体失败，绝不静默跳过。</li>
 * </ul>
 */
public class JsonTaskRepository implements TaskRepository {

    public static final int CURRENT_VERSION = 3;

    private final Path file;
    private final Path backupDir;
    private final Clock clock;

    /** 使用默认路径（用户主目录/.easytodo/tasks.json）。 */
    public JsonTaskRepository() {
        this(Paths.get(System.getProperty("user.home"), ".easytodo", "tasks.json"));
    }

    /** 使用指定数据文件，备份放到同目录 backups/。 */
    public JsonTaskRepository(Path file) {
        this(file, defaultBackupDir(file), Clock.systemDefaultZone());
    }

    /** 测试或高级用法：分别指定数据文件与备份目录。 */
    public JsonTaskRepository(Path file, Path backupDir) {
        this(file, backupDir, Clock.systemDefaultZone());
    }

    /** 测试或高级用法：再注入时钟，决定每日备份文件名中的日期。 */
    public JsonTaskRepository(Path file, Path backupDir, Clock clock) {
        this.file = file;
        this.backupDir = backupDir;
        this.clock = clock == null ? Clock.systemDefaultZone() : clock;
    }

    private static Path defaultBackupDir(Path file) {
        Path absolute = file.toAbsolutePath();
        Path parent = absolute.getParent();
        return (parent == null ? Paths.get(".") : parent).resolve("backups");
    }

    @Override
    public List<Task> load() throws TaskStorageException {
        return loadData(true);
    }

    /**
     * 只读预览任意 v1/v2/v3 JSON：解析并做完整校验，但不迁移、不备份、不改源文件。
     */
    public static List<Task> previewFile(Path file) throws TaskStorageException {
        if (file == null || !Files.isRegularFile(file)) {
            throw new TaskStorageException("文件不存在或不是普通文件：" + file);
        }
        return new JsonTaskRepository(file).loadData(false);
    }

    private List<Task> loadData(boolean migrate) throws TaskStorageException {
        if (!Files.exists(file)) {
            return new ArrayList<Task>();
        }
        try {
            byte[] raw = Files.readAllBytes(file);
            Object parsed = JsonUtil.parse(new String(raw, StandardCharsets.UTF_8));
            if (!(parsed instanceof Map)) {
                throw new TaskStorageException("数据文件顶层不是 JSON 对象：" + file);
            }
            Map<?, ?> root = (Map<?, ?>) parsed;
            int version = readVersion(root);
            LocalDateTime fallbackCreatedAt = fileModifiedTime();
            if (version == 1) {
                List<Task> migrated = readTasks(root, true, fallbackCreatedAt);
                if (migrate) {
                    backupBeforeMigration(raw, 1);
                    atomicWrite(file, serialize(migrated));
                }
                return migrated;
            }
            if (version == 2) {
                List<Task> migrated = readTasks(root, false, fallbackCreatedAt);
                if (migrate) {
                    backupBeforeMigration(raw, 2);
                    atomicWrite(file, serialize(migrated));
                }
                return migrated;
            }
            if (version == CURRENT_VERSION) {
                return readTasks(root, false, fallbackCreatedAt);
            }
            throw new TaskStorageException("不支持的数据版本：" + version + "（" + file + "）");
        } catch (TaskStorageException e) {
            throw e;
        } catch (IOException e) {
            throw new TaskStorageException("读取或迁移数据文件失败：" + file, e);
        } catch (RuntimeException e) {
            throw new TaskStorageException("数据文件格式损坏（JSON 解析失败）：" + file, e);
        }
    }

    /** 当前主数据文件路径（只读查询用）。 */
    public Path getFile() {
        return file;
    }

    /** 备份目录路径（只读查询用）。 */
    public Path getBackupDir() {
        return backupDir;
    }

    /** 注入的时钟；每日备份命名与手动快照时间都来自它。 */
    public Clock getClock() {
        return clock;
    }

    /**
     * 把当前数据文件原样复制为新的快照文件，文件名带前缀、时间与冲突后缀。
     * 不改写当前文件，也不读取为任务对象。
     */
    public Path createSnapshot(String prefix) throws TaskStorageException {
        if (prefix == null || !prefix.matches("[A-Za-z0-9_-]+")) {
            throw new TaskStorageException("快照前缀只能包含字母、数字、下划线和连字符。");
        }
        if (!Files.exists(file)) {
            throw new TaskStorageException("当前还没有数据文件可备份：" + file);
        }
        try {
            byte[] raw = Files.readAllBytes(file);
            Files.createDirectories(backupDir);
            String stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS")
                    .format(LocalDateTime.now(clock));
            Path snapshot = backupDir.resolve(prefix + "-" + stamp + ".json");
            int suffix = 1;
            while (Files.exists(snapshot)) {
                snapshot = backupDir.resolve(prefix + "-" + stamp + "-" + suffix + ".json");
                suffix++;
            }
            atomicWrite(snapshot, raw);
            return snapshot;
        } catch (IOException e) {
            throw new TaskStorageException("创建数据快照失败：" + file, e);
        }
    }

    /**
     * 用已校验的任务整体替换主文件，不创建额外每日备份。调用方负责先写恢复前快照。
     */
    void overwriteWith(List<Task> tasks) throws TaskStorageException {
        if (tasks == null) {
            throw new TaskStorageException("要写入的任务列表不能为空。");
        }
        try {
            atomicWrite(file, serialize(tasks));
        } catch (IOException e) {
            throw new TaskStorageException("写回数据文件失败：" + file, e);
        }
    }

    @Override
    public void save(List<Task> tasks) throws TaskStorageException {
        if (tasks == null) {
            throw new TaskStorageException("要保存的任务列表不能为空。");
        }
        try {
            byte[] bytes = serialize(tasks);
            if (Files.exists(file)) {
                backupDailyIfNeeded(Files.readAllBytes(file));
            }
            atomicWrite(file, bytes);
        } catch (IOException e) {
            throw new TaskStorageException("保存数据文件失败：" + file, e);
        }
    }

    // ==================== 读取与版本迁移 ====================

    private int readVersion(Map<?, ?> root) throws TaskStorageException {
        Object value = root.get("version");
        if (value == null) {
            return 1;
        }
        int version;
        try {
            version = asInt(value, "version");
        } catch (RuntimeException e) {
            throw new TaskStorageException("version 字段不合法：" + value, e);
        }
        return version;
    }

    private List<Task> readTasks(Map<?, ?> root, boolean legacy,
                                 LocalDateTime fallbackCreatedAt) throws TaskStorageException {
        Object rawArray = root.get("tasks");
        if (!(rawArray instanceof List)) {
            throw new TaskStorageException("数据文件缺少 tasks 数组。");
        }
        List<?> array = (List<?>) rawArray;
        List<Task> result = new ArrayList<Task>();
        Set<Integer> ids = new HashSet<Integer>();
        for (int i = 0; i < array.size(); i++) {
            Object item = array.get(i);
            if (!(item instanceof Map)) {
                throw new TaskStorageException("第 " + (i + 1) + " 条任务记录损坏：不是对象");
            }
            try {
                Task task = readTask((Map<?, ?>) item, legacy, fallbackCreatedAt);
                if (!ids.add(Integer.valueOf(task.getId()))) {
                    throw new IllegalArgumentException("任务 id 重复：" + task.getId());
                }
                result.add(task);
            } catch (TaskStorageException e) {
                throw new TaskStorageException("第 " + (i + 1) + " 条任务记录损坏：" + e.getMessage(), e);
            } catch (RuntimeException e) {
                throw new TaskStorageException("第 " + (i + 1) + " 条任务记录损坏："
                        + e.getMessage(), e);
            }
        }
        return result;
    }

    private Task readTask(Map<?, ?> m, boolean legacy, LocalDateTime fallbackCreatedAt)
            throws TaskStorageException {
        int id;
        try {
            id = asInt(m.get("id"), "id");
        } catch (RuntimeException e) {
            throw new TaskStorageException("id 缺失或不是整数", e);
        }
        if (id <= 0) {
            throw new TaskStorageException("id 必须是正整数");
        }
        Object rawTitle = m.get("title");
        if (!(rawTitle instanceof String) || ((String) rawTitle).trim().isEmpty()) {
            throw new TaskStorageException("title 缺失或为空");
        }
        String title = (String) rawTitle;
        String note = optionalString(m.get("note"), "note", "");
        Priority priority = readPriority(m.get("priority"), legacy);
        String category = optionalString(m.get("category"), "category", "其他");

        LocalDateTime dueAt = legacy
                ? readLegacyDueDate(m.get("dueDate"))
                : readDateTime(m.get("dueAt"), "dueAt");

        boolean completed = readBoolean(m.get("completed"), "completed", false);
        LocalDateTime createdAt = readDateTime(m.get("createdAt"), "createdAt");
        if (createdAt == null) {
            createdAt = fallbackCreatedAt;
        }
        LocalDateTime completedAt = readDateTime(m.get("completedAt"), "completedAt");

        List<Subtask> subtasks = readSubtasks(m.get("subtasks"));
        List<String> tags = readStrings(m.get("tags"), "tags");
        Recurrence recurrence = readRecurrence(m.get("recurrence"), legacy);
        int recurrenceInterval = readOptionalInt(
                m.get("recurrenceInterval"), "recurrenceInterval", 1);
        List<Integer> recurrenceWeekdays = readIntList(
                m.get("recurrenceWeekdays"), "recurrenceWeekdays");
        LocalDate recurrenceUntil = readOptionalDate(
                m.get("recurrenceUntil"), "recurrenceUntil");
        int estimatedMinutes = readOptionalInt(m.get("estimatedMinutes"), "estimatedMinutes", 0);
        int remindBeforeMinutes = readOptionalInt(
                m.get("remindBeforeMinutes"), "remindBeforeMinutes", 0);
        boolean deleted = readBoolean(m.get("deleted"), "deleted", false);
        LocalDateTime deletedAt = readDateTime(m.get("deletedAt"), "deletedAt");
        int recurrenceParentId = readOptionalInt(
                m.get("recurrenceParentId"), "recurrenceParentId", 0);

        TaskDetails valid;
        try {
            RecurrenceRule rule = RecurrenceRule.of(recurrence, recurrenceInterval,
                    recurrenceWeekdays, recurrenceUntil);
            valid = TaskValidator.validate(new TaskDetails(title, note, priority, category,
                    dueAt, subtasks, tags, rule, estimatedMinutes, remindBeforeMinutes));
        } catch (TaskValidationException e) {
            throw new TaskStorageException("任务内容不合法：" + e.getMessage(), e);
        }

        return new Task.Builder(id)
                .title(valid.getTitle())
                .note(valid.getNote())
                .priority(valid.getPriority())
                .category(valid.getCategory())
                .dueAt(valid.getDueAt())
                .completed(completed)
                .createdAt(createdAt)
                .completedAt(completedAt)
                .subtasks(valid.getSubtasks())
                .tags(valid.getTags())
                .recurrenceRule(valid.getRecurrenceRule())
                .estimatedMinutes(valid.getEstimatedMinutes())
                .remindBeforeMinutes(valid.getRemindBeforeMinutes())
                .deleted(deleted)
                .deletedAt(deletedAt)
                .recurrenceParentId(recurrenceParentId)
                .build();
    }

    private Priority readPriority(Object value, boolean legacy) throws TaskStorageException {
        if (value == null || String.valueOf(value).trim().isEmpty()) {
            return Priority.MEDIUM;
        }
        if (!(value instanceof String)) {
            throw new TaskStorageException("priority 不是字符串");
        }
        try {
            return Priority.valueOf((String) value);
        } catch (IllegalArgumentException e) {
            if (legacy) {
                return Priority.MEDIUM;
            }
            throw new TaskStorageException("未知 priority：" + value, e);
        }
    }

    private Recurrence readRecurrence(Object value, boolean legacy) throws TaskStorageException {
        if (value == null || String.valueOf(value).trim().isEmpty()) {
            return Recurrence.NONE;
        }
        if (!(value instanceof String)) {
            throw new TaskStorageException("recurrence 不是字符串");
        }
        try {
            return Recurrence.valueOf((String) value);
        } catch (IllegalArgumentException e) {
            if (legacy) {
                return Recurrence.NONE;
            }
            throw new TaskStorageException("未知 recurrence：" + value, e);
        }
    }

    private LocalDateTime readLegacyDueDate(Object value) throws TaskStorageException {
        if (value == null || String.valueOf(value).trim().isEmpty()) {
            return null;
        }
        if (!(value instanceof String)) {
            throw new TaskStorageException("dueDate 不是字符串");
        }
        try {
            return LocalDate.parse((String) value).atTime(23, 59);
        } catch (RuntimeException e) {
            throw new TaskStorageException("dueDate 格式错误：" + value, e);
        }
    }

    private LocalDateTime readDateTime(Object value, String field) throws TaskStorageException {
        if (value == null || String.valueOf(value).trim().isEmpty()) {
            return null;
        }
        if (!(value instanceof String)) {
            throw new TaskStorageException(field + " 不是字符串");
        }
        try {
            return LocalDateTime.parse((String) value);
        } catch (RuntimeException e) {
            throw new TaskStorageException(field + " 格式错误：" + value, e);
        }
    }

    private LocalDate readOptionalDate(Object value, String field) throws TaskStorageException {
        if (value == null || String.valueOf(value).trim().isEmpty()) {
            return null;
        }
        if (!(value instanceof String)) {
            throw new TaskStorageException(field + " 不是字符串");
        }
        try {
            return LocalDate.parse((String) value);
        } catch (RuntimeException e) {
            throw new TaskStorageException(field + " 格式错误：" + value, e);
        }
    }

    private List<Integer> readIntList(Object value, String field) throws TaskStorageException {
        List<Integer> result = new ArrayList<Integer>();
        if (value == null) {
            return result;
        }
        if (!(value instanceof List)) {
            throw new TaskStorageException(field + " 不是数组");
        }
        for (Object item : (List<?>) value) {
            try {
                result.add(Integer.valueOf(asInt(item, field)));
            } catch (RuntimeException e) {
                throw new TaskStorageException(field + " 的元素不是整数", e);
            }
        }
        return result;
    }

    private String optionalString(Object value, String field, String fallback)
            throws TaskStorageException {
        if (value == null) {
            return fallback;
        }
        if (!(value instanceof String)) {
            throw new TaskStorageException(field + " 不是字符串");
        }
        return (String) value;
    }

    private boolean readBoolean(Object value, String field, boolean fallback)
            throws TaskStorageException {
        if (value == null) {
            return fallback;
        }
        if (!(value instanceof Boolean)) {
            throw new TaskStorageException(field + " 不是布尔值");
        }
        return ((Boolean) value).booleanValue();
    }

    private int readOptionalInt(Object value, String field, int fallback)
            throws TaskStorageException {
        if (value == null) {
            return fallback;
        }
        try {
            return asInt(value, field);
        } catch (RuntimeException e) {
            throw new TaskStorageException(field + " 不是整数", e);
        }
    }

    private List<Subtask> readSubtasks(Object value) throws TaskStorageException {
        if (value == null) {
            return new ArrayList<Subtask>();
        }
        if (!(value instanceof List)) {
            throw new TaskStorageException("subtasks 不是数组");
        }
        List<Subtask> result = new ArrayList<Subtask>();
        for (Object item : (List<?>) value) {
            if (!(item instanceof Map)) {
                throw new TaskStorageException("subtask 记录不是对象");
            }
            Map<?, ?> sm = (Map<?, ?>) item;
            Object st = sm.get("title");
            if (!(st instanceof String)) {
                throw new TaskStorageException("subtask.title 缺失或不是字符串");
            }
            boolean done = readBoolean(sm.get("completed"), "subtask.completed", false);
            result.add(new Subtask((String) st, done));
        }
        return result;
    }

    private List<String> readStrings(Object value, String field) throws TaskStorageException {
        List<String> result = new ArrayList<String>();
        if (value == null) {
            return result;
        }
        if (!(value instanceof List)) {
            throw new TaskStorageException(field + " 不是数组");
        }
        for (Object item : (List<?>) value) {
            if (!(item instanceof String)) {
                throw new TaskStorageException(field + " 的元素不是字符串");
            }
            result.add((String) item);
        }
        return result;
    }

    private LocalDateTime fileModifiedTime() {
        try {
            FileTime time = Files.getLastModifiedTime(file);
            return LocalDateTime.ofInstant(time.toInstant(), java.time.ZoneId.systemDefault());
        } catch (IOException e) {
            return LocalDateTime.now();
        }
    }

    private int asInt(Object value, String field) {
        if (!(value instanceof Number)) {
            throw new IllegalArgumentException(field + " 必须是整数");
        }
        double d = ((Number) value).doubleValue();
        if (Double.isNaN(d) || Double.isInfinite(d) || d != Math.rint(d)
                || d < Integer.MIN_VALUE || d > Integer.MAX_VALUE) {
            throw new IllegalArgumentException(field + " 必须是整数");
        }
        return (int) d;
    }

    // ==================== 序列化 ====================

    private byte[] serialize(List<Task> tasks) {
        List<Object> array = new ArrayList<Object>();
        for (Task task : tasks) {
            array.add(toMap(task));
        }
        Map<String, Object> root = new LinkedHashMap<String, Object>();
        root.put("version", Integer.valueOf(CURRENT_VERSION));
        root.put("tasks", array);
        return JsonUtil.write(root).getBytes(StandardCharsets.UTF_8);
    }

    private Map<String, Object> toMap(Task task) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("id", Integer.valueOf(task.getId()));
        m.put("title", task.getTitle());
        m.put("note", task.getNote());
        m.put("priority", task.getPriority().name());
        m.put("category", task.getCategory());
        m.put("dueAt", task.getDueAt() == null ? "" : task.getDueAt().toString());
        m.put("completed", Boolean.valueOf(task.isCompleted()));
        m.put("createdAt", task.getCreatedAt().toString());
        m.put("completedAt", task.getCompletedAt() == null ? "" : task.getCompletedAt().toString());
        List<Object> subtaskArray = new ArrayList<Object>();
        for (Subtask subtask : task.getSubtasks()) {
            Map<String, Object> sm = new LinkedHashMap<String, Object>();
            sm.put("title", subtask.getTitle());
            sm.put("completed", Boolean.valueOf(subtask.isCompleted()));
            subtaskArray.add(sm);
        }
        m.put("subtasks", subtaskArray);
        m.put("tags", new ArrayList<String>(task.getTags()));
        m.put("recurrence", task.getRecurrence().name());
        m.put("recurrenceInterval", Integer.valueOf(task.getRecurrenceInterval()));
        m.put("recurrenceWeekdays",
                new ArrayList<Integer>(task.getRecurrenceWeekdays()));
        m.put("recurrenceUntil", task.getRecurrenceUntil() == null ? ""
                : task.getRecurrenceUntil().toString());
        m.put("estimatedMinutes", Integer.valueOf(task.getEstimatedMinutes()));
        m.put("remindBeforeMinutes", Integer.valueOf(task.getRemindBeforeMinutes()));
        m.put("deleted", Boolean.valueOf(task.isDeleted()));
        m.put("deletedAt", task.getDeletedAt() == null ? "" : task.getDeletedAt().toString());
        m.put("recurrenceParentId", Integer.valueOf(task.getRecurrenceParentId()));
        return m;
    }

    // ==================== 备份与原子写入 ====================

    private void backupBeforeMigration(byte[] originalBytes, int fromVersion)
            throws IOException {
        Files.createDirectories(backupDir);
        String stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS")
                .format(LocalDateTime.now());
        Path backup = backupDir.resolve(
                "pre-migration-v" + fromVersion + "-" + stamp + ".json");
        int suffix = 1;
        while (Files.exists(backup)) {
            backup = backupDir.resolve("pre-migration-v" + fromVersion + "-"
                    + stamp + "-" + suffix + ".json");
            suffix++;
        }
        atomicWrite(backup, originalBytes);
    }

    private void backupDailyIfNeeded(byte[] previousBytes) throws IOException {
        Files.createDirectories(backupDir);
        Path backup = backupDir.resolve("daily-tasks-" + LocalDate.now(clock) + ".json");
        if (Files.exists(backup)) {
            return;
        }
        atomicWrite(backup, previousBytes);
    }

    /**
     * 先写同目录临时文件并 fsync，再原子替换目标。临时文件无论成功失败都会清理。
     */
    void atomicWrite(Path target, byte[] bytes) throws IOException {
        Path parent = target.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path temp = target.resolveSibling(target.getFileName().toString()
                + ".tmp-" + UUID.randomUUID());
        try {
            FileChannel channel = FileChannel.open(temp, StandardOpenOption.CREATE_NEW,
                    StandardOpenOption.WRITE);
            try {
                ByteBuffer buffer = ByteBuffer.wrap(bytes);
                while (buffer.hasRemaining()) {
                    channel.write(buffer);
                }
                channel.force(true);
            } finally {
                channel.close();
            }
            try {
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
