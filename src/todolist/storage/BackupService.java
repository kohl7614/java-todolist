package todolist.storage;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import todolist.exception.TaskStorageException;
import todolist.model.Task;

/**
 * 在 JsonTaskRepository 的文件存储之上提供可看见、可校验、可恢复的备份目录。
 */
public class BackupService {

    private final JsonTaskRepository repository;

    public BackupService(JsonTaskRepository repository) {
        if (repository == null) {
            throw new IllegalArgumentException("repository 不能为空");
        }
        this.repository = repository;
    }

    public Path getDataFile() {
        return repository.getFile();
    }

    public Path getBackupDir() {
        return repository.getBackupDir();
    }

    /**
     * 列出备份目录中的 *.json（不含当前主数据文件），并对每份做只读校验。
     * 无效文件仍保留在结果里，error 给出原因。
     */
    public List<BackupEntry> listBackups() throws TaskStorageException {
        Path dir = repository.getBackupDir();
        List<BackupEntry> result = new ArrayList<BackupEntry>();
        if (!Files.exists(dir)) {
            return result;
        }
        DirectoryStream<Path> stream = null;
        try {
            stream = Files.newDirectoryStream(dir, "*.json");
            Path current = repository.getFile().toAbsolutePath().normalize();
            for (Path path : stream) {
                if (!Files.isRegularFile(path)
                        || path.toAbsolutePath().normalize().equals(current)) {
                    continue;
                }
                String name = path.getFileName().toString();
                BackupEntry.Kind kind = kindOf(name);
                LocalDateTime time;
                long size;
                try {
                    FileTime modified = Files.getLastModifiedTime(path);
                    time = LocalDateTime.ofInstant(modified.toInstant(),
                            ZoneId.systemDefault());
                    size = Files.size(path);
                } catch (IOException | SecurityException e) {
                    result.add(new BackupEntry(path, kind,
                            LocalDateTime.of(1970, 1, 1, 0, 0), 0L, 0, false,
                            "无法读取备份文件信息：" + e.getMessage()));
                    continue;
                }
                int taskCount = 0;
                boolean valid = true;
                String error = "";
                try {
                    List<Task> tasks = JsonTaskRepository.previewFile(path);
                    taskCount = tasks.size();
                } catch (TaskStorageException e) {
                    valid = false;
                    error = e.getMessage();
                }
                result.add(new BackupEntry(path, kind, time, size, taskCount, valid, error));
            }
        } catch (IOException e) {
            throw new TaskStorageException("读取备份目录失败：" + dir, e);
        } finally {
            if (stream != null) {
                try {
                    stream.close();
                } catch (IOException ignored) {
                    // 读取结果的异常优先
                }
            }
        }
        Collections.sort(result, new Comparator<BackupEntry>() {
            @Override
            public int compare(BackupEntry a, BackupEntry b) {
                int byTime = b.getModifiedAt().compareTo(a.getModifiedAt());
                if (byTime != 0) {
                    return byTime;
                }
                return a.getFileName().compareTo(b.getFileName());
            }
        });
        return result;
    }

    /** 按“修改时间新到旧”返回第一个通过只读校验的备份，没有则 null。 */
    public BackupEntry latestValidBackup() throws TaskStorageException {
        for (BackupEntry entry : listBackups()) {
            if (entry.isValid()) {
                return entry;
            }
        }
        return null;
    }

    public Path createManualBackup() throws TaskStorageException {
        return repository.createSnapshot("manual-tasks");
    }

    /**
     * 只恢复有效备份；写回前先把当前数据文件原样保存为 pre-restore 快照。
     */
    public int restore(BackupEntry entry) throws TaskStorageException {
        if (entry == null) {
            throw new TaskStorageException("请先选择一个备份。");
        }
        if (!entry.isValid()) {
            throw new TaskStorageException("不能恢复无效备份：" + entry.getError());
        }
        List<Task> tasks = JsonTaskRepository.previewFile(entry.getPath());
        if (Files.exists(repository.getFile())) {
            repository.createSnapshot("pre-restore");
        }
        repository.overwriteWith(tasks);
        return tasks.size();
    }

    /**
     * 只读导入 v1/v2/v3 JSON 并全量替换；写入前自动生成 pre-import 快照。
     */
    public int importData(Path source) throws TaskStorageException {
        if (source == null || !Files.isRegularFile(source)) {
            throw new TaskStorageException("要导入的文件不存在：" + source);
        }
        List<Task> tasks = JsonTaskRepository.previewFile(source);
        if (Files.exists(repository.getFile())) {
            repository.createSnapshot("pre-import");
        }
        repository.overwriteWith(tasks);
        return tasks.size();
    }

    /**
     * 当前数据文件的原子副本。调用方应先 flush 待保存队列。
     */
    public void exportData(Path destination) throws TaskStorageException {
        if (destination == null) {
            throw new TaskStorageException("请选择导出位置。");
        }
        Path current = repository.getFile().toAbsolutePath().normalize();
        Path target = destination.toAbsolutePath().normalize();
        if (current.equals(target)) {
            throw new TaskStorageException("导出位置不能是当前数据文件本身。");
        }
        if (!Files.exists(repository.getFile())) {
            throw new TaskStorageException("当前还没有可导出的数据文件：" + repository.getFile());
        }
        try {
            repository.atomicWrite(destination, Files.readAllBytes(repository.getFile()));
        } catch (IOException e) {
            throw new TaskStorageException("导出数据失败：" + destination, e);
        }
    }

    private static BackupEntry.Kind kindOf(String name) {
        if (name.startsWith("daily-tasks-")) {
            return BackupEntry.Kind.DAILY;
        }
        if (name.matches("pre-migration-v\\d+-.*")) {
            return BackupEntry.Kind.PRE_MIGRATION;
        }
        if (name.startsWith("manual-tasks-")) {
            return BackupEntry.Kind.MANUAL;
        }
        if (name.startsWith("pre-restore-")) {
            return BackupEntry.Kind.PRE_RESTORE;
        }
        if (name.startsWith("pre-import-")) {
            return BackupEntry.Kind.PRE_IMPORT;
        }
        return BackupEntry.Kind.OTHER;
    }
}
