package todolist.ui;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.awt.Component;
import java.awt.Container;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import todolist.model.Priority;
import todolist.model.Task;
import todolist.model.TaskDetails;
import todolist.service.TaskService;
import todolist.storage.InMemoryTaskRepository;

class QuadrantPanelReuseTest {

    @Test
    void unrelatedEditKeepsTheUnchangedQuadrantCardInstance() throws Exception {
        final ZoneId zone = ZoneId.systemDefault();
        final LocalDateTime now = LocalDateTime.of(2026, 12, 25, 10, 0);
        final Clock clock = Clock.fixed(now.atZone(zone).toInstant(), zone);
        final TaskService service = new TaskService(new InMemoryTaskRepository(), clock);
        try {
            final Task first = service.addTask(details("保持不变的任务", now.plusDays(1)));
            final Task second = service.addTask(details("将被编辑的任务", now.plusDays(1)));
            final QuadrantPanel[] panelBox = new QuadrantPanel[1];
            final TaskCardPanel[] cardsBefore = new TaskCardPanel[2];
            SwingUtilities.invokeAndWait(new Runnable() {
                @Override
                public void run() {
                    panelBox[0] = new QuadrantPanel(null, service);
                    service.addChangeListener(panelBox[0]);
                    cardsBefore[0] = findCard(panelBox[0], first.getId());
                    cardsBefore[1] = findCard(panelBox[0], second.getId());
                }
            });
            assertNotNull(cardsBefore[0]);
            assertNotNull(cardsBefore[1]);

            SwingUtilities.invokeAndWait(new Runnable() {
                @Override
                public void run() {
                    try {
                        service.editTask(second.getId(),
                                details("编辑后的任务", now.plusDays(1)));
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                }
            });

            final TaskCardPanel[] cardsAfter = new TaskCardPanel[2];
            SwingUtilities.invokeAndWait(new Runnable() {
                @Override
                public void run() {
                    cardsAfter[0] = findCard(panelBox[0], first.getId());
                    cardsAfter[1] = findCard(panelBox[0], second.getId());
                }
            });
            assertSame(cardsBefore[0], cardsAfter[0],
                    "没有变化的卡片必须复用");
            assertNotSame(cardsBefore[1], cardsAfter[1],
                    "内容变化的卡片必须替换");
            service.removeChangeListener(panelBox[0]);
        } finally {
            service.shutdown();
        }
    }

    private static TaskCardPanel findCard(Container root, int taskId) {
        for (Component component : root.getComponents()) {
            if (component instanceof TaskCardPanel
                    && ((TaskCardPanel) component).getTask().getId() == taskId) {
                return (TaskCardPanel) component;
            }
            if (component instanceof Container) {
                TaskCardPanel found = findCard((Container) component, taskId);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static TaskDetails details(String title, LocalDateTime dueAt) {
        return new TaskDetails(title, "", Priority.HIGH, "学习", dueAt,
                null, null, null, 0);
    }
}
