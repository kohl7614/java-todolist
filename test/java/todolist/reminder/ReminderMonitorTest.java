package todolist.reminder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import todolist.model.Priority;
import todolist.model.Task;

class ReminderMonitorTest {

    private static final LocalDateTime DUE = LocalDateTime.of(2026, 12, 25, 10, 0);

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

    private static Task task(LocalDateTime dueAt, boolean completed, boolean deleted) {
        return new Task.Builder(1).title("到期任务").priority(Priority.HIGH).dueAt(dueAt)
                .completed(completed).deleted(deleted).build();
    }
}
