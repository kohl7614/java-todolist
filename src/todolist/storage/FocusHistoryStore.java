package todolist.storage;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import todolist.model.FocusSession;

/**
 * 专注完成记录的独立 JSON v1 存储（~/.easytodo/focus-history.json）。
 * 文件缺失、损坏或不可写时退化为空/内存状态，不影响计时和任务操作。
 */
public final class FocusHistoryStore {

    private static final int VERSION = 1;

    private final Path file;
    private final List<FocusSession> sessions = new ArrayList<FocusSession>();

    private FocusHistoryStore(Path file) {
        this.file = file;
    }

    public static FocusHistoryStore inMemory() {
        return new FocusHistoryStore(null);
    }

    public static FocusHistoryStore open(Path file) {
        FocusHistoryStore store = new FocusHistoryStore(file);
        store.loadQuietly();
        return store;
    }

    public List<FocusSession> getAll() {
        return Collections.unmodifiableList(new ArrayList<FocusSession>(sessions));
    }

    public void append(FocusSession session) {
        if (session == null) {
            return;
        }
        sessions.add(session);
        saveQuietly();
    }

    private void loadQuietly() {
        if (file == null || !Files.exists(file)) {
            return;
        }
        try {
            Object parsed = JsonUtil.parse(
                    new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
            if (!(parsed instanceof Map)) {
                return;
            }
            Map<?, ?> root = (Map<?, ?>) parsed;
            if (!(root.get("version") instanceof Number)
                    || ((Number) root.get("version")).intValue() != VERSION) {
                return;
            }
            Object rawSessions = root.get("sessions");
            if (!(rawSessions instanceof List)) {
                return;
            }
            List<FocusSession> loaded = new ArrayList<FocusSession>();
            for (Object item : (List<?>) rawSessions) {
                if (!(item instanceof Map)) {
                    return;
                }
                Map<?, ?> m = (Map<?, ?>) item;
                Object title = m.get("taskTitle");
                Object started = m.get("startedAt");
                Object completed = m.get("completedAt");
                if (!(title instanceof String) || !(started instanceof String)
                        || !(completed instanceof String)) {
                    return;
                }
                loaded.add(new FocusSession(asInt(m.get("taskId"), 0), (String) title,
                        asInt(m.get("plannedSeconds"), 0),
                        asInt(m.get("focusedSeconds"), 0),
                        LocalDateTime.parse((String) started),
                        LocalDateTime.parse((String) completed)));
            }
            sessions.clear();
            sessions.addAll(loaded);
        } catch (IOException ignored) {
            sessions.clear();
        } catch (RuntimeException ignored) {
            sessions.clear();
        }
    }

    private static int asInt(Object value, int fallback) {
        if (!(value instanceof Number)) {
            return fallback;
        }
        return ((Number) value).intValue();
    }

    private void saveQuietly() {
        if (file == null) {
            return;
        }
        Path temp = null;
        try {
            Path absolute = file.toAbsolutePath();
            Path parent = absolute.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            List<Object> rawSessions = new ArrayList<Object>();
            for (FocusSession session : sessions) {
                Map<String, Object> m = new LinkedHashMap<String, Object>();
                m.put("taskId", Integer.valueOf(session.getTaskId()));
                m.put("taskTitle", session.getTaskTitle());
                m.put("plannedSeconds", Integer.valueOf(session.getPlannedSeconds()));
                m.put("focusedSeconds", Integer.valueOf(session.getFocusedSeconds()));
                m.put("startedAt", session.getStartedAt() == null ? ""
                        : session.getStartedAt().toString());
                m.put("completedAt", session.getCompletedAt() == null ? ""
                        : session.getCompletedAt().toString());
                rawSessions.add(m);
            }
            Map<String, Object> root = new LinkedHashMap<String, Object>();
            root.put("version", Integer.valueOf(VERSION));
            root.put("sessions", rawSessions);
            byte[] bytes = JsonUtil.write(root).getBytes(StandardCharsets.UTF_8);
            temp = absolute.resolveSibling(absolute.getFileName().toString()
                    + ".tmp-" + UUID.randomUUID());
            Files.write(temp, bytes);
            try {
                Files.move(temp, absolute, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, absolute, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ignored) {
            // 历史写入失败不回滚内存中的本次记录，也不影响专注计时。
        } finally {
            if (temp != null) {
                try {
                    Files.deleteIfExists(temp);
                } catch (IOException ignored) {
                    // best effort
                }
            }
        }
    }
}
