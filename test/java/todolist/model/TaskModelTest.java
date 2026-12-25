package todolist.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

class TaskModelTest {

    @Test
    void builderRoundTripsEveryV2Field() {
        LocalDateTime created = LocalDateTime.of(2026, 12, 1, 8, 0);
        LocalDateTime due = LocalDateTime.of(2026, 12, 26, 15, 0);
        LocalDateTime completedAt = LocalDateTime.of(2026, 12, 25, 10, 0);
        LocalDateTime deletedAt = LocalDateTime.of(2026, 12, 25, 11, 0);
        Task task = new Task.Builder(7)
                .title("复习高数")
                .note("第三章")
                .priority(Priority.HIGH)
                .category("学习")
                .dueAt(due)
                .completed(true)
                .createdAt(created)
                .completedAt(completedAt)
                .subtasks(Arrays.asList(new Subtask("看完例题", true), new Subtask("做习题", false)))
                .tags(Arrays.asList("学习", "考试"))
                .recurrence(Recurrence.WEEKLY)
                .estimatedMinutes(45)
                .deleted(true)
                .deletedAt(deletedAt)
                .recurrenceParentId(4)
                .build();

        assertEquals(7, task.getId());
        assertEquals("复习高数", task.getTitle());
        assertEquals("第三章", task.getNote());
        assertEquals(Priority.HIGH, task.getPriority());
        assertEquals("学习", task.getCategory());
        assertEquals(due, task.getDueAt());
        assertEquals(LocalDate.of(2026, 12, 26), task.getDueDate());
        assertTrue(task.isCompleted());
        assertEquals(created, task.getCreatedAt());
        assertEquals(completedAt, task.getCompletedAt());
        assertEquals(2, task.getSubtasks().size());
        assertEquals(Arrays.asList("学习", "考试"), task.getTags());
        assertEquals(Recurrence.WEEKLY, task.getRecurrence());
        assertEquals(45, task.getEstimatedMinutes());
        assertTrue(task.isDeleted());
        assertEquals(deletedAt, task.getDeletedAt());
        assertEquals(4, task.getRecurrenceParentId());
    }

    @Test
    void builderCopiesListsAndWithCompletedUpdatesOnlyTheCopy() {
        List<Subtask> subtasks = new ArrayList<Subtask>();
        subtasks.add(new Subtask("一", false));
        List<String> tags = new ArrayList<String>();
        tags.add("学习");
        LocalDateTime now = LocalDateTime.of(2026, 12, 25, 12, 0);
        Task task = new Task.Builder(1).title("任务").subtasks(subtasks).tags(tags).build();
        subtasks.add(new Subtask("二", false));
        tags.add("后来");

        assertEquals(1, task.getSubtasks().size());
        assertEquals(Arrays.asList("学习"), task.getTags());
        Task done = task.withCompleted(true, now);
        assertFalse(task.isCompleted());
        assertNull(task.getCompletedAt());
        assertTrue(done.isCompleted());
        assertEquals(now, done.getCompletedAt());
        assertNull(done.withCompleted(false, now.plusHours(1)).getCompletedAt());
        assertNotEquals(task, done);
    }

    @Test
    void legacyConstructorUsesEndOfDayDeadline() {
        LocalDateTime created = LocalDateTime.of(2026, 12, 1, 8, 0);
        Task task = new Task(3, "旧任务", "", Priority.MEDIUM, "学习",
                LocalDate.of(2026, 12, 25), false, created);
        assertEquals(LocalDateTime.of(2026, 12, 25, 23, 59), task.getDueAt());
        assertEquals(LocalDate.of(2026, 12, 25), task.getDueDate());
        assertEquals(0, task.getRecurrenceParentId());
        assertEquals(Recurrence.NONE, task.getRecurrence());
    }

    @Test
    void legacyConstructorDoesNotInventCompletionTime() {
        Task completed = new Task(4, "旧版已完成任务", "", Priority.MEDIUM, "学习",
                LocalDate.of(2026, 12, 24), true, LocalDateTime.of(2026, 12, 1, 8, 0));
        assertTrue(completed.isCompleted());
        assertNull(completed.getCompletedAt());
    }

    @Test
    void nextOccurrenceAdvancesAtLeastOnceAndThenPastNow() {
        Task original = new Task.Builder(7)
                .title("每日复盘")
                .dueAt(LocalDateTime.of(2026, 1, 1, 9, 0))
                .recurrence(Recurrence.DAILY)
                .subtasks(Arrays.asList(new Subtask("写总结", true)))
                .completed(true)
                .completedAt(LocalDateTime.of(2026, 1, 1, 20, 0))
                .deletedAt(LocalDateTime.of(2026, 1, 2, 8, 0))
                .deleted(true)
                .build();
        LocalDateTime now = LocalDateTime.of(2026, 1, 3, 10, 0);

        Task next = original.nextOccurrence(8, now);
        assertEquals(8, next.getId());
        assertEquals(LocalDateTime.of(2026, 1, 4, 9, 0), next.getDueAt());
        assertEquals(now, next.getCreatedAt());
        assertFalse(next.isCompleted());
        assertNull(next.getCompletedAt());
        assertFalse(next.isDeleted());
        assertNull(next.getDeletedAt());
        assertFalse(next.getSubtasks().get(0).isCompleted());
        assertEquals(7, next.getRecurrenceParentId());

        Task early = new Task.Builder(2).title("每周总结")
                .dueAt(LocalDateTime.of(2026, 12, 26, 9, 0))
                .recurrence(Recurrence.WEEKLY).build();
        Task earlyNext = early.nextOccurrence(9, LocalDateTime.of(2026, 12, 25, 12, 0));
        assertEquals(LocalDateTime.of(2027, 1, 2, 9, 0), earlyNext.getDueAt());
    }

    @Test
    void dueHelpersUseTheSuppliedNow() {
        Task today = new Task.Builder(1).title("today")
                .dueAt(LocalDateTime.of(2026, 12, 25, 23, 59)).build();
        assertEquals("今天到期", today.dueText(LocalDateTime.of(2026, 12, 25, 10, 0)));
        assertTrue(today.isOverdue(LocalDateTime.of(2026, 12, 26, 0, 1)));
        assertEquals("无期限", new Task.Builder(2).title("none").build()
                .dueText(LocalDateTime.of(2026, 12, 25, 10, 0)));
    }

    @Test
    void builderRoundTripsAdvancedRecurrenceAndReminder() {
        RecurrenceRule rule = RecurrenceRule.of(Recurrence.WEEKLY, 2,
                Arrays.asList(3, 1), LocalDate.of(2027, 1, 31));
        LocalDateTime due = LocalDateTime.of(2026, 12, 25, 9, 0);
        Task task = new Task.Builder(5)
                .title("高级重复任务")
                .dueAt(due)
                .recurrenceRule(rule)
                .remindBeforeMinutes(30)
                .build();

        assertEquals(rule, task.getRecurrenceRule());
        assertEquals(Recurrence.WEEKLY, task.getRecurrence());
        assertEquals(2, task.getRecurrenceInterval());
        assertEquals(Arrays.asList(1, 3), task.getRecurrenceWeekdays());
        assertEquals(LocalDate.of(2027, 1, 31), task.getRecurrenceUntil());
        assertEquals(30, task.getRemindBeforeMinutes());
        assertEquals(task, task.toBuilder().build());
    }

    @Test
    void nextOccurrenceCopiesAdvancedRuleAndReminderSettings() {
        RecurrenceRule rule = RecurrenceRule.of(Recurrence.WEEKLY, 2,
                Arrays.asList(1, 3), LocalDate.of(2027, 1, 31));
        Task original = new Task.Builder(7).title("隔周任务")
                .dueAt(LocalDateTime.of(2026, 1, 5, 9, 30))
                .recurrenceRule(rule)
                .remindBeforeMinutes(45)
                .build();

        Task next = original.nextOccurrence(8, LocalDateTime.of(2026, 1, 5, 10, 0));
        assertEquals(LocalDateTime.of(2026, 1, 7, 9, 30), next.getDueAt());
        assertEquals(rule, next.getRecurrenceRule());
        assertEquals(45, next.getRemindBeforeMinutes());
    }
}
