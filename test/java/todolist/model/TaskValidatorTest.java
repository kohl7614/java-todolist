package todolist.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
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
