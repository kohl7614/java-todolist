package todolist.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import todolist.exception.TaskValidationException;
import todolist.model.Priority;
import todolist.model.Recurrence;
import todolist.model.Task;
import todolist.model.TaskDetails;
import todolist.storage.InMemoryTaskRepository;

class TaskBatchTest {

    private static final ZoneId ZONE = ZoneId.systemDefault();
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 25, 10, 0);

    private TaskService service;
    private List<TaskChangeSet> events;

    @BeforeEach
    void setUp() throws Exception {
        service = new TaskService(new InMemoryTaskRepository(), fixedClock());
        events = new ArrayList<TaskChangeSet>();
        service.addChangeListener(new TaskChangeListener() {
            @Override
            public void onTasksChanged(TaskChangeSet changes) {
                events.add(changes);
            }
        });
    }

    @AfterEach
    void tearDown() {
        service.shutdown();
    }

    @Test
    void completeTasksOnlyCompletesIncompleteTargetsAndUndoesAsOneEntry() throws Exception {
        Task a = service.addTask(details("甲", null));
        Task b = service.addTask(details("乙", null));
        Task c = service.addTask(details("丙", null));
        service.toggleComplete(c.getId());
        events.clear();

        int changed = service.completeTasks(Arrays.asList(a.getId(), b.getId(),
                c.getId(), 999999, a.getId()));

        assertEquals(2, changed);
        assertTrue(service.getTaskById(a.getId()).isCompleted());
        assertTrue(service.getTaskById(b.getId()).isCompleted());
        assertTrue(service.getTaskById(c.getId()).isCompleted());
        assertEquals(1, events.size());
        assertEquals(2, lastEvent().getChanges().size());
        assertEquals("批量完成 2 项", service.undoDescription());

        assertTrue(service.undo());
        assertFalse(service.getTaskById(a.getId()).isCompleted());
        assertFalse(service.getTaskById(b.getId()).isCompleted());
        assertTrue(service.getTaskById(c.getId()).isCompleted());
        assertTrue(service.redo());
        assertTrue(service.getTaskById(a.getId()).isCompleted());
        assertTrue(service.getTaskById(b.getId()).isCompleted());

        int eventsAfterRedo = events.size();
        assertEquals(0, service.completeTasks(Arrays.asList(a.getId(), b.getId(),
                c.getId(), 999999)));
        assertEquals(eventsAfterRedo, events.size());
        assertEquals("批量完成 2 项", service.undoDescription());
        assertEquals(0, service.completeTasks(Collections.<Integer>emptyList()));
    }

    @Test
    void batchCompleteStillCreatesTheRecurringSuccessor() throws Exception {
        LocalDateTime dueAt = NOW.plusDays(1);
        Task recurring = service.addTask(details("每日复盘", dueAt, Priority.MEDIUM,
                Recurrence.DAILY, null));
        events.clear();

        assertEquals(1, service.completeTasks(Collections.singletonList(recurring.getId())));

        Task parent = service.getTaskById(recurring.getId());
        assertTrue(parent.isCompleted());
        Task successor = null;
        for (Task task : service.getAllTasks()) {
            if (task.getRecurrenceParentId() == parent.getId()) {
                successor = task;
            }
        }
        assertNotNull(successor);
        assertEquals(dueAt.plusDays(1), successor.getDueAt());
        assertFalse(successor.isCompleted());
        assertTrue(service.undo());
        assertFalse(service.getTaskById(recurring.getId()).isCompleted());
        for (Task task : service.getAllTasks()) {
            assertFalse(task.getRecurrenceParentId() == recurring.getId());
        }
    }

    @Test
    void deleteTasksSoftDeletesAllTargetsAndUndoesAsOneEntry() throws Exception {
        Task a = service.addTask(details("甲", null));
        Task b = service.addTask(details("乙", null));
        Task c = service.addTask(details("丙", null));
        events.clear();

        int changed = service.deleteTasks(Arrays.asList(a.getId(), b.getId(),
                a.getId(), 999999));

        assertEquals(2, changed);
        assertTrue(service.getTaskById(a.getId()).isDeleted());
        assertTrue(service.getTaskById(b.getId()).isDeleted());
        assertFalse(service.getTaskById(c.getId()).isDeleted());
        assertEquals(1, service.getAllTasks().size());
        assertEquals(2, service.getDeletedTasks().size());
        assertEquals(1, events.size());
        assertEquals(2, lastEvent().getChanges().size());
        assertEquals("批量移入回收站 2 项", service.undoDescription());
        assertEquals(0, service.deleteTasks(Arrays.asList(a.getId(), b.getId())));

        assertTrue(service.undo());
        assertFalse(service.getTaskById(a.getId()).isDeleted());
        assertFalse(service.getTaskById(b.getId()).isDeleted());
        assertEquals(3, service.getAllTasks().size());
    }

    @Test
    void setPriorityForTasksOnlyCountsChangedTargetsAndIsOneUndo() throws Exception {
        Task high = service.addTask(details("高", null, Priority.HIGH,
                Recurrence.NONE, null));
        Task low = service.addTask(details("低", null, Priority.LOW,
                Recurrence.NONE, null));
        Task medium = service.addTask(details("中", null, Priority.MEDIUM,
                Recurrence.NONE, null));
        events.clear();

        int changed = service.setPriorityForTasks(Arrays.asList(high.getId(),
                low.getId(), medium.getId()), Priority.MEDIUM);

        assertEquals(2, changed);
        assertEquals(Priority.MEDIUM, service.getTaskById(high.getId()).getPriority());
        assertEquals(Priority.MEDIUM, service.getTaskById(low.getId()).getPriority());
        assertEquals(1, events.size());
        assertEquals("批量设置优先级 2 项", service.undoDescription());
        assertTrue(service.undo());
        assertEquals(Priority.HIGH, service.getTaskById(high.getId()).getPriority());
        assertEquals(Priority.LOW, service.getTaskById(low.getId()).getPriority());
        assertTrue(service.redo());
        assertEquals(Priority.MEDIUM, service.getTaskById(high.getId()).getPriority());

        int eventCount = events.size();
        assertEquals(0, service.setPriorityForTasks(Arrays.asList(high.getId(),
                low.getId()), Priority.MEDIUM));
        assertEquals(eventCount, events.size());
        assertEquals("批量设置优先级 2 项", service.undoDescription());
        assertThrows(TaskValidationException.class, () -> service.setPriorityForTasks(
                Collections.singletonList(high.getId()), null));
    }

    @Test
    void setDueAtForTasksChangesAllTargetsAndCanClearAnOrdinaryTask() throws Exception {
        LocalDateTime due = NOW.plusDays(3);
        Task a = service.addTask(details("甲", null));
        Task b = service.addTask(details("乙", null));
        events.clear();

        assertEquals(2, service.setDueAtForTasks(Arrays.asList(a.getId(), b.getId()), due));
        assertEquals(due, service.getTaskById(a.getId()).getDueAt());
        assertEquals(due, service.getTaskById(b.getId()).getDueAt());
        assertEquals("批量设置截止时间 2 项", service.undoDescription());
        assertEquals(1, events.size());
        assertTrue(service.undo());
        assertNull(service.getTaskById(a.getId()).getDueAt());
        assertNull(service.getTaskById(b.getId()).getDueAt());

        assertEquals(2, service.setDueAtForTasks(Arrays.asList(a.getId(), b.getId()), due));
        int eventsAfterSet = events.size();
        assertEquals(0, service.setDueAtForTasks(Arrays.asList(a.getId(), b.getId()), due));
        assertEquals(eventsAfterSet, events.size());
        assertEquals(2, service.setDueAtForTasks(Arrays.asList(a.getId(), b.getId()), null));
        assertNull(service.getTaskById(a.getId()).getDueAt());
        assertNull(service.getTaskById(b.getId()).getDueAt());
    }

    @Test
    void addTagToTasksNormalizesTagAndSkipsTasksThatAlreadyHaveIt() throws Exception {
        Task a = service.addTask(details("甲", null));
        Task b = service.addTask(details("乙", null));
        Task c = service.addTask(details("丙", null, Priority.MEDIUM,
                Recurrence.NONE, Collections.singletonList("urgent")));
        events.clear();

        int changed = service.addTagToTasks(Arrays.asList(a.getId(), b.getId(),
                c.getId(), 999999), "  #UrGent ");

        assertEquals(2, changed);
        assertTrue(service.getTaskById(a.getId()).getTags().contains("urgent"));
        assertTrue(service.getTaskById(b.getId()).getTags().contains("urgent"));
        assertEquals(Collections.singletonList("urgent"),
                service.getTaskById(c.getId()).getTags());
        assertEquals("批量添加标签 2 项", service.undoDescription());
        assertEquals(1, events.size());
        assertTrue(service.undo());
        assertFalse(service.getTaskById(a.getId()).getTags().contains("urgent"));
        assertTrue(service.getTaskById(c.getId()).getTags().contains("urgent"));

        int before = events.size();
        assertThrows(TaskValidationException.class, () -> service.addTagToTasks(
                Collections.singletonList(a.getId()), "   "));
        assertEquals(before, events.size());
    }

    @Test
    void batchEditsAreAtomicWhenOneTargetFailsValidation() throws Exception {
        List<String> fifteen = new ArrayList<String>();
        for (int i = 1; i <= 15; i++) {
            fifteen.add("t" + i);
        }
        LocalDateTime due = NOW.plusDays(2);
        Task fullTags = service.addTask(details("标签满", null, Priority.MEDIUM,
                Recurrence.NONE, fifteen));
        Task ordinary = service.addTask(details("普通", null, Priority.MEDIUM,
                Recurrence.NONE, null));
        Task recurring = service.addTask(details("每日", NOW.plusDays(4),
                Priority.MEDIUM, Recurrence.DAILY, null));
        Task withDue = service.addTask(details("有期限", due));
        List<Task> before = new ArrayList<Task>(service.getAllTasks());
        String beforeUndo = service.undoDescription();
        events.clear();

        assertThrows(TaskValidationException.class, () -> service.addTagToTasks(
                Arrays.asList(ordinary.getId(), fullTags.getId()), "overflow"));
        assertThrows(TaskValidationException.class, () -> service.setDueAtForTasks(
                Arrays.asList(withDue.getId(), recurring.getId()), null));

        assertEquals(before, service.getAllTasks());
        assertEquals(0, events.size());
        assertEquals(beforeUndo, service.undoDescription());
    }

    @Test
    void emptySelectionIsANoOp() throws Exception {
        service.addTask(details("保留", null));
        events.clear();
        String beforeUndo = service.undoDescription();

        assertEquals(0, service.completeTasks(Collections.<Integer>emptyList()));
        assertEquals(0, service.deleteTasks(Collections.<Integer>emptyList()));
        assertEquals(0, service.setPriorityForTasks(Collections.<Integer>emptyList(),
                Priority.HIGH));
        assertEquals(0, service.setDueAtForTasks(Collections.<Integer>emptyList(), NOW));
        assertEquals(0, service.addTagToTasks(Collections.<Integer>emptyList(), "tag"));

        assertEquals(0, events.size());
        assertEquals(beforeUndo, service.undoDescription());
    }

    private TaskChangeSet lastEvent() {
        return events.get(events.size() - 1);
    }

    private TaskDetails details(String title, LocalDateTime dueAt) {
        return details(title, dueAt, Priority.MEDIUM, Recurrence.NONE, null);
    }

    private TaskDetails details(String title, LocalDateTime dueAt, Priority priority,
                                Recurrence recurrence, List<String> tags) {
        return new TaskDetails(title, "", priority, "学习", dueAt,
                null, tags, recurrence, 0);
    }

    private Clock fixedClock() {
        return Clock.fixed(NOW.atZone(ZONE).toInstant(), ZONE);
    }
}
