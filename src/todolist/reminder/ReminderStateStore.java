package todolist.reminder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import todolist.storage.JsonUtil;

/**
 * 提醒去重/snooze 的小型持久化状态。文件缺失、损坏或不可写时退回内存状态，
 * 永远不让提醒存储问题影响任务操作和程序启动。
 */
public final class ReminderStateStore {

    private static final int VERSION = 1;

    private final Path file;
    private final Map<String, Entry> entries = new LinkedHashMap<String, Entry>();

    private ReminderStateStore(Path file) {
        this.file = file;
    }

    public static ReminderStateStore inMemory() {
        return new ReminderStateStore(null);
    }

    public static ReminderStateStore open(Path file) {
        ReminderStateStore store = new ReminderStateStore(file);
        store.loadQuietly();
        return store;
    }

    public boolean shouldNotify(String key, LocalDateTime now) {
        Entry entry = entries.get(key);
        if (entry == null) {
            return true;
        }
        if (entry.snoozeUntil != null) {
            return !now.isBefore(entry.snoozeUntil);
        }
        return !entry.notified;
    }

    public void markNotified(String key) {
        entries.put(key, new Entry(true, null));
        saveQuietly();
    }

    public void snooze(String key, LocalDateTime until) {
        Entry entry = entries.get(key);
        if (entry == null) {
            entry = new Entry(false, null);
            entries.put(key, entry);
        }
        entry.notified = false;
        entry.snoozeUntil = until;
        saveQuietly();
    }

    public int entryCount() {
        return entries.size();
    }

    // ==================== JSON 持久化 ====================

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
            Object version = root.get("version");
            if (!(version instanceof Number)
                    || ((Number) version).intValue() != VERSION) {
                return;
            }
            Object rawEntries = root.get("entries");
            if (!(rawEntries instanceof List)) {
                return;
            }
            Map<String, Entry> loaded = new LinkedHashMap<String, Entry>();
            for (Object item : (List<?>) rawEntries) {
                if (!(item instanceof Map)) {
                    return;
                }
                Map<?, ?> m = (Map<?, ?>) item;
                Object key = m.get("key");
                if (!(key instanceof String) || ((String) key).isEmpty()) {
                    return;
                }
                boolean notified = Boolean.TRUE.equals(m.get("notified"));
                Object rawSnooze = m.get("snoozeUntil");
                LocalDateTime snoozeUntil = null;
                if (rawSnooze instanceof String && !((String) rawSnooze).isEmpty()) {
                    try {
                        snoozeUntil = LocalDateTime.parse((String) rawSnooze);
                    } catch (DateTimeParseException e) {
                        return;
                    }
                }
                loaded.put((String) key, new Entry(notified, snoozeUntil));
            }
            entries.clear();
            entries.putAll(loaded);
        } catch (IOException ignored) {
            entries.clear();
        } catch (RuntimeException ignored) {
            entries.clear();
        }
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
            List<Object> rawEntries = new ArrayList<Object>();
            for (Map.Entry<String, Entry> item : entries.entrySet()) {
                Map<String, Object> m = new LinkedHashMap<String, Object>();
                m.put("key", item.getKey());
                m.put("notified", Boolean.valueOf(item.getValue().notified));
                m.put("snoozeUntil", item.getValue().snoozeUntil == null ? ""
                        : item.getValue().snoozeUntil.toString());
                rawEntries.add(m);
            }
            Map<String, Object> root = new LinkedHashMap<String, Object>();
            root.put("version", Integer.valueOf(VERSION));
            root.put("entries", rawEntries);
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
            // 内存中的状态仍然有效；文件权限问题不应影响任务操作。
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

    private static final class Entry {
        boolean notified;
        LocalDateTime snoozeUntil;

        Entry(boolean notified, LocalDateTime snoozeUntil) {
            this.notified = notified;
            this.snoozeUntil = snoozeUntil;
        }
    }
}
