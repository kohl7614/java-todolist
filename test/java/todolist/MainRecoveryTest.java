package todolist;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import todolist.exception.TaskStorageException;
import todolist.model.Task;
import todolist.service.TaskService;
import todolist.storage.BackupEntry;
import todolist.storage.BackupService;
import todolist.storage.JsonTaskRepository;

class MainRecoveryTest {

    @TempDir
    Path tempDir;

    @Test
    void confirmationRestoresTheLatestValidBackupAndReturnsARunningService()
            throws Exception {
        JsonTaskRepository repo = seededRepository();
        byte[] corrupt = "{broken".getBytes(StandardCharsets.UTF_8);
        Files.write(repo.getFile(), corrupt);
        TestPrompt prompt = new TestPrompt(true);

        TaskService service = Main.recoverFromBackup(repo,
                new TaskStorageException("模拟损坏"), prompt);

        assertNotNull(service);
        try {
            assertEquals(1, prompt.confirmCalls);
            assertNotNull(prompt.confirmedBackup);
            assertEquals(1, prompt.confirmedBackup.getTaskCount());
            assertEquals(1, prompt.restoredCount);
            assertEquals(1, service.getAllTasks().size());
            assertEquals("恢复目标", service.getAllTasks().get(0).getTitle());
            assertEquals(1, repo.load().size());
            assertFalse(Arrays.equals(corrupt, Files.readAllBytes(repo.getFile())));
            boolean hasPreRestore = false;
            for (BackupEntry entry : new BackupService(repo).listBackups()) {
                if (entry.getKind() == BackupEntry.Kind.PRE_RESTORE) {
                    hasPreRestore = true;
                    assertFalse(entry.isValid());
                    assertTrue(Arrays.equals(corrupt,
                            Files.readAllBytes(entry.getPath())));
                }
            }
            assertTrue(hasPreRestore);
        } finally {
            service.shutdown();
        }
    }

    @Test
    void decliningConfirmationReturnsNullAndLeavesTheCorruptFileUntouched()
            throws Exception {
        JsonTaskRepository repo = seededRepository();
        byte[] corrupt = "{broken".getBytes(StandardCharsets.UTF_8);
        Files.write(repo.getFile(), corrupt);
        TestPrompt prompt = new TestPrompt(false);
        int backupsBefore = new BackupService(repo).listBackups().size();

        TaskService service = Main.recoverFromBackup(repo,
                new TaskStorageException("模拟损坏"), prompt);

        assertNull(service);
        assertEquals(1, prompt.confirmCalls);
        assertEquals(0, prompt.restoredCount);
        assertTrue(Arrays.equals(corrupt, Files.readAllBytes(repo.getFile())));
        assertEquals(backupsBefore, new BackupService(repo).listBackups().size());
    }

    @Test
    void noValidBackupReturnsNullWithoutAsking() throws Exception {
        JsonTaskRepository repo = new JsonTaskRepository(
                tempDir.resolve("empty-tasks.json"));
        Files.write(repo.getFile(), "{broken".getBytes(StandardCharsets.UTF_8));
        TestPrompt prompt = new TestPrompt(true);

        TaskService service = Main.recoverFromBackup(repo,
                new TaskStorageException("模拟损坏"), prompt);

        assertNull(service);
        assertEquals(0, prompt.confirmCalls);
    }

    @Test
    void failedRestoreIsReportedAndLeavesTheCorruptMainFileUntouched()
            throws Exception {
        JsonTaskRepository repo = seededRepository();
        byte[] corrupt = "{broken".getBytes(StandardCharsets.UTF_8);
        Files.write(repo.getFile(), corrupt);
        TestPrompt prompt = new TestPrompt(true);
        prompt.deleteBackupOnConfirm = true;

        TaskService service = Main.recoverFromBackup(repo,
                new TaskStorageException("模拟损坏"), prompt);

        assertNull(service);
        assertEquals(1, prompt.confirmCalls);
        assertEquals(1, prompt.restoreFailedCount);
        assertEquals(0, prompt.restoredCount);
        assertTrue(Arrays.equals(corrupt, Files.readAllBytes(repo.getFile())));
    }

    @Test
    void restoreSucceedsButReloadFailsFallsBackWithoutOverwritingTheRestoredFile()
            throws Exception {
        FlakyJsonRepository repo = seededFlakyRepository();
        Files.write(repo.getFile(), "{broken".getBytes(StandardCharsets.UTF_8));
        repo.failLoad = true;
        TestPrompt prompt = new TestPrompt(true);

        TaskService service = Main.recoverFromBackup(repo,
                new TaskStorageException("模拟损坏"), prompt);

        assertNotNull(service);
        try {
            assertNull(service.getBackupService());
            assertEquals(0, prompt.restoredCount);
            assertEquals(1, prompt.loadAfterRestoreFailureCount);
            repo.failLoad = false;
            List<Task> restored = repo.load();
            assertEquals(1, restored.size());
            assertEquals("恢复目标", restored.get(0).getTitle());
        } finally {
            service.shutdown();
        }
    }

    private JsonTaskRepository seededRepository() throws Exception {
        JsonTaskRepository repo = new JsonTaskRepository(
                tempDir.resolve("tasks.json"), tempDir.resolve("backups"));
        seed(repo);
        return repo;
    }

    private FlakyJsonRepository seededFlakyRepository() throws Exception {
        FlakyJsonRepository repo = new FlakyJsonRepository(
                tempDir.resolve("flaky-tasks.json"), tempDir.resolve("flaky-backups"));
        seed(repo);
        return repo;
    }

    private static void seed(JsonTaskRepository repo) throws Exception {
        repo.save(Arrays.asList(task(1, "恢复目标")));
        repo.save(Arrays.asList(task(1, "恢复目标"), task(2, "后来任务")));
    }

    private static Task task(int id, String title) {
        return new Task.Builder(id).title(title)
                .createdAt(LocalDateTime.of(2026, 12, 1, 8, 0)).build();
    }

    private static final class TestPrompt implements Main.RecoveryPrompt {
        boolean answer;
        boolean deleteBackupOnConfirm;
        int confirmCalls;
        int restoredCount;
        int restoreFailedCount;
        int loadAfterRestoreFailureCount;
        BackupEntry confirmedBackup;

        TestPrompt(boolean answer) {
            this.answer = answer;
        }

        @Override
        public boolean confirmRestore(BackupEntry backup, String originalError) {
            confirmCalls++;
            confirmedBackup = backup;
            if (answer && deleteBackupOnConfirm) {
                try {
                    Files.deleteIfExists(backup.getPath());
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }
            return answer;
        }

        @Override
        public void showRestored(int count) {
            restoredCount++;
        }

        @Override
        public void showRestoreFailed(String message) {
            restoreFailedCount++;
        }

        @Override
        public void showLoadAfterRestoreFailed(String message) {
            loadAfterRestoreFailureCount++;
        }
    }

    private static final class FlakyJsonRepository extends JsonTaskRepository {
        volatile boolean failLoad;

        FlakyJsonRepository(Path file, Path backupDir) {
            super(file, backupDir);
        }

        @Override
        public List<Task> load() throws TaskStorageException {
            if (failLoad) {
                throw new TaskStorageException("模拟恢复后的重载失败");
            }
            return super.load();
        }
    }
}
