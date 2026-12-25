package todolist.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Comparator;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import todolist.filter.StatusFilter;
import todolist.model.Priority;
import todolist.model.Recurrence;
import todolist.model.Task;
import todolist.model.TaskDetails;
import todolist.service.TaskService;
import todolist.storage.InMemoryTaskRepository;

class TaskListPanelSelectionTest {

    private static final ZoneId ZONE = ZoneId.systemDefault();
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 25, 10, 0);

    @Test
    void selectionIsLimitedToVisibleTasksAndClearsWhenFilterChanges() throws Exception {
        TaskService service = new TaskService(new InMemoryTaskRepository(), fixedClock());
        try {
            Task first = service.addTask(details("第一项"));
            Task second = service.addTask(details("第二项"));
            TaskListPanel panel = new TaskListPanel(null, service);
            service.addChangeListener(panel);
            final AtomicInteger selectionEvents = new AtomicInteger();
            panel.setSelectionChangedListener(new Runnable() {
                @Override
                public void run() {
                    selectionEvents.incrementAndGet();
                }
            });

            assertFalse(panel.isSelectionMode());
            assertEquals(2, panel.getVisibleCount());
            assertTrue(panel.getSelectedTaskIds().isEmpty());

            panel.setSelectionMode(true);
            panel.selectAllVisible();
            assertEquals(2, panel.getSelectedCount());
            assertTrue(panel.areAllVisibleSelected());
            assertTrue(selectionEvents.get() >= 1);
            assertEquals(Arrays.asList(first.getId(), second.getId()),
                    panel.getSelectedTaskIds());

            panel.setSortComparator(new Comparator<Task>() {
                @Override
                public int compare(Task a, Task b) {
                    return Integer.compare(b.getId(), a.getId());
                }
            });
            assertEquals(2, panel.getSelectedCount());
            assertTrue(panel.areAllVisibleSelected());

            service.removeTask(first.getId());
            assertEquals(1, panel.getVisibleCount());
            assertEquals(1, panel.getSelectedCount());
            assertTrue(panel.getSelectedTaskIds().contains(Integer.valueOf(second.getId())));

            panel.applyFilter(new StatusFilter(Boolean.TRUE), "已完成");
            assertEquals(0, panel.getVisibleCount());
            assertEquals(0, panel.getSelectedCount());
            assertFalse(panel.areAllVisibleSelected());

            panel.setSelectionMode(false);
            assertEquals(0, panel.getSelectedCount());
        } finally {
            service.shutdown();
        }
    }

    private static TaskDetails details(String title) {
        return new TaskDetails(title, "", Priority.MEDIUM, "学习", null,
                null, null, Recurrence.NONE, 0);
    }

    private static Clock fixedClock() {
        return Clock.fixed(NOW.atZone(ZONE).toInstant(), ZONE);
    }
}
