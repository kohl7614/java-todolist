package todolist.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import todolist.model.Subtask;

class TaskEditorParsingTest {

    @Test
    void parsesDueTimeAndDefaultsBlankToEndOfDay() {
        assertEquals(LocalTime.of(15, 30), TaskEditorDialog.parseDueTime("15:30"));
        assertEquals(LocalTime.of(9, 5), TaskEditorDialog.parseDueTime("9:05"));
        assertEquals(LocalTime.of(23, 59), TaskEditorDialog.parseDueTime(""));
        assertEquals(LocalTime.of(23, 59), TaskEditorDialog.parseDueTime("   "));
    }

    @Test
    void rejectsInvalidDueTime() {
        assertThrows(IllegalArgumentException.class, () -> TaskEditorDialog.parseDueTime("25:00"));
        assertThrows(IllegalArgumentException.class, () -> TaskEditorDialog.parseDueTime("15:7"));
        assertThrows(IllegalArgumentException.class, () -> TaskEditorDialog.parseDueTime("下午3点"));
        assertThrows(IllegalArgumentException.class, () -> TaskEditorDialog.parseDueTime("15:30:05"));
    }

    @Test
    void parsesSubtaskLinesWithOptionalDonePrefixAndSkipsBlanks() {
        List<Subtask> subtasks = TaskEditorDialog.parseSubtaskLines(
                "看例题\n[x] 做习题\n [X] 背公式 \n[ ] 复习\n\n  ");
        assertEquals(4, subtasks.size());
        assertEquals("看例题", subtasks.get(0).getTitle());
        assertFalse(subtasks.get(0).isCompleted());
        assertEquals("做习题", subtasks.get(1).getTitle());
        assertTrue(subtasks.get(1).isCompleted());
        assertEquals("背公式", subtasks.get(2).getTitle());
        assertTrue(subtasks.get(2).isCompleted());
        assertEquals("复习", subtasks.get(3).getTitle());
        assertFalse(subtasks.get(3).isCompleted());
    }

    @Test
    void estimatesAcceptBlankOrIntegerAndRejectJunk() {
        assertEquals(0, TaskEditorDialog.parseEstimateMinutes(""));
        assertEquals(45, TaskEditorDialog.parseEstimateMinutes("45"));
        assertThrows(IllegalArgumentException.class, () ->
                TaskEditorDialog.parseEstimateMinutes("abc"));
        assertThrows(IllegalArgumentException.class, () ->
                TaskEditorDialog.parseEstimateMinutes("-1"));
    }

    @Test
    void formatsSubtasksBackForEditing() {
        String text = TaskEditorDialog.formatSubtaskLines(java.util.Arrays.asList(
                new Subtask("一", false), new Subtask("二", true)));
        assertEquals("一\n[x] 二", text);
    }

    @Test
    void recurrenceIntervalDefaultsToOneAndValidatesItsRange() {
        assertEquals(1, TaskEditorDialog.parseRecurrenceInterval(""));
        assertEquals(3, TaskEditorDialog.parseRecurrenceInterval(" 3 "));
        assertThrows(IllegalArgumentException.class, () ->
                TaskEditorDialog.parseRecurrenceInterval("0"));
        assertThrows(IllegalArgumentException.class, () ->
                TaskEditorDialog.parseRecurrenceInterval("366"));
        assertThrows(IllegalArgumentException.class, () ->
                TaskEditorDialog.parseRecurrenceInterval("abc"));
    }

    @Test
    void recurrenceUntilIsOptionalAndMustBeAnIsoDate() {
        assertNull(TaskEditorDialog.parseRecurrenceUntil(""));
        assertNull(TaskEditorDialog.parseRecurrenceUntil("  "));
        assertEquals(LocalDate.of(2026, 12, 31),
                TaskEditorDialog.parseRecurrenceUntil(" 2026-12-31 "));
        assertThrows(IllegalArgumentException.class, () ->
                TaskEditorDialog.parseRecurrenceUntil("2026/12/31"));
        assertThrows(IllegalArgumentException.class, () ->
                TaskEditorDialog.parseRecurrenceUntil("2026-02-30"));
    }

    @Test
    void reminderMinutesDefaultToZeroAndAcceptOnlyTheValidatedRange() {
        assertEquals(0, TaskEditorDialog.parseRemindBeforeMinutes(""));
        assertEquals(30, TaskEditorDialog.parseRemindBeforeMinutes(" 30 "));
        assertEquals(10080, TaskEditorDialog.parseRemindBeforeMinutes("10080"));
        assertThrows(IllegalArgumentException.class, () ->
                TaskEditorDialog.parseRemindBeforeMinutes("-1"));
        assertThrows(IllegalArgumentException.class, () ->
                TaskEditorDialog.parseRemindBeforeMinutes("10081"));
        assertThrows(IllegalArgumentException.class, () ->
                TaskEditorDialog.parseRemindBeforeMinutes("abc"));
    }
}
