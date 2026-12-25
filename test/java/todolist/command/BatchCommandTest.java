package todolist.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import todolist.model.Priority;
import todolist.model.Task;
import todolist.exception.TaskValidationException;

class BatchCommandTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 25, 10, 0);

    @Test
    void appliesCommandsInOrderWithoutMutatingInputTasks() throws Exception {
        Task original = new Task.Builder(1).title("原任务")
                .createdAt(NOW.minusDays(1)).build();
        List<Task> input = Collections.singletonList(original);
        BatchCommand command = new BatchCommand(Arrays.<todolist.service.TaskCommand>asList(
                new ToggleCompleteCommand(1), new DeleteTaskCommand(1)),
                "批量完成并删除");

        List<Task> result = command.apply(input, NOW);

        assertTrue(result.get(0).isCompleted());
        assertTrue(result.get(0).isDeleted());
        assertFalse(original.isCompleted());
        assertFalse(original.isDeleted());
        assertEquals("批量完成并删除", command.description());
        assertEquals(Collections.singletonList(original), input);
    }

    @Test
    void batchEditAppliesToEachTargetAndLeavesInputsUntouched() throws Exception {
        Task first = new Task.Builder(1).title("甲")
                .createdAt(NOW.minusDays(1)).build();
        Task second = new Task.Builder(2).title("乙")
                .createdAt(NOW.minusDays(1)).build();
        List<Task> input = Arrays.asList(first, second);
        BatchEditCommand command = BatchEditCommand.setPriority(
                Arrays.asList(1, 2), Priority.HIGH, "批量设高");

        List<Task> result = command.apply(input, NOW);

        assertEquals(Priority.HIGH, result.get(0).getPriority());
        assertEquals(Priority.HIGH, result.get(1).getPriority());
        assertEquals(Priority.MEDIUM, first.getPriority());
        assertEquals(Priority.MEDIUM, second.getPriority());
    }

    @Test
    void aFailingCommandStopsTheRestOfTheBatch() throws Exception {
        List<Task> input = Collections.singletonList(
                new Task.Builder(1).title("原任务").createdAt(NOW.minusDays(1)).build());
        final AtomicInteger laterCommandCalls = new AtomicInteger();
        todolist.service.TaskCommand later = new todolist.service.TaskCommand() {
            @Override
            public String description() {
                return "不应执行";
            }

            @Override
            public List<Task> apply(List<Task> tasks, LocalDateTime now) {
                laterCommandCalls.incrementAndGet();
                return tasks;
            }
        };
        BatchCommand command = new BatchCommand(
                Arrays.<todolist.service.TaskCommand>asList(
                        new DeleteTaskCommand(999), later), "失败中止");

        assertThrows(TaskValidationException.class, new org.junit.jupiter.api.function.Executable() {
            @Override
            public void execute() throws Throwable {
                command.apply(input, NOW);
            }
        });
        assertEquals(0, laterCommandCalls.get());
        assertFalse(input.get(0).isDeleted());
    }
}
