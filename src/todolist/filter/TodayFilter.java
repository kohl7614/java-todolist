package todolist.filter;

import java.time.Clock;
import java.time.LocalDate;

import todolist.model.Task;

/**
 * 今日聚焦候选：未完成、未删除、截止日期不晚于今天（含逾期）。
 */
public class TodayFilter extends TaskFilter {

    private final LocalDate fixedDate;
    private final Clock clock;

    public TodayFilter() {
        this(Clock.systemDefaultZone());
    }

    public TodayFilter(Clock clock) {
        this.clock = clock == null ? Clock.systemDefaultZone() : clock;
        this.fixedDate = null;
    }

    public TodayFilter(LocalDate fixedDate) {
        this.fixedDate = fixedDate;
        this.clock = null;
    }

    @Override
    public boolean accept(Task task) {
        if (task == null || task.isCompleted() || task.isDeleted() || task.getDueAt() == null) {
            return false;
        }
        LocalDate today = fixedDate != null ? fixedDate : LocalDate.now(clock);
        return !task.getDueAt().toLocalDate().isAfter(today);
    }

    @Override
    public String description() {
        return "今天到期（含逾期）";
    }
}
