package todolist.storage;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import todolist.exception.TaskStorageException;
import todolist.model.Priority;
import todolist.model.Task;

/**
 * 基于 JSON 文件的任务仓库实现。
 * <p>数据以 UTF-8 编码保存为一个 JSON 文件，结构形如：
 * {@code {"tasks":[{"id":1,"title":"..."}, ...]}}。
 * 读写时先把 Task 与 Map 互转（由本类负责字段映射），
 * 再交给 {@link JsonUtil} 完成文本层面的解析与生成。</p>
 */
public class JsonTaskRepository implements TaskRepository {

    /** 数据文件的保存路径 */
    private final Path file;

    /** 使用默认路径（用户主目录/.easytodo/tasks.json）创建仓库。 */
    public JsonTaskRepository() {
        this(Paths.get(System.getProperty("user.home"), ".easytodo", "tasks.json"));
    }

    /** 使用指定路径创建仓库（便于测试与演示时切换数据文件）。 */
    public JsonTaskRepository(Path file) {
        this.file = file;
    }

    @Override
    public List<Task> load() throws TaskStorageException {
        if (!Files.exists(file)) {
            return new ArrayList<Task>();   // 首次运行：数据文件尚未创建
        }
        try {
            String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
            Object root = text.trim().isEmpty() ? null : JsonUtil.parse(text);
            List<Task> result = new ArrayList<Task>();
            if (root instanceof Map) {
                Object arr = ((Map<?, ?>) root).get("tasks");
                if (arr instanceof List) {
                    for (Object item : (List<?>) arr) {
                        if (item instanceof Map) {
                            Task t = fromMap((Map<?, ?>) item);
                            if (t != null) {
                                result.add(t);
                            }
                        }
                    }
                }
            }
            return result;
        } catch (IOException e) {
            throw new TaskStorageException("读取数据文件失败：" + file, e);
        } catch (RuntimeException e) {
            throw new TaskStorageException("数据文件格式损坏（JSON 解析失败）：" + file, e);
        }
    }

    @Override
    public void save(List<Task> tasks) throws TaskStorageException {
        try {
            // 先确保父目录存在，再整体覆盖写入
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            List<Object> array = new ArrayList<Object>();
            for (Task t : tasks) {
                array.add(toMap(t));
            }
            Map<String, Object> root = new LinkedHashMap<String, Object>();
            root.put("tasks", array);
            byte[] bytes = JsonUtil.write(root).getBytes(StandardCharsets.UTF_8);
            Files.write(file, bytes);
        } catch (IOException e) {
            throw new TaskStorageException("保存数据文件失败：" + file, e);
        }
    }

    // ==================== Task 与 Map 的互转（字段映射） ====================

    private Map<String, Object> toMap(Task t) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("id", t.getId());
        m.put("title", t.getTitle());
        m.put("note", t.getNote());
        m.put("priority", t.getPriority().name());
        m.put("category", t.getCategory());
        m.put("dueDate", t.dueDateText());
        m.put("completed", t.isCompleted());
        m.put("createdAt", t.getCreatedAt().toString());
        return m;
    }

    private Task fromMap(Map<?, ?> m) {
        try {
            int id = (int) asNumber(m.get("id"));
            String title = String.valueOf(m.get("title"));
            String note = m.get("note") == null ? "" : String.valueOf(m.get("note"));
            Priority priority = parsePriority(String.valueOf(m.get("priority")));
            String category = m.get("category") == null ? "其他" : String.valueOf(m.get("category"));
            LocalDate due = parseDate(m.get("dueDate"));
            boolean completed = Boolean.TRUE.equals(m.get("completed"));
            LocalDateTime created = parseDateTime(m.get("createdAt"));
            return new Task(id, title, note, priority, category, due, completed, created);
        } catch (RuntimeException e) {
            // 单条记录损坏时跳过该条而不是让整个文件报废，提高容错性
            return null;
        }
    }

    /** 把 JSON 中的数字（解析后是 Double）转成 int。 */
    private int asNumber(Object value) {
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        throw new IllegalArgumentException("缺少数字字段");
    }

    private Priority parsePriority(String name) {
        try {
            return Priority.valueOf(name);
        } catch (RuntimeException e) {
            return Priority.MEDIUM;   // 枚举值不认识时给默认值
        }
    }

    private LocalDate parseDate(Object value) {
        if (value == null || String.valueOf(value).isEmpty()) {
            return null;
        }
        return LocalDate.parse(String.valueOf(value));
    }

    private LocalDateTime parseDateTime(Object value) {
        if (value == null || String.valueOf(value).isEmpty()) {
            return LocalDateTime.now();
        }
        return LocalDateTime.parse(String.valueOf(value));
    }
}
