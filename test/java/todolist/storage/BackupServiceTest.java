package todolist.storage;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import todolist.model.Task;
import todolist.exception.TaskStorageException;

class BackupServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void catalogRecognizesEveryKindAndKeepsInvalidEntries() throws Exception {
        Path file = tempDir.resolve("tasks.json");
        Path backups = tempDir.resolve("backups");
        JsonTaskRepository repo = repo(file, backups);
        repo.save(Arrays.asList(task(1, "一")));
        repo.save(Arrays.asList(task(1, "一"), task(2, "二")));
        repo.createSnapshot("manual-tasks");
        repo.createSnapshot("pre-restore");
        repo.createSnapshot("pre-import");
        Files.createDirectories(backups);
        Files.write(backups.resolve("pre-migration-v1-test.json"),
                v1Json().getBytes(StandardCharsets.UTF_8));
        Files.write(backups.resolve("pre-migration-v2-test.json"),
                v2Json().getBytes(StandardCharsets.UTF_8));
        Files.write(backups.resolve("custom.json"), Files.readAllBytes(file));
        Files.write(backups.resolve("broken.json"), "{bad".getBytes(StandardCharsets.UTF_8));

        BackupService backupsService = new BackupService(repo);
        List<BackupEntry> entries = backupsService.listBackups();
        assertTrue(containsKind(entries, BackupEntry.Kind.DAILY));
        assertTrue(containsKind(entries, BackupEntry.Kind.MANUAL));
        assertTrue(containsKind(entries, BackupEntry.Kind.PRE_RESTORE));
        assertTrue(containsKind(entries, BackupEntry.Kind.PRE_IMPORT));
        assertTrue(containsKind(entries, BackupEntry.Kind.PRE_MIGRATION));
        assertTrue(containsKind(entries, BackupEntry.Kind.OTHER));
        BackupEntry invalid = byName(entries, "broken.json");
        assertNotNull(invalid);
        assertFalse(invalid.isValid());
        assertNotNull(invalid.getError());
        assertEquals(0, invalid.getTaskCount());
        assertNotNull(byName(entries, "pre-migration-v1-test.json"));
        assertTrue(byName(entries, "pre-migration-v1-test.json").isValid());
        assertEquals(2, byName(entries, "pre-migration-v1-test.json").getTaskCount());
        BackupEntry v2Backup = byName(entries, "pre-migration-v2-test.json");
        assertNotNull(v2Backup);
        assertEquals(BackupEntry.Kind.PRE_MIGRATION, v2Backup.getKind());
        assertTrue(v2Backup.isValid());
        assertEquals(1, v2Backup.getTaskCount());
        assertEquals(2, byName(entries, "custom.json").getTaskCount());
        assertFalse(entries.contains(null));
        assertTrue(entries.get(0).getModifiedAt().compareTo(
                entries.get(entries.size() - 1).getModifiedAt()) >= 0);
    }

    @Test
    void listBackupsDoesNotRewriteSourcesAndMissingDirectoryIsEmpty() throws Exception {
        Path file = tempDir.resolve("tasks.json");
        Path backups = tempDir.resolve("backups");
        JsonTaskRepository repo = repo(file, backups);
        BackupService service = new BackupService(repo);
        assertTrue(service.listBackups().isEmpty());
        Path v1 = backups.resolve("pre-migration-v1-old.json");
        Files.createDirectories(backups);
        byte[] bytes = v1Json().getBytes(StandardCharsets.UTF_8);
        Files.write(v1, bytes);

        List<BackupEntry> entries = service.listBackups();
        assertEquals(1, entries.size());
        assertTrue(entries.get(0).isValid());
        assertArrayEquals(bytes, Files.readAllBytes(v1));
        assertFalse(Files.exists(file));
    }

    @Test
    void restoreRecoversOldStateAndKeepsPreRestoreSnapshot() throws Exception {
        Path file = tempDir.resolve("tasks.json");
        Path backups = tempDir.resolve("backups");
        JsonTaskRepository repo = repo(file, backups);
        repo.save(Arrays.asList(task(1, "第一版")));
        repo.save(Arrays.asList(task(1, "现在"), task(2, "现在二")));
        byte[] currentBytes = Files.readAllBytes(file);
        BackupService service = new BackupService(repo);
        BackupEntry daily = null;
        for (BackupEntry e : service.listBackups()) {
            if (e.getKind() == BackupEntry.Kind.DAILY) {
                daily = e;
            }
        }
        assertNotNull(daily);
        assertEquals(1, daily.getTaskCount());

        int restoredCount = service.restore(daily);
        assertEquals(1, restoredCount);
        List<Task> after = repo.load();
        assertEquals(1, after.size());
        assertEquals("第一版", after.get(0).getTitle());
        BackupEntry preRestore = null;
        for (BackupEntry e : service.listBackups()) {
            if (e.getKind() == BackupEntry.Kind.PRE_RESTORE) {
                preRestore = e;
            }
        }
        assertNotNull(preRestore);
        assertArrayEquals(currentBytes, Files.readAllBytes(preRestore.getPath()));
        assertEquals(2, preRestore.getTaskCount());
        assertTrue(preRestore.isValid());
    }

    @Test
    void invalidBackupIsRejectedWithoutTouchingTheMainFile() throws Exception {
        Path file = tempDir.resolve("tasks.json");
        Path backups = tempDir.resolve("backups");
        JsonTaskRepository repo = repo(file, backups);
        repo.save(Arrays.asList(task(1, "主文件")));
        Files.createDirectories(backups);
        Files.write(backups.resolve("broken.json"), "{bad".getBytes(StandardCharsets.UTF_8));
        BackupService service = new BackupService(repo);
        BackupEntry broken = byName(service.listBackups(), "broken.json");
        assertNotNull(broken);
        byte[] before = Files.readAllBytes(file);

        assertThrows(TaskStorageException.class, new org.junit.jupiter.api.function.Executable() {
            @Override
            public void execute() throws Throwable {
                service.restore(broken);
            }
        });
        assertArrayEquals(before, Files.readAllBytes(file));
        assertFalse(containsKind(service.listBackups(), BackupEntry.Kind.PRE_RESTORE));
    }

    @Test
    void restoreStillWorksWhenTheMainFileIsCorruptAndSnapshotsItsRawBytes()
            throws Exception {
        Path file = tempDir.resolve("tasks.json");
        Path backups = tempDir.resolve("backups");
        JsonTaskRepository repo = repo(file, backups);
        repo.save(Arrays.asList(task(1, "第一版")));
        repo.save(Arrays.asList(task(1, "现在"), task(2, "现在二")));
        BackupService service = new BackupService(repo);
        BackupEntry daily = null;
        for (BackupEntry entry : service.listBackups()) {
            if (entry.getKind() == BackupEntry.Kind.DAILY) {
                daily = entry;
            }
        }
        assertNotNull(daily);
        byte[] corrupt = "{broken-main".getBytes(StandardCharsets.UTF_8);
        Files.write(file, corrupt);

        int restored = service.restore(daily);

        assertEquals(1, restored);
        assertEquals("第一版", repo.load().get(0).getTitle());
        BackupEntry preRestore = null;
        for (BackupEntry entry : service.listBackups()) {
            if (entry.getKind() == BackupEntry.Kind.PRE_RESTORE) {
                preRestore = entry;
            }
        }
        assertNotNull(preRestore);
        assertFalse(preRestore.isValid());
        assertEquals(0, preRestore.getTaskCount());
        assertArrayEquals(corrupt, Files.readAllBytes(preRestore.getPath()));
    }

    @Test
    void importV1LeavesSourceUntouchedAndSnapshotsCurrentState() throws Exception {
        Path file = tempDir.resolve("tasks.json");
        Path backups = tempDir.resolve("backups");
        Path source = tempDir.resolve("old.json");
        JsonTaskRepository repo = repo(file, backups);
        repo.save(Arrays.asList(task(1, "当前任务")));
        byte[] v1Bytes = v1Json().getBytes(StandardCharsets.UTF_8);
        Files.write(source, v1Bytes);
        BackupService service = new BackupService(repo);

        int imported = service.importData(source);
        assertEquals(2, imported);
        List<Task> loaded = repo.load();
        assertEquals(2, loaded.size());
        assertEquals("旧版一", loaded.get(0).getTitle());
        assertArrayEquals(v1Bytes, Files.readAllBytes(source));
        BackupEntry preImport = null;
        for (BackupEntry e : service.listBackups()) {
            if (e.getKind() == BackupEntry.Kind.PRE_IMPORT) {
                preImport = e;
            }
        }
        assertNotNull(preImport);
        assertTrue(preImport.isValid());
        assertEquals(1, preImport.getTaskCount());
    }

    @Test
    void invalidImportDoesNotTouchMainFile() throws Exception {
        Path file = tempDir.resolve("tasks.json");
        Path backups = tempDir.resolve("backups");
        Path source = tempDir.resolve("bad-import.json");
        JsonTaskRepository repo = repo(file, backups);
        repo.save(Arrays.asList(task(1, "保持不动")));
        Files.write(source, "{bad".getBytes(StandardCharsets.UTF_8));
        byte[] before = Files.readAllBytes(file);
        assertThrows(TaskStorageException.class,
                () -> new BackupService(repo).importData(source));
        assertArrayEquals(before, Files.readAllBytes(file));
        assertFalse(containsKind(new BackupService(repo).listBackups(),
                BackupEntry.Kind.PRE_IMPORT));
    }

    @Test
    void exportRoundTripsAndSameDataPathIsRejected() throws Exception {
        Path file = tempDir.resolve("tasks.json");
        Path backups = tempDir.resolve("backups");
        Path exported = tempDir.resolve("export.json");
        JsonTaskRepository repo = repo(file, backups);
        repo.save(Arrays.asList(task(1, "导出任务")));
        BackupService service = new BackupService(repo);

        service.exportData(exported);
        assertTrue(Files.exists(exported));
        assertEquals("导出任务", repo.load().get(0).getTitle());

        repo.save(Arrays.asList(task(5, "另一份数据")));
        assertEquals(1, service.importData(exported));
        assertEquals("导出任务", repo.load().get(0).getTitle());
        assertThrows(TaskStorageException.class,
                () -> service.exportData(file));
    }

    @Test
    void manualBackupRequiresExistingDataAndAppearsInCatalog() throws Exception {
        Path file = tempDir.resolve("tasks.json");
        Path backups = tempDir.resolve("backups");
        JsonTaskRepository repo = repo(file, backups);
        BackupService service = new BackupService(repo);
        assertThrows(TaskStorageException.class, () -> service.createManualBackup());
        repo.save(Arrays.asList(task(1, "有数据")));
        Path manual = service.createManualBackup();
        assertTrue(manual.getFileName().toString().startsWith("manual-tasks-"));
        assertEquals(1, byName(service.listBackups(), manual.getFileName().toString()).getTaskCount());
    }

    @Test
    void latestValidBackupSkipsANewerInvalidEntry() throws Exception {
        Path file = tempDir.resolve("tasks.json");
        Path backups = tempDir.resolve("backups");
        JsonTaskRepository repo = repo(file, backups);
        repo.save(Arrays.asList(task(1, "有数据")));
        BackupService service = new BackupService(repo);
        Path valid = service.createManualBackup();
        Path invalid = backups.resolve("newer-broken.json");
        Files.write(invalid, "{bad".getBytes(StandardCharsets.UTF_8));
        Files.setLastModifiedTime(invalid, FileTime.fromMillis(
                System.currentTimeMillis() + 60000L));

        assertEquals(valid, service.latestValidBackup().getPath());
    }

    private JsonTaskRepository repo(Path file, Path backups) {
        ZoneId zone = ZoneId.systemDefault();
        Clock clock = Clock.fixed(LocalDateTime.of(2026, 12, 25, 12, 0)
                .atZone(zone).toInstant(), zone);
        return new JsonTaskRepository(file, backups, clock);
    }

    private static Task task(int id, String title) {
        return new Task.Builder(id).title(title).createdAt(LocalDateTime.of(2026, 12, 1, 8, 0)).build();
    }

    private static boolean containsKind(List<BackupEntry> entries, BackupEntry.Kind kind) {
        for (BackupEntry entry : entries) {
            if (entry.getKind() == kind) {
                return true;
            }
        }
        return false;
    }

    private static BackupEntry byName(List<BackupEntry> entries, String name) {
        for (BackupEntry entry : entries) {
            if (entry.getPath().getFileName().toString().equals(name)) {
                return entry;
            }
        }
        return null;
    }

    private static String v1Json() {
        return "{\"tasks\":["
                + "{\"id\":1,\"title\":\"旧版一\",\"priority\":\"HIGH\",\"category\":\"学习\","
                + "\"dueDate\":\"2026-12-26\",\"completed\":false,"
                + "\"createdAt\":\"2026-12-01T08:00:00\"},"
                + "{\"id\":2,\"title\":\"旧版二\",\"completed\":true,"
                + "\"createdAt\":\"2026-12-02T08:00:00\"}"
                + "]}";
    }

    private static String v2Json() {
        return "{\"version\":2,\"tasks\":["
                + "{\"id\":1,\"title\":\"v2 备份任务\",\"priority\":\"MEDIUM\","
                + "\"category\":\"学习\",\"dueAt\":\"\",\"completed\":false,"
                + "\"createdAt\":\"2026-12-01T08:00:00\",\"recurrence\":\"NONE\"}"
                + "]}";
    }
}
