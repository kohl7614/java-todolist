package todolist.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import todolist.exception.TaskValidationException;
import todolist.model.Priority;
import todolist.model.Recurrence;
import todolist.model.RecurrenceRule;
import todolist.model.Subtask;
import todolist.model.Task;
import todolist.model.TaskDetails;
import todolist.storage.InMemoryTaskRepository;
import todolist.storage.TaskRepository;
import todolist.exception.TaskStorageException;

class TaskServiceCommandTest {

    private static final ZoneId ZONE = ZoneId.systemDefault();
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 25, 10, 0);

    private InMemoryTaskRepository repository;
    private TaskService service;
    private List<TaskChangeSet> events;
    private TaskChangeListener listener;

    @BeforeEach
    void setUp() throws Exception {
        repository = new InMemoryTaskRepository();
        service = new TaskService(repository, fixedClock());
        events = new ArrayList<TaskChangeSet>();
        listener = new TaskChangeListener() {
            @Override
            public void onTasksChanged(TaskChangeSet changes) {
                events.add(changes);
            }
        };
        service.addChangeListener(listener);
    }

    @AfterEach
    void tearDown() {
        service.shutdown();
    }

    @Test
    void addEmitsOneEventWithBeforeNullAndFullAfter() throws Exception {
        Task added = service.addTask(details("写课程设计报告", NOW.plusDays(1)));
        assertNotNull(added);
        assertEquals(1, events.size());
        TaskChangeSet changeSet = events.get(0);
        assertEquals(TaskChangeSet.Origin.USER, changeSet.getOrigin());
        assertEquals(1, changeSet.getRevision());
        assertEquals(1, changeSet.getChanges().size());
        TaskChange change = changeSet.getChanges().get(0);
        assertEquals(TaskChange.Kind.ADDED, change.getKind());
        assertNull(change.getBefore());
        assertNotNull(change.getAfter());
        assertEquals("写课程设计报告", change.getAfter().getTitle());
        assertEquals(change.getAfter(), service.getAllTasks().get(0));
    }

    @Test
    void editCarriesBothSnapshotsAndUndoRedoAreEvents() throws Exception {
        Task added = service.addTask(details("旧标题", NOW.plusDays(1)));
        service.editTask(added.getId(), details("新标题", NOW.plusDays(2)));
        TaskChangeSet edit = last();
        assertEquals(1, edit.getChanges().size());
        assertEquals(TaskChange.Kind.UPDATED, edit.getChanges().get(0).getKind());
        assertEquals("旧标题", edit.getChanges().get(0).getBefore().getTitle());
        assertEquals("新标题", edit.getChanges().get(0).getAfter().getTitle());

        assertTrue(service.undo());
        assertEquals("旧标题", service.getAllTasks().get(0).getTitle());
        TaskChangeSet undo = last();
        assertEquals(TaskChangeSet.Origin.UNDO, undo.getOrigin());
        assertEquals("新标题", undo.getChanges().get(0).getBefore().getTitle());
        assertEquals("旧标题", undo.getChanges().get(0).getAfter().getTitle());
        assertTrue(service.canRedo());

        assertTrue(service.redo());
        assertEquals("新标题", service.getAllTasks().get(0).getTitle());
        TaskChangeSet redo = last();
        assertEquals(TaskChangeSet.Origin.REDO, redo.getOrigin());
        assertEquals("新标题", redo.getChanges().get(0).getAfter().getTitle());

        // 新命令清空重做栈
        service.undo();
        assertTrue(service.canRedo());
        service.editTask(added.getId(), details("另一条新标题", NOW.plusDays(3)));
        assertFalse(service.canRedo());
        assertTrue(service.canUndo());
    }

    @Test
    void toggleRecordsCompletionTimeAndUndoRestoresOriginal() throws Exception {
        Task added = service.addTask(details("勾选测试", NOW.plusDays(1)));
        service.toggleComplete(added.getId());
        Task completed = service.getAllTasks().get(0);
        assertTrue(completed.isCompleted());
        assertEquals(NOW, completed.getCompletedAt());

        assertTrue(service.undo());
        Task restored = service.getAllTasks().get(0);
        assertFalse(restored.isCompleted());
        assertNull(restored.getCompletedAt());
        assertEquals(added.getId(), restored.getId());
        assertEquals(added.getTitle(), restored.getTitle());
    }

    @Test
    void historyIsCappedAtOneHundredEntries() throws Exception {
        for (int i = 0; i < 105; i++) {
            service.addTask(details("任务" + i, null));
        }
        int undos = 0;
        while (service.canUndo()) {
            service.undo();
            undos++;
        }
        assertEquals(100, undos);
        assertEquals(5, service.getAllTasks().size());
        assertEquals(205, events.get(events.size() - 1).getRevision());
    }

    @Test
    void recurringCompletionCreatesOneSuccessorAndUndoRemovesItTogether() throws Exception {
        Task added = service.addTask(new TaskDetails("每日复盘", "", Priority.HIGH, "学习",
                LocalDateTime.of(2026, 12, 24, 9, 0), null, null, Recurrence.DAILY, 20));
        service.toggleComplete(added.getId());
        assertEquals(2, service.getAllTasks().size());
        Task successor = findByParent(added.getId());
        assertNotNull(successor);
        assertEquals(LocalDateTime.of(2026, 12, 26, 9, 0), successor.getDueAt());
        assertEquals(20, successor.getEstimatedMinutes());
        assertFalse(successor.isCompleted());
        assertNull(successor.getCompletedAt());
        assertEquals(added.getId(), successor.getRecurrenceParentId());

        // 未撤销时来回勾选不应重复生成后继
        service.toggleComplete(added.getId());
        assertEquals(2, service.getAllTasks().size());
        service.toggleComplete(added.getId());
        assertEquals(2, service.getAllTasks().size());

        // 再把状态退回到“首次刚完成”之后，验证撤销连同后继一起回滚
        service.undo();
        service.undo();
        assertTrue(service.undo());
        assertEquals(1, service.getAllTasks().size());
        assertFalse(service.getAllTasks().get(0).isCompleted());
        assertNull(findByParent(added.getId()));
    }

    @Test
    void advancedRecurrenceAndReminderSurviveEditBatchAndCompletion() throws Exception {
        RecurrenceRule rule = RecurrenceRule.of(Recurrence.WEEKLY, 2,
                Arrays.asList(6), LocalDate.of(2027, 1, 31));
        Task added = service.addTask(new TaskDetails("隔周任务", "", Priority.MEDIUM, "学习",
                LocalDateTime.of(2026, 12, 26, 9, 0), null, null, rule, 0, 45));
        assertEquals(rule, added.getRecurrenceRule());
        assertEquals(45, added.getRemindBeforeMinutes());

        service.setPriorityForTasks(Arrays.asList(added.getId()), Priority.HIGH);
        service.addTagToTasks(Arrays.asList(added.getId()), "计划");
        Task editedFields = service.getTaskById(added.getId());
        assertEquals(rule, editedFields.getRecurrenceRule());
        assertEquals(45, editedFields.getRemindBeforeMinutes());
        assertEquals(Arrays.asList("计划"), editedFields.getTags());

        assertEquals(1, service.completeTasks(Arrays.asList(added.getId())));
        Task successor = findByParent(added.getId());
        assertNotNull(successor);
        assertEquals(LocalDateTime.of(2027, 1, 9, 9, 0), successor.getDueAt());
        assertEquals(rule, successor.getRecurrenceRule());
        assertEquals(45, successor.getRemindBeforeMinutes());
        assertEquals(Priority.HIGH, successor.getPriority());
    }

    @Test
    void softDeleteFeedsTrashAndRestorePurgeAndEmptyTrashWork() throws Exception {
        Task one = service.addTask(details("任务一", null));
        Task two = service.addTask(details("任务二", null));
        service.removeTask(one.getId());
        assertTrue(service.getAllTasks().size() == 1);
        assertEquals(1, service.getDeletedTasks().size());
        Task trashed = service.getDeletedTasks().get(0);
        assertTrue(trashed.isDeleted());
        assertEquals(NOW, trashed.getDeletedAt());

        service.restoreTask(one.getId());
        assertEquals(2, service.getAllTasks().size());
        assertTrue(service.getDeletedTasks().isEmpty());

        service.removeTask(two.getId());
        service.purgeTask(two.getId());
        assertTrue(service.getDeletedTasks().isEmpty());
        assertEquals(1, service.getAllTasks().size());
        assertTrue(service.undo());
        assertEquals(1, service.getDeletedTasks().size());
        assertTrue(service.undo());
        assertEquals(2, service.getAllTasks().size());

        service.removeTask(one.getId());
        service.removeTask(two.getId());
        assertEquals(2, service.emptyTrash());
        assertTrue(service.getDeletedTasks().isEmpty());
    }

    @Test
    void clearCompletedSoftDeletesAndCanBeUndone() throws Exception {
        Task a = service.addTask(details("完成项", null));
        service.addTask(details("未完成项", null));
        service.toggleComplete(a.getId());
        int removed = service.clearCompleted();
        assertEquals(1, removed);
        assertEquals(1, service.getAllTasks().size());
        assertEquals("未完成项", service.getAllTasks().get(0).getTitle());
        assertEquals(1, service.getDeletedTasks().size());
        assertTrue(service.undo());
        assertEquals(2, service.getAllTasks().size());

        service.clearCompleted();
        assertEquals(0, service.clearCompleted());
        assertEquals(1, service.getDeletedTasks().size());
    }

    @Test
    void subtaskCommandsAreImmutableAndValidateIndexes() throws Exception {
        Task added = service.addTask(new TaskDetails("父任务", "", Priority.MEDIUM, "学习",
                NOW.plusDays(1), Arrays.asList(new Subtask("已有", false)), null, null, 0));
        service.addSubtask(added.getId(), "新子任务");
        Task withSubtask = service.getAllTasks().get(0);
        assertEquals(2, withSubtask.getSubtasks().size());
        assertEquals("新子任务", withSubtask.getSubtasks().get(1).getTitle());

        service.toggleSubtask(added.getId(), 1);
        assertTrue(service.getAllTasks().get(0).getSubtasks().get(1).isCompleted());
        service.removeSubtask(added.getId(), 0);
        assertEquals(1, service.getAllTasks().get(0).getSubtasks().size());

        int beforeRevision = events.get(events.size() - 1).getRevision();
        assertThrows(TaskValidationException.class, new org.junit.jupiter.api.function.Executable() {
            @Override
            public void execute() throws Throwable {
                service.toggleSubtask(added.getId(), 8);
            }
        });
        assertEquals(beforeRevision, events.get(events.size() - 1).getRevision());
        assertThrows(TaskValidationException.class, new org.junit.jupiter.api.function.Executable() {
            @Override
            public void execute() throws Throwable {
                service.addSubtask(added.getId(), " ");
            }
        });
    }

    @Test
    void deletedTasksArePersistedButExcludedFromActiveReads() throws Exception {
        Task added = service.addTask(details("已删任务", null));
        service.removeTask(added.getId());
        service.shutdown();
        List<Task> stored = repository.load();
        assertEquals(1, stored.size());
        assertTrue(stored.get(0).isDeleted());
    }

    @Test
    void aBrokenListenerCannotStopSavingOrLaterListeners() throws Exception {
        final int[] laterListenerCalls = new int[1];
        service.addChangeListener(new TaskChangeListener() {
            @Override
            public void onTasksChanged(TaskChangeSet changes) {
                throw new RuntimeException("模拟界面监听者故障");
            }
        });
        service.addChangeListener(new TaskChangeListener() {
            @Override
            public void onTasksChanged(TaskChangeSet changes) {
                laterListenerCalls[0]++;
            }
        });
        service.addTask(details("即使监听者坏了也要保存", null));
        assertEquals(1, laterListenerCalls[0]);
        service.shutdown();
        assertEquals(1, repository.load().size());
        assertEquals("即使监听者坏了也要保存", repository.load().get(0).getTitle());
    }

    @Test
    @org.junit.jupiter.api.Timeout(15)
    void shutdownWaitsForAnInFlightSaveLongerThanThreeSeconds() throws Exception {
        DelayedRepository delayed = new DelayedRepository();
        TaskService local = new TaskService(delayed, fixedClock());
        local.addTask(details("退出前必须等它落盘", null));
        local.shutdown();
        assertEquals(1, delayed.load().size());
        assertEquals("退出前必须等它落盘", delayed.load().get(0).getTitle());
    }

    private Task findByParent(int parentId) {
        for (Task task : service.getAllTasks()) {
            if (task.getRecurrenceParentId() == parentId) {
                return task;
            }
        }
        return null;
    }

    private TaskChangeSet last() {
        return events.get(events.size() - 1);
    }

    private Clock fixedClock() {
        Instant instant = NOW.atZone(ZONE).toInstant();
        return Clock.fixed(instant, ZONE);
    }

    private TaskDetails details(String title, LocalDateTime dueAt) {
        return new TaskDetails(title, "", Priority.MEDIUM, "学习", dueAt,
                null, null, Recurrence.NONE, 0);
    }

    private static final class DelayedRepository implements TaskRepository {
        private final List<Task> saved = new ArrayList<Task>();

        @Override
        public List<Task> load() {
            return new ArrayList<Task>(saved);
        }

        @Override
        public void save(List<Task> tasks) throws TaskStorageException {
            try {
                Thread.sleep(3500L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new TaskStorageException("保存被中断");
            }
            saved.clear();
            saved.addAll(tasks);
        }
    }
}
