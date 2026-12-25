package todolist.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import todolist.model.FocusSession;
import todolist.model.Task;
import todolist.storage.InMemoryTaskRepository;

class WeeklyReviewTest {

    private static final ZoneId ZONE = ZoneId.systemDefault();
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 25, 12, 0);
    private TaskService service;

    @BeforeEach
    void setUp() throws Exception {
        List<Task> tasks = Arrays.asList(
                completed(1, "周一完成", LocalDateTime.of(2026, 12, 21, 0, 0), 30, false),
                completed(2, "周日完成", LocalDateTime.of(2026, 12, 27, 23, 59), 20, false),
                completed(3, "上周完成", LocalDateTime.of(2026, 12, 20, 23, 59), 100, false),
                completed(4, "下周完成", LocalDateTime.of(2026, 12, 28, 0, 0), 100, false),
                completed(5, "无预计", LocalDateTime.of(2026, 12, 23, 10, 0), 0, false),
                completed(6, "已删除", LocalDateTime.of(2026, 12, 24, 10, 0), 100, true),
                completed(7, "无完成时间", null, 100, false),
                new Task.Builder(8).title("还没完成")
                        .dueAt(LocalDateTime.of(2026, 12, 26, 9, 0)).build());
        service = new TaskService(new InMemoryTaskRepository().seed(tasks),
                Clock.fixed(NOW.atZone(ZONE).toInstant(), ZONE));
    }

    @AfterEach
    void tearDown() {
        service.shutdown();
    }

    @Test
    void usesMondayToNextMondayHalfOpenWindowAndSummarizesCompletedTasks() {
        List<FocusSession> sessions = Arrays.asList(
                session(1500, LocalDateTime.of(2026, 12, 21, 9, 0)),
                session(3600, LocalDateTime.of(2026, 12, 27, 23, 0)),
                session(1200, LocalDateTime.of(2026, 12, 20, 23, 55)),
                session(600, LocalDateTime.of(2026, 12, 28, 0, 0)));

        WeeklyReview review = WeeklyReview.of(service, sessions, NOW);

        assertEquals(LocalDate.of(2026, 12, 21), review.getWeekStart());
        assertEquals(LocalDate.of(2026, 12, 28), review.getWeekEndExclusive());
        assertEquals(3, review.getCompletedCount());
        assertEquals(50, review.getEstimatedMinutes());
        assertEquals(2, review.getFocusSessionCount());
        assertEquals(5100, review.getFocusSeconds());
        assertEquals(85, review.getFocusMinutes());
        assertEquals(35, review.getDeltaMinutes());
        assertEquals(1, review.getCompletedByDay()[0]);
        assertEquals(1, review.getCompletedByDay()[6]);
        assertEquals(1500, review.getFocusSecondsByDay()[0]);
        assertEquals(3600, review.getFocusSecondsByDay()[6]);
        assertTrue(review.getCompletedTasks().size() == 3);
        assertEquals("周一完成", review.getCompletedTasks().get(0).getTitle());
    }

    @Test
    void emptyWeekHasZeroesAndNoCompletedTasks() {
        WeeklyReview review = WeeklyReview.of(service, Collections.<FocusSession>emptyList(),
                LocalDateTime.of(2027, 1, 6, 12, 0));
        assertEquals(0, review.getCompletedCount());
        assertEquals(0, review.getFocusSessionCount());
        assertEquals(0, review.getFocusSeconds());
        assertTrue(review.getCompletedTasks().isEmpty());
        assertEquals(7, review.getCompletedByDay().length);
    }

    private static Task completed(int id, String title, LocalDateTime completedAt,
                                  int estimatedMinutes, boolean deleted) {
        Task.Builder builder = new Task.Builder(id).title(title)
                .completed(completedAt != null).completedAt(completedAt)
                .estimatedMinutes(estimatedMinutes);
        if (deleted) {
            builder.deleted(true).deletedAt(LocalDateTime.of(2026, 12, 25, 8, 0));
        }
        return builder.build();
    }

    private static FocusSession session(int seconds, LocalDateTime startedAt) {
        return new FocusSession(0, "自由专注", seconds, seconds,
                startedAt, startedAt.plusSeconds(seconds));
    }
}
