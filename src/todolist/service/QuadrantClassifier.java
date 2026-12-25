package todolist.service;

import java.time.LocalDateTime;

import todolist.model.Priority;
import todolist.model.Task;

/**
 * 重要 = 高优先级；紧急 = 未完成且截止日期不晚于今天。
 */
public final class QuadrantClassifier {

    private QuadrantClassifier() {
    }

    public static Quadrant of(Task task, LocalDateTime now) {
        if (task == null || task.isCompleted() || task.isDeleted()) {
            return null;
        }
        boolean important = task.getPriority() == Priority.HIGH;
        boolean urgent = task.getDueAt() != null
                && !task.getDueAt().toLocalDate().isAfter(now.toLocalDate());
        if (important && urgent) {
            return Quadrant.URGENT_IMPORTANT;
        }
        if (important) {
            return Quadrant.IMPORTANT_NOT_URGENT;
        }
        if (urgent) {
            return Quadrant.URGENT_NOT_IMPORTANT;
        }
        return Quadrant.NEITHER;
    }
}
