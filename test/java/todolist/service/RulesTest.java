package todolist.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import org.junit.jupiter.api.Test;

import todolist.filter.KeywordFilter;
import todolist.filter.TodayFilter;
import todolist.model.Priority;
import todolist.model.Task;

class RulesTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 25, 10, 0);

    @Test
    void todayFilterUsesLocalDateAndExcludesDoneDeletedAndNoDue() {
        Task today = task(1, Priority.MEDIUM, NOW.withHour(23).withMinute(59));
        Task overdue = task(2, Priority.LOW, NOW.minusDays(2));
        Task tomorrow = task(3, Priority.HIGH, NOW.plusDays(1));
        Task done = task(4, Priority.HIGH, NOW).withCompleted(true, NOW);
        Task deleted = task(5, Priority.HIGH, NOW).withDeleted(true, NOW);
        Task noDue = task(6, Priority.HIGH, null);
        TodayFilter filter = new TodayFilter(LocalDate.of(2026, 12, 25));
        assertTrue(filter.accept(today));
        assertTrue(filter.accept(overdue));
        assertFalse(filter.accept(tomorrow));
        assertFalse(filter.accept(done));
        assertFalse(filter.accept(deleted));
        assertFalse(filter.accept(noDue));

        // At local 00:30 on Dec 26, UTC is still Dec 25. The local date must win.
        Clock localClock = Clock.fixed(LocalDateTime.of(2026, 12, 26, 0, 30)
                .atZone(ZoneId.of("Pacific/Kiritimati")).toInstant(),
                ZoneId.of("Pacific/Kiritimati"));
        Task dueTodayLocal = task(7, Priority.MEDIUM, LocalDateTime.of(2026, 12, 26, 1, 0));
        Task dueUtcButTomorrow = task(8, Priority.MEDIUM, LocalDateTime.of(2026, 12, 27, 1, 0));
        TodayFilter clockFilter = new TodayFilter(localClock);
        assertTrue(clockFilter.accept(dueTodayLocal));
        assertFalse(clockFilter.accept(dueUtcButTomorrow));
        assertTrue(LocalDate.of(2026, 12, 25).equals(
                localClock.instant().atZone(ZoneId.of("UTC")).toLocalDate()));
    }

    @Test
    void focusScoreUsesPriorityUrgencyEstimateAndExpectedOrder() {
        Task highOverdueQuick = task(1, Priority.HIGH, NOW.minusHours(1)).toBuilder()
                .estimatedMinutes(15).build();
        Task highOverdue = task(2, Priority.HIGH, NOW.minusHours(2));
        Task mediumOverdue = task(3, Priority.MEDIUM, NOW.minusDays(1));
        Task highLaterToday = task(4, Priority.HIGH, NOW.plusHours(1)).toBuilder()
                .estimatedMinutes(30).build();
        Task lowLaterToday = task(5, Priority.LOW, NOW.withHour(23));
        Task highTomorrow = task(6, Priority.HIGH, NOW.plusDays(1));
        Task done = task(7, Priority.HIGH, NOW.minusDays(1)).withCompleted(true, NOW);
        Task deleted = task(8, Priority.HIGH, NOW.minusDays(1)).withDeleted(true, NOW);
        List<Task> input = Arrays.asList(highTomorrow, lowLaterToday, highOverdue,
                done, highLaterToday, deleted, highOverdueQuick, mediumOverdue);

        assertEquals(85, FocusPlanner.score(highOverdueQuick, NOW).getScore());
        assertEquals(80, FocusPlanner.score(highOverdue, NOW).getScore());
        assertEquals(68, FocusPlanner.score(mediumOverdue, NOW).getScore());
        assertEquals(67, FocusPlanner.score(highLaterToday, NOW).getScore());
        assertEquals(43, FocusPlanner.score(lowLaterToday, NOW).getScore());
        FocusScore score = FocusPlanner.score(highOverdueQuick, NOW);
        assertTrue(score.getReason().contains("已逾期"), score.getReason());
        assertTrue(score.getReason().contains("高优先级"), score.getReason());
        assertTrue(score.getReason().contains("15"), score.getReason());

        List<FocusScore> ranked = FocusPlanner.rank(input, NOW);
        assertEquals(5, ranked.size());
        assertEquals(Arrays.asList(1, 2, 3, 4, 5), ids(ranked));
        assertEquals(highOverdueQuick, ranked.get(0).getTask());
        assertEquals(highOverdue, ranked.get(1).getTask());
    }

    @Test
    void focusComparatorBreaksTiesByDueThenPriorityThenCreationThenId() {
        Task later = task(9, Priority.MEDIUM, NOW.plusHours(2)).toBuilder()
                .createdAt(LocalDateTime.of(2026, 12, 1, 9, 0)).build();
        Task earlierSameScore = task(3, Priority.MEDIUM, NOW.plusHours(1)).toBuilder()
                .createdAt(LocalDateTime.of(2026, 12, 1, 9, 0)).build();
        Task earlierId = new Task.Builder(2).title("更小 id").priority(Priority.MEDIUM)
                .dueAt(NOW.plusHours(1)).createdAt(LocalDateTime.of(2026, 12, 1, 9, 0)).build();
        Task duplicateId = task(3, Priority.MEDIUM, NOW.plusHours(1)).toBuilder()
                .createdAt(LocalDateTime.of(2026, 12, 1, 9, 0))
                .title("另一个同分任务").build();
        List<Task> sorted = new ArrayList<Task>(Arrays.asList(later, duplicateId, earlierId));
        Collections.sort(sorted, FocusPlanner.comparator(NOW));
        assertEquals(53, FocusPlanner.score(later, NOW).getScore());
        assertTrue(FocusPlanner.comparator(NOW).compare(earlierId, duplicateId) < 0);
        assertTrue(FocusPlanner.comparator(NOW).compare(earlierSameScore, later) < 0);
        assertEquals(2, sorted.get(0).getId());
    }

    @Test
    void quadrantsCoverFourCellsAndIgnoreDoneDeleted() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 25, 10, 0);
        assertEquals(Quadrant.URGENT_IMPORTANT,
                QuadrantClassifier.of(task(1, Priority.HIGH, now.plusHours(2)), now));
        assertEquals(Quadrant.IMPORTANT_NOT_URGENT,
                QuadrantClassifier.of(task(2, Priority.HIGH, now.plusDays(1)), now));
        assertEquals(Quadrant.URGENT_NOT_IMPORTANT,
                QuadrantClassifier.of(task(3, Priority.MEDIUM, now.minusDays(1)), now));
        assertEquals(Quadrant.NEITHER,
                QuadrantClassifier.of(task(4, Priority.LOW, null), now));
        assertNull(QuadrantClassifier.of(
                task(5, Priority.HIGH, now).withCompleted(true, now), now));
        assertNull(QuadrantClassifier.of(
                task(6, Priority.HIGH, now).withDeleted(true, now), now));
    }

    @Test
    void sevenDayTrendUsesCompletionLocalDateAndExcludesDeletedOrUnknown() {
        LocalDate today = LocalDate.of(2026, 12, 25);
        List<Task> tasks = new ArrayList<Task>();
        tasks.add(completedTask(1, today, false));
        tasks.add(completedTask(2, today, false));
        tasks.add(completedTask(3, today.minusDays(1), false));
        tasks.add(completedTask(4, today.minusDays(6), false));
        tasks.add(completedTask(5, today.minusDays(7), false));
        tasks.add(completedTask(6, today, true));
        tasks.add(new Task.Builder(7).title("unknown completion")
                .completed(true).createdAt(NOW).completedAt(null).build());
        tasks.add(new Task.Builder(8).title("never done").dueAt(NOW).build());

        CompletionTrend trend = CompletionTrend.lastDays(tasks, 7, today);
        assertEquals(7, trend.getDays().size());
        assertEquals(today.minusDays(6), trend.getDays().get(0).getDate());
        assertEquals(today, trend.getDays().get(6).getDate());
        assertEquals(2, trend.getDays().get(6).getCount());
        assertEquals(1, trend.getDays().get(5).getCount());
        assertEquals(1, trend.getDays().get(0).getCount());
        assertEquals(4, trend.getTotal());
        assertEquals(2, trend.getMaxCount());
    }

    @Test
    void keywordFilterAlsoMatchesTagsCaseInsensitively() {
        Task task = new Task.Builder(1).title("普通标题").note("普通备注")
                .tags(Arrays.asList("work", "学习")).build();
        assertTrue(new KeywordFilter("WORK").accept(task));
        assertTrue(new KeywordFilter("学习").accept(task));
        assertTrue(new KeywordFilter("普通备注").accept(task));
        assertFalse(new KeywordFilter("不存在").accept(task));
    }

    @Test
    void serviceTrendUsesInjectedClock() throws Exception {
        Clock clock = Clock.fixed(NOW.atZone(ZONE).toInstant(), ZONE);
        TaskService service = new TaskService(new todolist.storage.InMemoryTaskRepository(), clock);
        try {
            Task task = service.addTask(new todolist.model.TaskDetails("今天完成", "", Priority.MEDIUM,
                    "学习", NOW, null, null, null, 0));
            service.toggleComplete(task.getId());
            CompletionTrend trend = service.completionTrend(7);
            assertEquals(1, trend.getDays().get(6).getCount());
            assertEquals(1, trend.getTotal());
        } finally {
            service.shutdown();
        }
    }

    @Test
    void serviceStatisticsOverdueUsesInjectedClock() throws Exception {
        Clock clock = Clock.fixed(NOW.atZone(ZONE).toInstant(), ZONE);
        TaskService service = new TaskService(new todolist.storage.InMemoryTaskRepository(), clock);
        try {
            service.addTask(new todolist.model.TaskDetails("已经过期", "", Priority.MEDIUM,
                    "学习", NOW.minusHours(1), null, null, null, 0));
            service.addTask(new todolist.model.TaskDetails("今天稍后", "", Priority.MEDIUM,
                    "学习", NOW.plusHours(3), null, null, null, 0));
            TaskStats stats = service.statistics();
            assertEquals(1, stats.getOverdueCount());
        } finally {
            service.shutdown();
        }
    }

    private static List<Integer> ids(List<FocusScore> scores) {
        List<Integer> ids = new ArrayList<Integer>();
        for (FocusScore score : scores) {
            ids.add(Integer.valueOf(score.getTask().getId()));
        }
        return ids;
    }

    private static Task task(int id, Priority priority, LocalDateTime dueAt) {
        return new Task.Builder(id).title("任务" + id).priority(priority).dueAt(dueAt)
                .createdAt(NOW.minusHours(1)).build();
    }

    private static Task completedTask(int id, LocalDate day, boolean deleted) {
        return new Task.Builder(id).title("完成" + id).completed(true)
                .completedAt(day.atTime(10, 0)).deleted(deleted)
                .deletedAt(deleted ? day.atTime(11, 0) : null).build();
    }
}
