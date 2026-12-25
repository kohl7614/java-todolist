package todolist.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.Arrays;

import org.junit.jupiter.api.Test;

import todolist.agent.TaskBreakdown;
import todolist.model.Priority;

class TaskPlannerDialogStateTest {

    @Test
    void onlyTheLatestRequestTokenMayUpdateTheDialog() {
        Object token = new Object();
        assertTrue(TaskPlannerDialog.isCurrentRequest(token, token));
        assertFalse(TaskPlannerDialog.isCurrentRequest(null, token));
        assertFalse(TaskPlannerDialog.isCurrentRequest(new Object(), token));
        assertFalse(TaskPlannerDialog.isCurrentRequest(null, null));
    }

    @Test
    void describesStepsAndDurationForThePlanHeadline() {
        TaskBreakdown breakdown = new TaskBreakdown("写报告", "先提纲后正文", Arrays.asList(
                new TaskBreakdown.Step("列提纲", "写出章节", 30,
                        LocalDateTime.of(2026, 12, 26, 9, 30),
                        Priority.HIGH, "学习"),
                new TaskBreakdown.Step("写正文", "完成初稿", 60,
                        LocalDateTime.of(2026, 12, 26, 11, 0),
                        Priority.MEDIUM, "学习")));

        assertEquals("拆成 2 步，预计 1 小时 30 分钟",
                TaskPlannerDialog.describePlan(breakdown));
        assertEquals("45 分钟", TaskPlannerDialog.formatDuration(45));
        assertEquals("3 小时 45 分钟", TaskPlannerDialog.formatDuration(225));
        assertEquals("2 小时", TaskPlannerDialog.formatDuration(120));
    }

    @Test
    void formatsTheStreamingTimeWindowAndElapsedClock() {
        TaskBreakdown.Step morning = new TaskBreakdown.Step("列提纲", "", 30,
                LocalDateTime.of(2026, 12, 26, 9, 30), Priority.HIGH, "学习");
        assertEquals("12-26 09:00–09:30", TaskPlannerDialog.formatWindow(morning));

        TaskBreakdown.Step late = new TaskBreakdown.Step("收尾", "", 40,
                LocalDateTime.of(2026, 12, 27, 0, 10), Priority.LOW, "学习");
        assertEquals("12-26 23:30–12-27 00:10", TaskPlannerDialog.formatWindow(late));
        assertEquals("00:07", TaskPlannerDialog.formatClockSeconds(7));
        assertEquals("01:05", TaskPlannerDialog.formatClockSeconds(65));
    }
}
