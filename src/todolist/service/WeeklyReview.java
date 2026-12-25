package todolist.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import todolist.model.FocusSession;
import todolist.model.Task;

/**
 * 周复盘纯计算（周一开始，下周一 00:00 为结束的半开区间）。
 * 任务按 completedAt 归周，专注按 startedAt 归周。
 */
public final class WeeklyReview {

    private final LocalDate weekStart;
    private final LocalDate weekEndExclusive;
    private final List<Task> completedTasks;
    private final List<FocusSession> focusSessions;
    private final int estimatedMinutes;
    private final int focusSeconds;
    private final int[] completedByDay;
    private final int[] focusSecondsByDay;

    private WeeklyReview(LocalDate weekStart, LocalDate weekEndExclusive,
                         List<Task> completedTasks, List<FocusSession> focusSessions,
                         int estimatedMinutes, int focusSeconds,
                         int[] completedByDay, int[] focusSecondsByDay) {
        this.weekStart = weekStart;
        this.weekEndExclusive = weekEndExclusive;
        this.completedTasks = completedTasks;
        this.focusSessions = focusSessions;
        this.estimatedMinutes = estimatedMinutes;
        this.focusSeconds = focusSeconds;
        this.completedByDay = completedByDay;
        this.focusSecondsByDay = focusSecondsByDay;
    }

    public static WeeklyReview of(TaskService service, List<FocusSession> sessions,
                                  LocalDateTime now) {
        LocalDate start = now.toLocalDate()
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate end = start.plusDays(7);
        LocalDateTime startTime = start.atStartOfDay();
        LocalDateTime endTime = end.atStartOfDay();
        List<Task> completed = new ArrayList<Task>();
        int[] completedByDay = new int[7];
        int estimated = 0;
        for (Task task : service.getAllTasks()) {
            if (!task.isCompleted() || task.getCompletedAt() == null
                    || task.getCompletedAt().isBefore(startTime)
                    || !task.getCompletedAt().isBefore(endTime)) {
                continue;
            }
            completed.add(task);
            int index = (int) java.time.temporal.ChronoUnit.DAYS.between(
                    start, task.getCompletedAt().toLocalDate());
            if (index >= 0 && index < 7) {
                completedByDay[index]++;
            }
            estimated += Math.max(0, task.getEstimatedMinutes());
        }
        Collections.sort(completed, new Comparator<Task>() {
            @Override
            public int compare(Task a, Task b) {
                int byTime = a.getCompletedAt().compareTo(b.getCompletedAt());
                return byTime != 0 ? byTime : Integer.compare(a.getId(), b.getId());
            }
        });

        List<FocusSession> inWeek = new ArrayList<FocusSession>();
        int[] secondsByDay = new int[7];
        int totalSeconds = 0;
        if (sessions != null) {
            for (FocusSession session : sessions) {
                if (session == null || session.getStartedAt() == null
                        || session.getStartedAt().isBefore(startTime)
                        || !session.getStartedAt().isBefore(endTime)) {
                    continue;
                }
                inWeek.add(session);
                int index = (int) java.time.temporal.ChronoUnit.DAYS.between(
                        start, session.getStartedAt().toLocalDate());
                int seconds = Math.max(0, session.getFocusedSeconds());
                if (index >= 0 && index < 7) {
                    secondsByDay[index] += seconds;
                }
                totalSeconds += seconds;
            }
        }
        Collections.sort(inWeek, new Comparator<FocusSession>() {
            @Override
            public int compare(FocusSession a, FocusSession b) {
                int byTime = b.getStartedAt().compareTo(a.getStartedAt());
                return byTime;
            }
        });
        return new WeeklyReview(start, end,
                Collections.unmodifiableList(completed),
                Collections.unmodifiableList(inWeek), estimated, totalSeconds,
                completedByDay, secondsByDay);
    }

    public LocalDate getWeekStart() {
        return weekStart;
    }

    public LocalDate getWeekEndExclusive() {
        return weekEndExclusive;
    }

    public List<Task> getCompletedTasks() {
        return completedTasks;
    }

    public int getCompletedCount() {
        return completedTasks.size();
    }

    public int getEstimatedMinutes() {
        return estimatedMinutes;
    }

    public List<FocusSession> getFocusSessions() {
        return focusSessions;
    }

    public int getFocusSessionCount() {
        return focusSessions.size();
    }

    public int getFocusSeconds() {
        return focusSeconds;
    }

    public int getFocusMinutes() {
        return focusSeconds / 60;
    }

    public int getDeltaMinutes() {
        return getFocusMinutes() - estimatedMinutes;
    }

    public int[] getCompletedByDay() {
        return completedByDay.clone();
    }

    public int[] getFocusSecondsByDay() {
        return focusSecondsByDay.clone();
    }
}
