package todolist.storage;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Clock;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import todolist.exception.TaskStorageException;
import todolist.model.Priority;
import todolist.model.Recurrence;
import todolist.model.RecurrenceRule;
import todolist.model.Subtask;
import todolist.model.Task;

class JsonTaskRepositoryTest {

    @TempDir
    Path tempDir;

    @Test
    void roundTripsEveryV3FieldAndWritesVersionThree() throws Exception {
        Path file = tempDir.resolve("tasks.json");
        Path backups = tempDir.resolve("backups");
        JsonTaskRepository repository = new JsonTaskRepository(file, backups);
        Task first = richTask(1);
        Task second = new Task.Builder(2).title("回收站")
                .deleted(true).deletedAt(LocalDateTime.of(2026, 12, 25, 9, 0))
                .recurrenceParentId(1).build();
        repository.save(Arrays.asList(first, second));

        assertEquals(Arrays.asList(first, second), repository.load());
        Map<?, ?> root = (Map<?, ?>) JsonUtil.parse(
                new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
        assertEquals(Double.valueOf(3), root.get("version"));
        assertEquals(2, ((List<?>) root.get("tasks")).size());
        Map<?, ?> firstMap = (Map<?, ?>) ((List<?>) root.get("tasks")).get(0);
        assertEquals(Double.valueOf(3), firstMap.get("recurrenceInterval"));
        assertEquals(Arrays.asList(Double.valueOf(1), Double.valueOf(3)),
                firstMap.get("recurrenceWeekdays"));
        assertEquals("2027-01-31", firstMap.get("recurrenceUntil"));
        assertEquals(Double.valueOf(30), firstMap.get("remindBeforeMinutes"));
        assertFalse(hasTempFile(file.getParent()));
    }

    @Test
    void migratesLegacyFileAfterExactBackupAndBecomesReadableV3() throws Exception {
        Path file = tempDir.resolve("tasks.json");
        Path backups = tempDir.resolve("backups");
        byte[] original = legacyJson().getBytes(StandardCharsets.UTF_8);
        Files.write(file, original);
        JsonTaskRepository repository = new JsonTaskRepository(file, backups);

        List<Task> loaded = repository.load();
        assertEquals(3, loaded.size());
        Task plain = loaded.get(0);
        assertEquals(LocalDateTime.of(2026, 12, 26, 23, 59), plain.getDueAt());
        assertFalse(plain.isCompleted());
        assertEquals(Priority.HIGH, plain.getPriority());
        assertEquals("学习", plain.getCategory());
        assertEquals(30, plain.getEstimatedMinutes());
        assertEquals(Arrays.asList("考试"), plain.getTags());
        assertEquals(Recurrence.NONE, plain.getRecurrence());

        Task completed = loaded.get(1);
        assertEquals(Priority.MEDIUM, completed.getPriority());
        assertTrue(completed.isCompleted());
        assertNull(completed.getCompletedAt(), "legacy completion time must not be invented");
        assertEquals("其他", completed.getCategory());
        assertEquals("", completed.getNote());

        List<Path> backupFiles = listBackups();
        assertEquals(1, backupFiles.size());
        assertTrue(backupFiles.get(0).getFileName().toString().startsWith("pre-migration-v1-"));
        assertArrayEquals(original, Files.readAllBytes(backupFiles.get(0)));

        Map<?, ?> root = (Map<?, ?>) JsonUtil.parse(
                new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
        assertEquals(Double.valueOf(3), root.get("version"));
        assertEquals(loaded, repository.load());
    }

    @Test
    void migratesVersionTwoAfterExactBackupAndWritesAdvancedDefaults() throws Exception {
        Path file = tempDir.resolve("tasks.json");
        Path backups = tempDir.resolve("backups");
        Map<String, Object> oldTask = taskMap(1);
        oldTask.put("dueAt", "2026-12-26T10:00:00");
        oldTask.put("recurrence", "WEEKLY");
        Map<String, Object> root = new LinkedHashMap<String, Object>();
        root.put("version", Integer.valueOf(2));
        root.put("tasks", Arrays.<Object>asList(oldTask));
        byte[] original = JsonUtil.write(root).getBytes(StandardCharsets.UTF_8);
        Files.write(file, original);
        JsonTaskRepository repository = new JsonTaskRepository(file, backups);

        List<Task> loaded = repository.load();
        assertEquals(1, loaded.size());
        Task task = loaded.get(0);
        assertEquals(Recurrence.WEEKLY, task.getRecurrence());
        assertEquals(RecurrenceRule.simple(Recurrence.WEEKLY), task.getRecurrenceRule());
        assertEquals(1, task.getRecurrenceInterval());
        assertTrue(task.getRecurrenceWeekdays().isEmpty());
        assertNull(task.getRecurrenceUntil());
        assertEquals(0, task.getRemindBeforeMinutes());

        List<Path> backupFiles = listBackups();
        assertEquals(1, backupFiles.size());
        assertTrue(backupFiles.get(0).getFileName().toString().startsWith("pre-migration-v2-"));
        assertArrayEquals(original, Files.readAllBytes(backupFiles.get(0)));

        Map<?, ?> migrated = (Map<?, ?>) JsonUtil.parse(
                new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
        assertEquals(Double.valueOf(3), migrated.get("version"));
        Map<?, ?> migratedTask = (Map<?, ?>) ((List<?>) migrated.get("tasks")).get(0);
        assertEquals(Double.valueOf(1), migratedTask.get("recurrenceInterval"));
        assertEquals(Arrays.<Object>asList(), migratedTask.get("recurrenceWeekdays"));
        assertEquals("", migratedTask.get("recurrenceUntil"));
        assertEquals(Double.valueOf(0), migratedTask.get("remindBeforeMinutes"));
        assertEquals(loaded, repository.load());
    }

    @Test
    void invalidAdvancedV3FieldsFailWithoutTouchingTheFile() throws Exception {
        Path file = tempDir.resolve("tasks.json");
        Path backups = tempDir.resolve("backups");
        List<Map<String, Object>> invalidTasks = new ArrayList<Map<String, Object>>();

        Map<String, Object> zeroInterval = v3WeeklyTask();
        zeroInterval.put("recurrenceInterval", Integer.valueOf(0));
        invalidTasks.add(zeroInterval);

        Map<String, Object> badWeekday = v3WeeklyTask();
        badWeekday.put("recurrenceWeekdays", Arrays.<Object>asList(Integer.valueOf(8)));
        invalidTasks.add(badWeekday);

        Map<String, Object> badUntil = v3WeeklyTask();
        badUntil.put("recurrenceUntil", "2026-12-20");
        invalidTasks.add(badUntil);

        Map<String, Object> badReminder = v3WeeklyTask();
        badReminder.put("remindBeforeMinutes", Integer.valueOf(-1));
        invalidTasks.add(badReminder);

        for (Map<String, Object> bad : invalidTasks) {
            Map<String, Object> root = new LinkedHashMap<String, Object>();
            root.put("version", Integer.valueOf(3));
            root.put("tasks", Arrays.<Object>asList(bad));
            byte[] bytes = JsonUtil.write(root).getBytes(StandardCharsets.UTF_8);
            Files.write(file, bytes);
            assertThrows(TaskStorageException.class,
                    () -> new JsonTaskRepository(file, backups).load());
            assertArrayEquals(bytes, Files.readAllBytes(file));
            assertFalse(Files.exists(backups));
        }
    }

    @Test
    void corruptV3RecordFailsLoudlyAndLeavesFileUntouched() throws Exception {
        Path file = tempDir.resolve("tasks.json");
        Path backups = tempDir.resolve("backups");
        Map<String, Object> root = new LinkedHashMap<String, Object>();
        root.put("version", Integer.valueOf(3));
        List<Object> tasks = new ArrayList<Object>();
        tasks.add(taskMap(1));
        Map<String, Object> broken = taskMap(2);
        broken.put("priority", "NOT_A_PRIORITY");
        tasks.add(broken);
        root.put("tasks", tasks);
        byte[] original = JsonUtil.write(root).getBytes(StandardCharsets.UTF_8);
        Files.write(file, original);

        TaskStorageException error = assertThrows(TaskStorageException.class,
                () -> new JsonTaskRepository(file, backups).load());
        assertTrue(error.getMessage().contains("第 2 条"), error.getMessage());
        assertArrayEquals(original, Files.readAllBytes(file));
        assertFalse(Files.exists(backups));
        assertFalse(hasTempFile(file.getParent()));
    }

    @Test
    void corruptV2RecordFailsBeforeMigrationBackupOrRewrite() throws Exception {
        Path file = tempDir.resolve("tasks.json");
        Path backups = tempDir.resolve("backups");
        Map<String, Object> broken = taskMap(1);
        broken.put("priority", "NOT_A_PRIORITY");
        Map<String, Object> root = new LinkedHashMap<String, Object>();
        root.put("version", Integer.valueOf(2));
        root.put("tasks", Arrays.<Object>asList(broken));
        byte[] original = JsonUtil.write(root).getBytes(StandardCharsets.UTF_8);
        Files.write(file, original);

        assertThrows(TaskStorageException.class,
                () -> new JsonTaskRepository(file, backups).load());
        assertArrayEquals(original, Files.readAllBytes(file));
        assertFalse(Files.exists(backups));
        assertFalse(hasTempFile(file.getParent()));
    }

    @Test
    void malformedJsonAndUnsupportedVersionFailWithoutMutation() throws Exception {
        Path file = tempDir.resolve("tasks.json");
        byte[] broken = "{\"version\":2,\"tasks\":[".getBytes(StandardCharsets.UTF_8);
        Files.write(file, broken);
        assertThrows(TaskStorageException.class, () -> new JsonTaskRepository(file).load());
        assertArrayEquals(broken, Files.readAllBytes(file));

        byte[] future = "{\"version\":99,\"tasks\":[]}".getBytes(StandardCharsets.UTF_8);
        Files.write(file, future);
        assertThrows(TaskStorageException.class, () -> new JsonTaskRepository(file).load());
        assertArrayEquals(future, Files.readAllBytes(file));
    }

    @Test
    void v3ModelInvariantsAreEnforcedOnLoadWithoutTouchingTheFile() throws Exception {
        Path file = tempDir.resolve("tasks.json");
        Path backups = tempDir.resolve("backups");
        List<Map<String, Object>> invalidTasks = new ArrayList<Map<String, Object>>();

        Map<String, Object> longTitle = taskMap(1);
        longTitle.put("title", repeat('x', 51));
        invalidTasks.add(longTitle);

        Map<String, Object> hugeEstimate = taskMap(1);
        hugeEstimate.put("estimatedMinutes", Integer.valueOf(99999));
        invalidTasks.add(hugeEstimate);

        Map<String, Object> recurringWithoutDue = taskMap(1);
        recurringWithoutDue.put("recurrence", "DAILY");
        invalidTasks.add(recurringWithoutDue);

        Map<String, Object> blankSubtask = taskMap(1);
        List<Object> subtasks = new ArrayList<Object>();
        Map<String, Object> subtask = new LinkedHashMap<String, Object>();
        subtask.put("title", "  ");
        subtask.put("completed", Boolean.FALSE);
        subtasks.add(subtask);
        blankSubtask.put("subtasks", subtasks);
        invalidTasks.add(blankSubtask);

        for (Map<String, Object> bad : invalidTasks) {
            Map<String, Object> root = new LinkedHashMap<String, Object>();
            root.put("version", Integer.valueOf(3));
            root.put("tasks", Arrays.<Object>asList(bad));
            byte[] bytes = JsonUtil.write(root).getBytes(StandardCharsets.UTF_8);
            Files.write(file, bytes);

            assertThrows(TaskStorageException.class,
                    () -> new JsonTaskRepository(file, backups).load());
            assertArrayEquals(bytes, Files.readAllBytes(file));
        }
    }

    @Test
    void oneDailyBackupKeepsTheFirstPreviousContentAndNeverTemporaryFiles() throws Exception {
        Path file = tempDir.resolve("tasks.json");
        Path backups = tempDir.resolve("backups");
        ZoneId zone = ZoneId.systemDefault();
        Clock clock = Clock.fixed(LocalDate.of(2026, 12, 25).atStartOfDay(zone).toInstant(), zone);
        JsonTaskRepository repository = new JsonTaskRepository(file, backups, clock);
        Task one = new Task.Builder(1).title("第一版").build();
        repository.save(Arrays.asList(one));
        byte[] beforeSecond = Files.readAllBytes(file);

        repository.save(Arrays.asList(one, new Task.Builder(2).title("第二版").build()));
        List<Path> daily = backupFiles("daily-tasks-");
        assertEquals(1, daily.size());
        assertEquals("daily-tasks-2026-12-25.json", daily.get(0).getFileName().toString());
        assertArrayEquals(beforeSecond, Files.readAllBytes(daily.get(0)));

        repository.save(Arrays.asList(new Task.Builder(3).title("第三版").build()));
        assertEquals(1, backupFiles("daily-tasks-").size());
        assertArrayEquals(beforeSecond, Files.readAllBytes(backupFiles("daily-tasks-").get(0)));
        assertEquals(1, repository.load().size());
        assertEquals("第三版", repository.load().get(0).getTitle());
        assertFalse(hasTempFile(file.getParent()));
    }

    @Test
    void missingFileIsAnEmptyRepository() throws Exception {
        Path file = tempDir.resolve("not-yet.json");
        JsonTaskRepository repository = new JsonTaskRepository(file);
        assertTrue(repository.load().isEmpty());
        assertFalse(Files.exists(file));
    }

    @Test
    void previewFileReadsV1WithoutMigratingOrChangingTheSource() throws Exception {
        Path file = tempDir.resolve("external-v1.json");
        byte[] original = legacyJson().getBytes(StandardCharsets.UTF_8);
        Files.write(file, original);

        List<Task> preview = JsonTaskRepository.previewFile(file);
        assertEquals(3, preview.size());
        assertEquals("旧任务", preview.get(0).getTitle());
        assertNull(preview.get(1).getCompletedAt());
        assertArrayEquals(original, Files.readAllBytes(file));
        assertFalse(Files.exists(tempDir.resolve("backups")));

        Path bad = tempDir.resolve("bad-v3.json");
        Map<String, Object> wrong = taskMap(1);
        wrong.put("estimatedMinutes", Integer.valueOf(99999));
        Map<String, Object> root = new LinkedHashMap<String, Object>();
        root.put("version", Integer.valueOf(3));
        root.put("tasks", Arrays.<Object>asList(wrong));
        byte[] badBytes = JsonUtil.write(root).getBytes(StandardCharsets.UTF_8);
        Files.write(bad, badBytes);
        assertThrows(TaskStorageException.class, () -> JsonTaskRepository.previewFile(bad));
        assertArrayEquals(badBytes, Files.readAllBytes(bad));
    }

    @Test
    void snapshotIsAUniqueExactRawCopy() throws Exception {
        Path file = tempDir.resolve("tasks.json");
        Path backups = tempDir.resolve("backups");
        ZoneId zone = ZoneId.systemDefault();
        Clock clock = Clock.fixed(LocalDateTime.of(2026, 12, 25, 12, 0)
                .atZone(zone).toInstant(), zone);
        JsonTaskRepository repository = new JsonTaskRepository(file, backups, clock);
        repository.save(Arrays.asList(new Task.Builder(1).title("原样快照").build()));
        byte[] original = Files.readAllBytes(file);

        Path first = repository.createSnapshot("manual-tasks");
        Path second = repository.createSnapshot("manual-tasks");
        assertFalse(first.equals(second));
        assertEquals(backups, first.getParent());
        assertTrue(first.getFileName().toString().startsWith("manual-tasks-"));
        assertArrayEquals(original, Files.readAllBytes(first));
        assertArrayEquals(original, Files.readAllBytes(second));
        assertFalse(hasTempFile(backups));
    }

    @Test
    void overwriteWithWritesV3AtomicallyWithoutCreatingAnotherBackup() throws Exception {
        Path file = tempDir.resolve("tasks.json");
        Path backups = tempDir.resolve("backups");
        JsonTaskRepository repository = new JsonTaskRepository(file, backups);
        repository.save(Arrays.asList(new Task.Builder(1).title("旧").build()));
        repository.save(Arrays.asList(new Task.Builder(1).title("旧").build(),
                new Task.Builder(2).title("再保存一次").build()));
        assertEquals(1, backupFiles("daily-tasks-").size());
        Task replacement = new Task.Builder(7).title("换回").completed(true)
                .completedAt(LocalDateTime.of(2026, 12, 25, 9, 0)).build();

        repository.overwriteWith(Arrays.asList(replacement));
        assertEquals(Arrays.asList(replacement), repository.load());
        assertEquals(1, backupFiles("daily-tasks-").size());
        assertFalse(hasTempFile(file.getParent()));
    }

    private Task richTask(int id) {
        return new Task.Builder(id)
                .title("复习高数")
                .note("第三章与错题")
                .priority(Priority.HIGH)
                .category("学习")
                .dueAt(LocalDateTime.of(2026, 12, 26, 15, 30))
                .completed(false)
                .createdAt(LocalDateTime.of(2026, 12, 20, 8, 0))
                .subtasks(Arrays.asList(new Subtask("看例题", true), new Subtask("做习题", false)))
                .tags(Arrays.asList("学习", "exam"))
                .recurrenceRule(RecurrenceRule.of(Recurrence.WEEKLY, 3,
                        Arrays.asList(1, 3), LocalDate.of(2027, 1, 31)))
                .remindBeforeMinutes(30)
                .estimatedMinutes(45)
                .build();
    }

    private String legacyJson() {
        return "{"
                + "\"tasks\":["
                + "{\"id\":1,\"title\":\"旧任务\",\"note\":\"\",\"priority\":\"HIGH\","
                + "\"category\":\"学习\",\"dueDate\":\"2026-12-26\",\"completed\":false,"
                + "\"createdAt\":\"2026-12-01T08:00:00\",\"tags\":[\"考试\"],\"estimatedMinutes\":30},"
                + "{\"id\":2,\"title\":\"旧已完成\",\"priority\":\"UNKNOWN\","
                + "\"dueDate\":\"\",\"completed\":true,\"createdAt\":\"2026-12-02T09:00:00\"},"
                + "{\"id\":3,\"title\":\"只有标题和创建时间\",\"createdAt\":\"2026-12-03T10:00:00\"}"
                + "]}";
    }

    private List<Path> listBackups() throws Exception {
        List<Path> result = new ArrayList<Path>();
        Path backups = tempDir.resolve("backups");
        if (!Files.exists(backups)) {
            return result;
        }
        java.nio.file.DirectoryStream<Path> stream = Files.newDirectoryStream(backups);
        try {
            for (Path p : stream) {
                result.add(p);
            }
        } finally {
            stream.close();
        }
        return result;
    }

    private List<Path> backupFiles(String prefix) throws Exception {
        List<Path> result = new ArrayList<Path>();
        for (Path p : listBackups()) {
            if (p.getFileName().toString().startsWith(prefix)) {
                result.add(p);
            }
        }
        return result;
    }

    private boolean hasTempFile(Path dir) throws Exception {
        java.nio.file.DirectoryStream<Path> stream = Files.newDirectoryStream(dir);
        try {
            for (Path p : stream) {
                if (p.getFileName().toString().contains(".tmp-")) {
                    return true;
                }
            }
        } finally {
            stream.close();
        }
        return false;
    }

    private Map<String, Object> taskMap(int id) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("id", Integer.valueOf(id));
        m.put("title", "任务" + id);
        m.put("priority", "MEDIUM");
        m.put("completed", Boolean.FALSE);
        m.put("createdAt", "2026-12-25T10:00:00");
        m.put("recurrence", "NONE");
        return m;
    }

    private Map<String, Object> v3WeeklyTask() {
        Map<String, Object> m = taskMap(1);
        m.put("dueAt", "2026-12-26T10:00:00");
        m.put("recurrence", "WEEKLY");
        m.put("recurrenceInterval", Integer.valueOf(1));
        m.put("recurrenceWeekdays", new ArrayList<Object>());
        m.put("recurrenceUntil", "");
        m.put("remindBeforeMinutes", Integer.valueOf(0));
        return m;
    }

    private static String repeat(char c, int count) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < count; i++) {
            sb.append(c);
        }
        return sb.toString();
    }
}
