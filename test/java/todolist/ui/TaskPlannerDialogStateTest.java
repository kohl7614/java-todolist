package todolist.ui;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.Arrays;

import org.junit.jupiter.api.Test;

import todolist.agent.TaskBreakdown;
import todolist.model.Priority;

class TaskPlannerDialogStateTest {

    @Test
    void editedInputOrConstraintInvalidatesAResponseEvenWhenTrimmedTextIsSame() {
        Object token = new Object();
        assertFalse(TaskPlannerDialog.isStalePlannerResult(
                token, token, "写报告", "写报告", "周日截止", "周日截止"));
        assertTrue(TaskPlannerDialog.isStalePlannerResult(
                token, null, "写报告", "写报告", "周日截止", "周日截止"));
        assertTrue(TaskPlannerDialog.isStalePlannerResult(
                token, token, "写报告", "写周报", "周日截止", "周日截止"));
        assertTrue(TaskPlannerDialog.isStalePlannerResult(
                token, token, "写报告", "写报告", "周日截止", "周六截止"));
        assertTrue(TaskPlannerDialog.isStalePlannerResult(
                null, null, "写报告", "写报告", "", ""));
    }

    @Test
    void previewShowsTimesDurationsAndUndoHint() {
        TaskBreakdown breakdown = new TaskBreakdown("写报告", "先提纲后正文", Arrays.asList(
                new TaskBreakdown.Step("列提纲", "写出章节", 30,
                        LocalDateTime.of(2026, 12, 26, 9, 30),
                        Priority.HIGH, "学习"),
                new TaskBreakdown.Step("写正文", "完成初稿", 60,
                        LocalDateTime.of(2026, 12, 26, 11, 0),
                        Priority.MEDIUM, "学习")));

        String text = TaskPlannerDialog.renderBreakdown(breakdown);

        assertTrue(text.contains("共 2 步"), text);
        assertTrue(text.contains("2026-12-26 09:00–09:30"), text);
        assertTrue(text.contains("先提纲后正文"), text);
        assertTrue(text.contains("一次撤销整批"), text);
    }
}
