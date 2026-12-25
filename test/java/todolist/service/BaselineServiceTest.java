package todolist.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import todolist.exception.TaskValidationException;
import todolist.model.Priority;
import todolist.model.Task;
import todolist.storage.InMemoryTaskRepository;

class BaselineServiceTest {

    @Test
    void blankTitleIsRejectedWithoutPersisting() throws Exception {
        InMemoryTaskRepository repository = new InMemoryTaskRepository();
        TaskService service = new TaskService(repository);
        try {
            assertThrows(TaskValidationException.class, new org.junit.jupiter.api.function.Executable() {
                @Override
                public void execute() throws Throwable {
                    service.addTask("   ", "", Priority.MEDIUM, "学习", LocalDate.now());
                }
            });
            assertTrue(service.getAllTasks().isEmpty());
            assertTrue(repository.load().isEmpty());
        } finally {
            service.shutdown();
        }
    }

    @Test
    void togglePersistsBeforeShutdown() throws Exception {
        InMemoryTaskRepository repository = new InMemoryTaskRepository();
        TaskService service = new TaskService(repository);
        Task added;
        try {
            added = service.addTask("写完课程设计", "检查演示流程", Priority.HIGH, "学习",
                    LocalDate.now().plusDays(1));
            service.toggleComplete(added.getId());
        } finally {
            service.shutdown();
        }

        List<Task> loaded = repository.load();
        assertEquals(1, loaded.size());
        assertTrue(loaded.get(0).isCompleted());
        assertEquals("写完课程设计", loaded.get(0).getTitle());
    }

    @Test
    void queryUsesFilterPolymorphism() throws Exception {
        TaskService service = new TaskService(new InMemoryTaskRepository());
        try {
            service.addTask("工作项", "", Priority.MEDIUM, "工作", LocalDate.now());
            service.addTask("学习项", "", Priority.MEDIUM, "学习", LocalDate.now());
            assertEquals(1, service.query(new todolist.filter.CategoryFilter("学习")).size());
            assertEquals("学习项",
                    service.query(new todolist.filter.CategoryFilter("学习")).get(0).getTitle());
        } finally {
            service.shutdown();
        }
    }
}
