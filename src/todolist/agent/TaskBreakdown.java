package todolist.agent;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import todolist.model.Priority;
import todolist.model.Recurrence;
import todolist.model.TaskDetails;

/**
 * 思考型任务规划 Agent 生成的只读拆解计划。只有用户确认后才会映射为
 * {@link TaskDetails} 并一次性写入 TaskService。
 */
public final class TaskBreakdown {

    /** 所有由规划器创建的待办使用同一个标签，便于筛选和批量撤销。 */
    public static final String TAG = "ai计划";

    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("HH:mm");

    /** 一个可执行步骤；dueAt 表示规划时间块的结束时刻。 */
    public static final class Step {
        private final String title;
        private final String detail;
        private final int estimatedMinutes;
        private final LocalDateTime dueAt;
        private final Priority priority;
        private final String category;

        public Step(String title, String detail, int estimatedMinutes,
                    LocalDateTime dueAt, Priority priority, String category) {
            this.title = title == null ? "" : title;
            this.detail = detail == null ? "" : detail;
            this.estimatedMinutes = estimatedMinutes;
            this.dueAt = dueAt;
            this.priority = priority == null ? Priority.MEDIUM : priority;
            this.category = category == null ? "其他" : category;
        }

        public String getTitle() {
            return title;
        }

        public String getDetail() {
            return detail;
        }

        public int getEstimatedMinutes() {
            return estimatedMinutes;
        }

        public LocalDateTime getDueAt() {
            return dueAt;
        }

        public Priority getPriority() {
            return priority;
        }

        public String getCategory() {
            return category;
        }

        public LocalDateTime getStartAt() {
            return dueAt == null ? null : dueAt.minusMinutes(estimatedMinutes);
        }
    }

    private final String goal;
    private final String summary;
    private final List<Step> steps;

    public TaskBreakdown(String goal, String summary, List<Step> steps) {
        this.goal = goal == null ? "" : goal;
        this.summary = summary == null ? "" : summary;
        this.steps = Collections.unmodifiableList(new ArrayList<Step>(
                steps == null ? Collections.<Step>emptyList() : steps));
    }

    public String getGoal() {
        return goal;
    }

    public String getSummary() {
        return summary;
    }

    public List<Step> getSteps() {
        return steps;
    }

    public int getTotalEstimatedMinutes() {
        int total = 0;
        for (Step step : steps) {
            total += step.getEstimatedMinutes();
        }
        return total;
    }

    /**
     * 映射为待办内容。时间段写在 note 中，因为 v3 Task 只有截止时刻字段；
     * dueAt 就是时间块结束，开始时间 = dueAt - estimatedMinutes。
     */
    public List<TaskDetails> toTaskDetails() {
        List<TaskDetails> result = new ArrayList<TaskDetails>();
        for (Step step : steps) {
            StringBuilder note = new StringBuilder();
            note.append("AI 拆解｜目标：").append(goal);
            note.append("\n建议时段：")
                    .append(step.getStartAt().format(DATE_TIME))
                    .append("–").append(step.getDueAt().format(TIME));
            note.append("\n完成标准：").append(step.getDetail());
            result.add(new TaskDetails(step.getTitle(), note.toString(),
                    step.getPriority(), step.getCategory(), step.getDueAt(),
                    Collections.<todolist.model.Subtask>emptyList(),
                    Collections.singletonList(TAG), Recurrence.NONE,
                    step.getEstimatedMinutes()));
        }
        return Collections.unmodifiableList(result);
    }
}
