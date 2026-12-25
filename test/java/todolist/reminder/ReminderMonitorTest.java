package todolist.reminder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import todolist.model.Priority;
import todolist.model.Task;

class ReminderMonitorTest {

    private static final LocalDateTime DUE = LocalDateTime.of(2026, 12, 25, 10, 0);

    @TempDir
    Path tempDir;

    @Test
    void dueReminderFiresOnceAtOrAfterDeadline() {
        ReminderMonitor monitor = new ReminderMonitor();
        Task task = task(DUE, false, false);
        assertTrue(monitor.check(Arrays.asList(task), DUE.minusSeconds(1)).isEmpty());

        List<Reminder> first = monitor.check(Arrays.asList(task), DUE);
        assertEquals(1, first.size());
        assertEquals(task.getId(), first.get(0).getTaskId());
        assertEquals(task.getTitle(), first.get(0).getTitle());
        assertEquals(DUE, first.get(0).getDueAt());

        assertTrue(monitor.check(Arrays.asList(task), DUE.plusMinutes(10)).isEmpty());
    }

    @Test
    void completedDeletedAndUndueTasksAreIgnored() {
        ReminderMonitor monitor = new ReminderMonitor();
        Task completed = task(DUE, true, false);
        Task deleted = task(DUE, false, true);
        Task future = task(DUE.plusHours(1), false, false);
        assertTrue(monitor.check(Arrays.asList(completed, deleted, future), DUE).isEmpty());
    }

    @Test
    void changingDueAtRearmsTheReminderKey() {
        ReminderMonitor monitor = new ReminderMonitor();
        Task original = task(DUE, false, false);
        assertEquals(1, monitor.check(Arrays.asList(original), DUE).size());
        Task moved = original.toBuilder().dueAt(DUE.plusMinutes(5)).build();
        assertTrue(monitor.check(Arrays.asList(moved), DUE.plusMinutes(1)).isEmpty());
        assertEquals(1, monitor.check(Arrays.asList(moved), DUE.plusMinutes(5)).size());
    }

    @Test
    void differentTasksWithSameDueAreAllReported() {
        ReminderMonitor monitor = new ReminderMonitor();
        Task first = task(DUE, false, false);
        Task second = task(DUE, false, false).toBuilder().build();
        // builder keeps the same id; create a distinct id explicitly
        second = new Task.Builder(2).title("另一个").dueAt(DUE).build();
        assertEquals(2, monitor.check(Arrays.asList(first, second), DUE.plusMinutes(1)).size());
    }

    @Test
    void advanceReminderFiresAtItsThresholdAndOnlyOnce() {
        ReminderMonitor monitor = new ReminderMonitor();
        Task task = new Task.Builder(1).title("提前提醒")
                .dueAt(DUE).remindBeforeMinutes(30).build();

        assertTrue(monitor.check(Arrays.asList(task), DUE.minusMinutes(31)).isEmpty());
        List<Reminder> first = monitor.check(Arrays.asList(task), DUE.minusMinutes(30));
        assertEquals(1, first.size());
        assertEquals(30, first.get(0).getRemindBeforeMinutes());
        assertTrue(monitor.check(Arrays.asList(task), DUE.minusMinutes(29)).isEmpty());
    }

    @Test
    void persistentStateSuppressesAfterRestartAndChangingKeyRearms() throws Exception {
        Path stateFile = tempDir.resolve("reminder-state.json");
        Task task = new Task.Builder(1).title("跨重启去重").dueAt(DUE).build();
        ReminderMonitor first = new ReminderMonitor(ReminderStateStore.open(stateFile));
        assertEquals(1, first.check(Arrays.asList(task), DUE).size());
        assertTrue(Files.exists(stateFile));

        ReminderMonitor restarted = new ReminderMonitor(ReminderStateStore.open(stateFile));
        assertTrue(restarted.check(Arrays.asList(task), DUE.plusMinutes(1)).isEmpty());

        Task moved = task.toBuilder().dueAt(DUE.plusMinutes(5)).build();
        assertEquals(1, restarted.check(Arrays.asList(moved), DUE.plusMinutes(5)).size());
        Task earlier = moved.toBuilder().remindBeforeMinutes(15).build();
        assertEquals(1, restarted.check(Arrays.asList(earlier), DUE.plusMinutes(5)).size());
        assertTrue(restarted.check(Arrays.asList(earlier), DUE.plusMinutes(5)).isEmpty());
    }

    @Test
    void snoozeDelaysRepeatedReminderAndSurvivesRestart() throws Exception {
        Path stateFile = tempDir.resolve("reminder-state.json");
        Task task = new Task.Builder(1).title("稍后提醒").dueAt(DUE).build();
        ReminderMonitor monitor = new ReminderMonitor(ReminderStateStore.open(stateFile));
        List<Reminder> first = monitor.check(Arrays.asList(task), DUE);
        assertEquals(1, first.size());

        monitor.snooze(first.get(0), 10, DUE);
        assertTrue(monitor.check(Arrays.asList(task), DUE.plusMinutes(9)).isEmpty());
        ReminderMonitor restarted = new ReminderMonitor(ReminderStateStore.open(stateFile));
        assertEquals(1, restarted.check(Arrays.asList(task), DUE.plusMinutes(10)).size());
        assertTrue(restarted.check(Arrays.asList(task), DUE.plusMinutes(11)).isEmpty());
    }

    @Test
    void malformedReminderStateStartsEmptyInsteadOfBreakingStartup() throws Exception {
        Path stateFile = tempDir.resolve("reminder-state.json");
        Files.write(stateFile, "{broken".getBytes(StandardCharsets.UTF_8));
        Task task = new Task.Builder(1).title("坏状态文件").dueAt(DUE).build();

        ReminderMonitor monitor = new ReminderMonitor(ReminderStateStore.open(stateFile));
        assertEquals(1, monitor.check(Arrays.asList(task), DUE).size());
        assertFalse(Files.readAllBytes(stateFile).length == 0);
    }

    @Test
    void unwritableReminderStateFallsBackToInMemoryWithoutBreakingReminders() throws Exception {
        Path statePathThatIsADirectory = tempDir.resolve("state-is-a-directory");
        Files.createDirectories(statePathThatIsADirectory);
        Task task = new Task.Builder(1).title("状态不可写").dueAt(DUE).build();

        ReminderMonitor monitor = new ReminderMonitor(
                ReminderStateStore.open(statePathThatIsADirectory));
        assertEquals(1, monitor.check(Arrays.asList(task), DUE).size());
        assertTrue(monitor.check(Arrays.asList(task), DUE).isEmpty());
    }

    private static Task task(LocalDateTime dueAt, boolean completed, boolean deleted) {
        return new Task.Builder(1).title("到期任务").priority(Priority.HIGH).dueAt(dueAt)
                .completed(completed).deleted(deleted).build();
    }
}
