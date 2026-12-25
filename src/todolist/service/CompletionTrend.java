package todolist.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import todolist.model.Task;

/**
 * 最近 N 天（含今天）的完成数量趋势；按 completedAt 的本地日期归组。
 */
public final class CompletionTrend {

    public static final class DayCount {
        private final LocalDate date;
        private final int count;

        DayCount(LocalDate date, int count) {
            this.date = date;
            this.count = count;
        }

        public LocalDate getDate() {
            return date;
        }

        public int getCount() {
            return count;
        }
    }

    private final List<DayCount> days;

    private CompletionTrend(List<DayCount> days) {
        this.days = Collections.unmodifiableList(days);
    }

    public static CompletionTrend lastDays(List<Task> tasks, int days, LocalDate today) {
        if (days <= 0) {
            throw new IllegalArgumentException("days 必须大于 0");
        }
        LocalDate start = today.minusDays(days - 1L);
        int[] counts = new int[days];
        for (Task task : tasks) {
            if (task == null || task.isDeleted() || !task.isCompleted()
                    || task.getCompletedAt() == null) {
                continue;
            }
            LocalDate date = task.getCompletedAt().toLocalDate();
            long index = ChronoUnit.DAYS.between(start, date);
            if (index >= 0 && index < days) {
                counts[(int) index]++;
            }
        }
        List<DayCount> result = new ArrayList<DayCount>();
        for (int i = 0; i < days; i++) {
            result.add(new DayCount(start.plusDays(i), counts[i]));
        }
        return new CompletionTrend(result);
    }

    public List<DayCount> getDays() {
        return days;
    }

    public int getMaxCount() {
        int max = 0;
        for (DayCount day : days) {
            if (day.count > max) {
                max = day.count;
            }
        }
        return max;
    }

    public int getTotal() {
        int total = 0;
        for (DayCount day : days) {
            total += day.count;
        }
        return total;
    }
}
