package todolist.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;

import todolist.exception.TaskValidationException;
import todolist.model.Priority;
import todolist.model.Recurrence;
import todolist.model.TaskDetails;
import todolist.storage.InMemoryTaskRepository;

class TaskServicePlanAddTest {

    @Test
    void addsAWholePlanAtomicallyWithOneUndoRecord() throws Exception {
        TaskService service = service();
        try {
            int added = service.addTasks(Arrays.asList(
                    details("收集要求", "确认评分标准", 30),
                    details("列出提纲", "写出一级标题和要点", 60)),
                    "AI 拆解并添加 2 条待办");

            assertEquals(2, added);
            assertEquals(2, service.getAllTasks().size());
            assertEquals("AI 拆解并添加 2 条待办", service.undoDescription());
            assertTrue(service.undo());
            assertEquals(0, service.getAllTasks().size());
            assertTrue(service.redo());
            assertEquals(2, service.getAllTasks().size());
        } finally {
            service.shutdown();
        }
    }

    @Test
    void invalidMemberLeavesTasksAndUndoUntouched() throws Exception {
        TaskService service = service();
        try {
            List<TaskDetails> invalidPlan = Arrays.asList(
                    details("有效步骤", "备注", 30),
                    new TaskDetails("", "标题为空", Priority.MEDIUM, "学习",
                            LocalDateTime.of(2026, 12, 26, 9, 30),
                            Collections.emptyList(), Collections.emptyList(),
                            Recurrence.NONE, 30));

            assertThrows(TaskValidationException.class,
                    () -> service.addTasks(invalidPlan, "AI 拆解并添加 2 条待办"));
            assertEquals(0, service.getAllTasks().size());
            assertNull(service.undoDescription());
            assertFalse(service.canUndo());
        } finally {
            service.shutdown();
        }
    }

    @Test
    void nullOrEmptyPlanIsANoOp() throws Exception {
        TaskService service = service();
        try {
            assertEquals(0, service.addTasks(null, "x"));
            assertEquals(0, service.addTasks(Collections.<TaskDetails>emptyList(), "x"));
            assertEquals(0, service.getAllTasks().size());
            assertNull(service.undoDescription());
        } finally {
            service.shutdown();
        }
    }

    private static TaskService service() throws Exception {
        return new TaskService(new InMemoryTaskRepository());
    }

    private static TaskDetails details(String title, String note, int minutes) {
        return new TaskDetails(title, note, Priority.HIGH, "学习",
                LocalDateTime.of(2026, 12, 26, 9, 30), Collections.emptyList(),
                Collections.singletonList("ai计划"), Recurrence.NONE, minutes);
    }
}
