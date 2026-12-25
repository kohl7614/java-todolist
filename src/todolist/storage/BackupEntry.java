package todolist.storage;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 备份目录中的一条可展示记录。无效文件也保留，error 说明原因。
 */
public final class BackupEntry {

    public enum Kind {
        DAILY("每日备份"),
        PRE_MIGRATION("迁移前备份"),
        MANUAL("手动备份"),
        PRE_RESTORE("恢复前快照"),
        PRE_IMPORT("导入前快照"),
        OTHER("其他文件");

        private final String label;

        Kind(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final Path path;
    private final Kind kind;
    private final LocalDateTime modifiedAt;
    private final long sizeBytes;
    private final int taskCount;
    private final boolean valid;
    private final String error;

    BackupEntry(Path path, Kind kind, LocalDateTime modifiedAt, long sizeBytes,
                int taskCount, boolean valid, String error) {
        this.path = path;
        this.kind = kind;
        this.modifiedAt = modifiedAt;
        this.sizeBytes = sizeBytes;
        this.taskCount = taskCount;
        this.valid = valid;
        this.error = error == null ? "" : error;
    }

    public Path getPath() {
        return path;
    }

    public Kind getKind() {
        return kind;
    }

    public LocalDateTime getModifiedAt() {
        return modifiedAt;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public int getTaskCount() {
        return taskCount;
    }

    public boolean isValid() {
        return valid;
    }

    public String getError() {
        return error;
    }

    public String getFileName() {
        return path.getFileName().toString();
    }

    /** 供列表和提示使用的一行中文描述。 */
    public String describe() {
        String size = sizeBytes < 1024 ? sizeBytes + " B"
                : String.format("%.1f KB", sizeBytes / 1024.0);
        String text = kind.getLabel() + " · " + modifiedAt.format(TIME_FORMAT)
                + " · " + taskCount + " 项 · " + size;
        if (!valid) {
            String reason = error.replace('\n', ' ').trim();
            if (reason.length() > 90) {
                reason = reason.substring(0, 87) + "...";
            }
            text += " · 无效" + (reason.isEmpty() ? "" : "：" + reason);
        }
        return text;
    }

    @Override
    public String toString() {
        return describe() + " · " + getFileName();
    }
}
