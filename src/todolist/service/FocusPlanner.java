package todolist.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import todolist.model.Priority;
import todolist.model.Task;

/**
 * 规则版「今天先做什么」。分数与排序规则在 design spec 中固定，便于测试。
 */
public final class FocusPlanner {

    public static final int PRIORITY_HIGH = 30;
    public static final int PRIORITY_MEDIUM = 18;
    public static final int PRIORITY_LOW = 8;
    public static final int OVERDUE_BONUS = 50;
    public static final int LATER_TODAY_BONUS = 35;

    private FocusPlanner() {
    }

    public static FocusScore score(Task task, LocalDateTime now) {
        int score = 0;
        List<String> reasons = new ArrayList<String>();
        if (task.getPriority() == Priority.HIGH) {
            score += PRIORITY_HIGH;
            reasons.add("高优先级");
        } else if (task.getPriority() == Priority.MEDIUM) {
            score += PRIORITY_MEDIUM;
            reasons.add("中优先级");
        } else {
            score += PRIORITY_LOW;
            reasons.add("低优先级");
        }
        if (task.getDueAt() != null) {
            if (task.getDueAt().isBefore(now)) {
                score += OVERDUE_BONUS;
                reasons.add("已逾期");
            } else if (task.getDueAt().toLocalDate().equals(now.toLocalDate())) {
                score += LATER_TODAY_BONUS;
                reasons.add("今天到期");
            }
        }
        int minutes = task.getEstimatedMinutes();
        if (minutes > 0 && minutes <= 15) {
            score += 5;
            reasons.add(minutes + " 分钟内可完成");
        } else if (minutes > 15 && minutes <= 30) {
            score += 2;
            reasons.add("半小时内可完成");
        }
        return new FocusScore(task, score, join(reasons));
    }

    /** 仅返回今天应关注的任务（含逾期），按分数从高到低排序。 */
    public static List<FocusScore> rank(List<Task> tasks, LocalDateTime now) {
        List<FocusScore> result = new ArrayList<FocusScore>();
        for (Task task : tasks) {
            if (isTodayCandidate(task, now)) {
                result.add(score(task, now));
            }
        }
        Collections.sort(result, new Comparator<FocusScore>() {
            @Override
            public int compare(FocusScore a, FocusScore b) {
                return compareTasks(a.getTask(), b.getTask(), now);
            }
        });
        return result;
    }

    public static List<Task> rankedTasks(List<Task> tasks, LocalDateTime now) {
        List<Task> result = new ArrayList<Task>();
        for (FocusScore score : rank(tasks, now)) {
            result.add(score.getTask());
        }
        return result;
    }

    /** 供今日视图的 TaskListPanel 使用的稳定比较器。 */
    public static Comparator<Task> comparator(final LocalDateTime now) {
        return new Comparator<Task>() {
            @Override
            public int compare(Task a, Task b) {
                return compareTasks(a, b, now);
            }
        };
    }

    private static boolean isTodayCandidate(Task task, LocalDateTime now) {
        return task != null && !task.isCompleted() && !task.isDeleted()
                && task.getDueAt() != null
                && !task.getDueAt().toLocalDate().isAfter(now.toLocalDate());
    }

    private static int compareTasks(Task a, Task b, LocalDateTime now) {
        int byScore = Integer.compare(score(b, now).getScore(), score(a, now).getScore());
        if (byScore != 0) {
            return byScore;
        }
        LocalDateTime da = a.getDueAt();
        LocalDateTime db = b.getDueAt();
        if (da == null && db != null) {
            return 1;
        }
        if (da != null && db == null) {
            return -1;
        }
        if (da != null) {
            int byDue = da.compareTo(db);
            if (byDue != 0) {
                return byDue;
            }
        }
        int byPriority = Integer.compare(a.getPriority().getWeight(), b.getPriority().getWeight());
        if (byPriority != 0) {
            return byPriority;
        }
        int byCreated = a.getCreatedAt().compareTo(b.getCreatedAt());
        if (byCreated != 0) {
            return byCreated;
        }
        return Integer.compare(a.getId(), b.getId());
    }

    private static String join(List<String> parts) {
        if (parts.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(parts.get(0));
        for (int i = 1; i < parts.size(); i++) {
            sb.append(" · ").append(parts.get(i));
        }
        return sb.toString();
    }
}
