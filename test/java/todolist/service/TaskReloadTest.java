package todolist.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import todolist.exception.TaskValidationException;
import todolist.exception.TaskStorageException;
import todolist.model.Priority;
import todolist.model.Task;
import todolist.model.TaskDetails;
import todolist.storage.BackupEntry;
import todolist.storage.InMemoryTaskRepository;
import todolist.storage.JsonTaskRepository;
import todolist.storage.TaskRepository;

class TaskReloadTest {

    private static final ZoneId ZONE = ZoneId.systemDefault();
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 25, 12, 0);

    @Test
    void reloadReplacesStateClearsHistoryAndEmitsReloadWithoutEnqueueingSave() throws Exception {
        final MutableRepository repo = new MutableRepository();
        repo.stored.add(task(1, "原来"));
        final TaskService service = new TaskService(repo, fixedClock());
        try {
            service.addTask(details("临时新增"));
            service.flushPendingSaves();
            final int savesBeforeReload = repo.saveCount.get();
            final List<TaskChangeSet> events = new ArrayList<TaskChangeSet>();
            service.addChangeListener(new TaskChangeListener() {
                @Override
                public void onTasksChanged(TaskChangeSet changes) {
                    events.add(changes);
                }
            });
            repo.stored.clear();
            repo.stored.add(task(99, "外部恢复的任务"));

            service.reloadFromRepository();

            assertEquals(1, service.getAllTasks().size());
            assertEquals(99, service.getAllTasks().get(0).getId());
            assertEquals("外部恢复的任务", service.getAllTasks().get(0).getTitle());
            assertFalse(service.canUndo());
            assertFalse(service.canRedo());
            assertEquals(1, events.size());
            TaskChangeSet reload = events.get(0);
            assertEquals(TaskChangeSet.Origin.RELOAD, reload.getOrigin());
            assertTrue(reload.getChangeFor(99) != null);
            service.flushPendingSaves();
            assertEquals(savesBeforeReload, repo.saveCount.get(),
                    "reload must not enqueue another save");
        } finally {
            service.shutdown();
        }
    }

    @Test
    void flushPendingSavesWaitsForTheQueuedSaveToFinish() throws Exception {
        final BlockingRepository repo = new BlockingRepository();
        final TaskService service = new TaskService(repo, fixedClock());
        try {
            service.addTask(details("等它落盘"));
            assertTrue(repo.entered.await(3, TimeUnit.SECONDS));
            final AtomicBoolean flushed = new AtomicBoolean(false);
            Thread waiter = new Thread(new Runnable() {
                @Override
                public void run() {
                    service.flushPendingSaves();
                    flushed.set(true);
                }
            });
            waiter.start();
            Thread.sleep(120);
            assertFalse(flushed.get(), "flush must not return before the save completes");
            repo.release.countDown();
            waiter.join(3000);
            assertTrue(flushed.get());
            assertEquals(1, repo.load().size());
        } finally {
            repo.release.countDown();
            service.shutdown();
        }
    }

    @Test
    void onlyJsonRepositoryExposesABackupService(@TempDir Path tempDir) throws Exception {
        TaskService memory = new TaskService(new InMemoryTaskRepository(), fixedClock());
        try {
            assertNull(memory.getBackupService());
        } finally {
            memory.shutdown();
        }
        TaskService json = new TaskService(
                new JsonTaskRepository(tempDir.resolve("tasks.json")), fixedClock());
        try {
            assertNotNull(json.getBackupService());
        } finally {
            json.shutdown();
        }
    }

    @Test
    void unchangedReloadStillEmitsReloadAndClearsUndo() throws Exception {
        MutableRepository repo = new MutableRepository();
        repo.stored.add(task(1, "初始"));
        TaskService service = new TaskService(repo, fixedClock());
        try {
            service.addTask(details("新增"));
            service.flushPendingSaves();
            int savesBefore = repo.saveCount.get();
            final List<TaskChangeSet> events = new ArrayList<TaskChangeSet>();
            service.addChangeListener(new TaskChangeListener() {
                @Override
                public void onTasksChanged(TaskChangeSet changes) {
                    events.add(changes);
                }
            });

            service.reloadFromRepository();

            assertFalse(service.canUndo());
            assertEquals(1, events.size());
            assertEquals(TaskChangeSet.Origin.RELOAD, events.get(0).getOrigin());
            assertTrue(events.get(0).getChanges().isEmpty());
            service.flushPendingSaves();
            assertEquals(savesBefore, repo.saveCount.get());
        } finally {
            service.shutdown();
        }
    }

    @Test
    void reloadFailureBlocksSavingUntilASuccessfulReload() throws Exception {
        MutableRepository repo = new MutableRepository();
        repo.stored.add(task(1, "初始"));
        TaskService service = new TaskService(repo, fixedClock());
        try {
            service.addTask(details("已保存"));
            service.flushPendingSaves();
            int savesBefore = repo.saveCount.get();
            repo.failLoad = true;

            assertThrows(TaskStorageException.class, new org.junit.jupiter.api.function.Executable() {
                @Override
                public void execute() throws Throwable {
                    service.reloadFromRepository();
                }
            });
            assertFalse(service.canUndo());
            assertFalse(service.canRedo());
            assertThrows(TaskValidationException.class,
                    () -> service.addTask(details("重载失败时禁止写入")));
            service.flushPendingSaves();
            assertEquals(savesBefore, repo.saveCount.get(),
                    "stale memory must not be saved after a failed reload");

            repo.failLoad = false;
            service.reloadFromRepository();
            assertEquals(2, service.getAllTasks().size());
            service.addTask(details("恢复后可写"));
            service.flushPendingSaves();
            assertEquals(3, service.getAllTasks().size());
            assertEquals(3, repo.load().size());
        } finally {
            service.shutdown();
        }
    }

    @Test
    void restoreFromBackupFlushesFirstThenReloadsFromTheRestoredFile(
            @TempDir Path tempDir) throws Exception {
        Path file = tempDir.resolve("tasks.json");
        JsonTaskRepository repo = new JsonTaskRepository(
                file, tempDir.resolve("backups"), fixedClock());
        repo.save(Arrays.asList(task(1, "旧版任务")));
        repo.save(Arrays.asList(task(1, "旧版任务"), task(2, "稍后任务")));
        TaskService service = new TaskService(repo, fixedClock());
        try {
            BackupEntry daily = null;
            for (BackupEntry entry : service.getBackupService().listBackups()) {
                if (entry.getKind() == BackupEntry.Kind.DAILY && entry.isValid()) {
                    daily = entry;
                }
            }
            assertNotNull(daily);
            assertEquals(1, daily.getTaskCount());

            service.addTask(details("尚未落盘的最新修改"));
            int count = service.restoreFromBackup(daily);

            assertEquals(1, count);
            assertEquals(1, service.getAllTasks().size());
            assertEquals("旧版任务", service.getAllTasks().get(0).getTitle());
            assertFalse(service.canUndo());
            assertFalse(service.canRedo());
            service.flushPendingSaves();
            assertEquals(1, repo.load().size());
            boolean preRestoreWithPendingChange = false;
            for (BackupEntry entry : service.getBackupService().listBackups()) {
                if (entry.getKind() == BackupEntry.Kind.PRE_RESTORE && entry.isValid()
                        && entry.getTaskCount() == 3) {
                    preRestoreWithPendingChange = true;
                }
            }
            assertTrue(preRestoreWithPendingChange,
                    "flush must happen before restore takes its safety snapshot");
        } finally {
            service.shutdown();
        }
    }

    @Test
    void importFromFileReplacesStateAndCreatesPreImportSnapshot(@TempDir Path tempDir)
            throws Exception {
        Path sourceFile = tempDir.resolve("source.json");
        JsonTaskRepository sourceRepo = new JsonTaskRepository(
                sourceFile, tempDir.resolve("source-backups"), fixedClock());
        sourceRepo.save(Arrays.asList(task(7, "来源任务")));
        byte[] sourceBytes = java.nio.file.Files.readAllBytes(sourceFile);

        JsonTaskRepository targetRepo = new JsonTaskRepository(
                tempDir.resolve("tasks.json"), tempDir.resolve("target-backups"),
                fixedClock());
        targetRepo.save(Arrays.asList(task(1, "当前任务")));
        TaskService service = new TaskService(targetRepo, fixedClock());
        try {
            int count = service.importFromFile(sourceFile);

            assertEquals(1, count);
            assertEquals("来源任务", service.getAllTasks().get(0).getTitle());
            assertFalse(service.canUndo());
            service.flushPendingSaves();
            assertEquals(1, targetRepo.load().size());
            assertTrue(java.util.Arrays.equals(sourceBytes,
                    java.nio.file.Files.readAllBytes(sourceFile)),
                    "import must not change the source file");
            boolean hasPreImport = false;
            for (BackupEntry entry : service.getBackupService().listBackups()) {
                if (entry.getKind() == BackupEntry.Kind.PRE_IMPORT && entry.isValid()) {
                    hasPreImport = true;
                }
            }
            assertTrue(hasPreImport);
        } finally {
            service.shutdown();
        }
    }

    private static Clock fixedClock() {
        return Clock.fixed(NOW.atZone(ZONE).toInstant(), ZONE);
    }

    private static TaskDetails details(String title) {
        return new TaskDetails(title, "", Priority.MEDIUM, "学习", null,
                null, null, null, 0);
    }

    private static Task task(int id, String title) {
        return new Task.Builder(id).title(title).createdAt(NOW.minusDays(1)).build();
    }

    private static final class MutableRepository implements TaskRepository {
        final List<Task> stored = Collections.synchronizedList(new ArrayList<Task>());
        final AtomicInteger saveCount = new AtomicInteger();
        volatile boolean failLoad;

        @Override
        public List<Task> load() throws TaskStorageException {
            if (failLoad) {
                throw new TaskStorageException("模拟重载失败");
            }
            return new ArrayList<Task>(stored);
        }

        @Override
        public void save(List<Task> tasks) {
            stored.clear();
            stored.addAll(tasks);
            saveCount.incrementAndGet();
        }
    }

    private static final class BlockingRepository implements TaskRepository {
        final CountDownLatch entered = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        volatile List<Task> stored = new ArrayList<Task>();

        @Override
        public List<Task> load() {
            return new ArrayList<Task>(stored);
        }

        @Override
        public void save(List<Task> tasks) throws TaskStorageException {
            entered.countDown();
            try {
                if (!release.await(4, TimeUnit.SECONDS)) {
                    throw new TaskStorageException("测试保存超时");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new TaskStorageException("测试保存被中断", e);
            }
            stored = new ArrayList<Task>(tasks);
        }
    }
}
