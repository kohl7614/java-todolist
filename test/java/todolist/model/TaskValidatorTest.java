package todolist.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import todolist.exception.TaskValidationException;

class TaskValidatorTest {

    @Test
    void normalizesTitleCategoryTagsAndSubtaskTitles() throws Exception {
        List<String> tags = Arrays.asList("#学习", " 学习 ", " WORK ", "work", "#");
        List<Subtask> subtasks = Arrays.asList(new Subtask("  一  ", false), new Subtask("二", true));
        TaskDetails raw = new TaskDetails("  复习高数  ", null, null, "  ",
                null, subtasks, tags, null, 0);

        TaskDetails normalized = TaskValidator.validate(raw);
        assertEquals("复习高数", normalized.getTitle());
        assertEquals("", normalized.getNote());
        assertEquals(Priority.MEDIUM, normalized.getPriority());
        assertEquals("其他", normalized.getCategory());
        assertEquals(Arrays.asList("学习", "work"), normalized.getTags());
        assertEquals("一", normalized.getSubtasks().get(0).getTitle());
        assertEquals(Recurrence.NONE, normalized.getRecurrence());
    }

    @Test
    void rejectsEmptyOrTooLongTitle() {
        assertThrows(TaskValidationException.class, () -> validate(" ", null));
        assertThrows(TaskValidationException.class, () -> validate(repeat('a', 51), null));
    }

    @Test
    void rejectsBadSubtasksTagsEstimateAndRecurrenceWithoutDueDate() {
        LocalDateTime due = LocalDateTime.of(2026, 12, 26, 15, 0);
        assertThrows(TaskValidationException.class, () -> TaskValidator.validate(
                new TaskDetails("x", "", Priority.MEDIUM, "学习", due,
                        Arrays.asList(new Subtask(" ", false)), null, null, 0)));
        assertThrows(TaskValidationException.class, () -> TaskValidator.validate(
                new TaskDetails("x", "", Priority.MEDIUM, "学习", due,
                        null, null, null, -1)));
        assertThrows(TaskValidationException.class, () -> TaskValidator.validate(
                new TaskDetails("x", "", Priority.MEDIUM, "学习", due,
                        null, null, null, 1441)));
        assertThrows(TaskValidationException.class, () -> TaskValidator.validate(
                new TaskDetails("x", "", Priority.MEDIUM, "学习", null,
                        null, null, Recurrence.DAILY, 0)));
        assertThrows(TaskValidationException.class, () -> TaskValidator.validate(
                new TaskDetails("x", "", Priority.MEDIUM, "学习", due,
                        null, Arrays.asList(repeat('t', 21)), null, 0)));
        List<String> sixteen = new ArrayList<String>();
        for (int i = 0; i < 16; i++) {
            sixteen.add("tag" + i);
        }
        assertThrows(TaskValidationException.class, () -> TaskValidator.validate(
                new TaskDetails("x", "", Priority.MEDIUM, "学习", due,
                        null, sixteen, null, 0)));
    }

    @Test
    void acceptsValidRecurringTaskWithLimitValues() throws Exception {
        TaskDetails details = new TaskDetails("ok", "note", Priority.HIGH, "工作",
                LocalDateTime.of(2026, 12, 31, 23, 59),
                null, Arrays.asList("a"), Recurrence.MONTHLY, 1440);
        TaskDetails normalized = TaskValidator.validate(details);
        assertEquals(Recurrence.MONTHLY, normalized.getRecurrence());
        assertTrue(normalized.getEstimatedMinutes() == 1440);
    }

    @Test
    void acceptsAndNormalizesAdvancedRecurrenceAndReminderFields() throws Exception {
        LocalDateTime due = LocalDateTime.of(2026, 12, 25, 9, 0);
        RecurrenceRule rule = RecurrenceRule.of(Recurrence.WEEKLY, 2,
                Arrays.asList(5, 1, 1), LocalDate.of(2027, 1, 31));
        TaskDetails normalized = TaskValidator.validate(new TaskDetails(
                "高级重复", "", Priority.MEDIUM, "学习", due, null, null, rule, 0, 30));

        assertEquals(Recurrence.WEEKLY, normalized.getRecurrence());
        assertEquals(2, normalized.getRecurrenceInterval());
        assertEquals(Arrays.asList(1, 5), normalized.getRecurrenceWeekdays());
        assertEquals(LocalDate.of(2027, 1, 31), normalized.getRecurrenceUntil());
        assertEquals(30, normalized.getRemindBeforeMinutes());
        assertEquals(rule, normalized.getRecurrenceRule());
    }

    @Test
    void rejectsInvalidAdvancedRecurrenceSettings() throws Exception {
        LocalDateTime due = LocalDateTime.of(2026, 12, 25, 9, 0);
        RecurrenceRule zero = RecurrenceRule.of(Recurrence.DAILY, 0, null, null);
        RecurrenceRule tooLarge = RecurrenceRule.of(Recurrence.DAILY, 366, null, null);
        RecurrenceRule badDay = RecurrenceRule.of(Recurrence.WEEKLY, 1,
                Arrays.asList(0), null);
        RecurrenceRule dailyWeekday = RecurrenceRule.of(Recurrence.DAILY, 1,
                Arrays.asList(1), null);
        RecurrenceRule tooEarly = RecurrenceRule.of(Recurrence.DAILY, 1, null,
                LocalDate.of(2026, 12, 24));

        assertThrows(TaskValidationException.class, () -> TaskValidator.validate(
                detailsWithRule("x", due, zero, 0)));
        assertThrows(TaskValidationException.class, () -> TaskValidator.validate(
                detailsWithRule("x", due, tooLarge, 0)));
        assertThrows(TaskValidationException.class, () -> TaskValidator.validate(
                detailsWithRule("x", due, badDay, 0)));
        assertThrows(TaskValidationException.class, () -> TaskValidator.validate(
                detailsWithRule("x", due, dailyWeekday, 0)));
        assertThrows(TaskValidationException.class, () -> TaskValidator.validate(
                detailsWithRule("x", due, tooEarly, 0)));
        assertThrows(TaskValidationException.class, () -> TaskValidator.validate(
                detailsWithRule("x", due, RecurrenceRule.simple(Recurrence.DAILY), -1)));
        assertThrows(TaskValidationException.class, () -> TaskValidator.validate(
                detailsWithRule("x", due, RecurrenceRule.simple(Recurrence.DAILY), 10081)));
        assertThrows(TaskValidationException.class, () -> TaskValidator.validate(
                detailsWithRule("x", null, RecurrenceRule.simple(Recurrence.NONE), 1)));
    }

    @Test
    void noneRecurrenceIgnoresDetailFieldsAndEqualUntilIsAllowed() throws Exception {
        LocalDateTime due = LocalDateTime.of(2026, 12, 25, 9, 0);
        RecurrenceRule extras = RecurrenceRule.of(Recurrence.NONE, 5,
                Arrays.asList(1), LocalDate.of(2026, 12, 24));
        TaskDetails normalized = TaskValidator.validate(
                detailsWithRule("x", due, extras, 0));
        assertEquals(RecurrenceRule.simple(Recurrence.NONE), normalized.getRecurrenceRule());
        assertEquals(1, normalized.getRecurrenceInterval());
        assertTrue(normalized.getRecurrenceWeekdays().isEmpty());

        RecurrenceRule sameDay = RecurrenceRule.of(Recurrence.DAILY, 1, null,
                due.toLocalDate());
        assertEquals(sameDay, TaskValidator.validate(
                detailsWithRule("x", due, sameDay, 0)).getRecurrenceRule());
    }

    private static TaskDetails detailsWithRule(String title, LocalDateTime due,
                                                RecurrenceRule rule, int remindBefore) {
        return new TaskDetails(title, "", Priority.MEDIUM, "学习", due,
                null, null, rule, 0, remindBefore);
    }

    private static TaskDetails validate(String title, LocalDateTime due) throws Exception {
        return TaskValidator.validate(new TaskDetails(title, "", Priority.MEDIUM, "学习",
                due, null, null, null, 0));
    }

    private static String repeat(char c, int count) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < count; i++) {
            sb.append(c);
        }
        return sb.toString();
    }
}
