package todolist.filter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.Arrays;

import org.junit.jupiter.api.Test;

import todolist.model.Task;

class TagFilterTest {

    @Test
    void matchesOnlyAnExactTagNotTitleCategoryOrSubstring() {
        Task task = new Task.Builder(1).title("学习报告").category("学习")
                .tags(Arrays.asList("work", "urgent"))
                .createdAt(LocalDateTime.of(2026, 12, 25, 8, 0)).build();

        assertTrue(new TagFilter("work").accept(task));
        assertTrue(new TagFilter("WORK").accept(task));
        assertTrue(new TagFilter("  #Urgent ").accept(task));
        assertFalse(new TagFilter("wor").accept(task));
        assertFalse(new TagFilter("学习").accept(task));
        assertFalse(new TagFilter("学习报告").accept(task));
    }

    @Test
    void blankTagAcceptsAllTasks() {
        Task plain = new Task.Builder(1).title("无标签")
                .createdAt(LocalDateTime.of(2026, 12, 25, 8, 0)).build();
        assertTrue(new TagFilter(null).accept(plain));
        assertTrue(new TagFilter("   ").accept(plain));
    }

    @Test
    void composesWithOtherFiltersUsingAnd() {
        Task target = new Task.Builder(1).title("写周报").completed(false)
                .tags(Arrays.asList("work")).createdAt(LocalDateTime.of(2026, 12, 25, 8, 0))
                .build();
        Task completed = new Task.Builder(2).title("写周报").completed(true)
                .tags(Arrays.asList("work")).createdAt(LocalDateTime.of(2026, 12, 25, 8, 0))
                .build();
        Task unrelated = new Task.Builder(3).title("买菜").completed(false)
                .tags(Arrays.asList("life")).createdAt(LocalDateTime.of(2026, 12, 25, 8, 0))
                .build();

        TaskFilter filter = new StatusFilter(Boolean.FALSE)
                .and(new TagFilter("work"))
                .and(new KeywordFilter("周报"));
        assertTrue(filter.accept(target));
        assertFalse(filter.accept(completed));
        assertFalse(filter.accept(unrelated));
    }

    @Test
    void descriptionNamesTheTag() {
        assertEquals("标签 #work", new TagFilter(" WORK ").description());
    }
}
