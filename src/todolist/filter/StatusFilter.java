package todolist.filter;

import todolist.model.Task;

/**
 * 完成状态筛选器：按「已完成 / 未完成」过滤任务。
 * 传入 null 表示不区分状态（全部任务视图使用）。
 */
public class StatusFilter extends TaskFilter {

    /** null=不过滤；true=只看已完成；false=只看待办 */
    private final Boolean completed;

    public StatusFilter(Boolean completed) {
        this.completed = completed;
    }

    @Override
    public boolean accept(Task task) {
        return completed == null || task.isCompleted() == completed;
    }

    @Override
    public String description() {
        if (completed == null) {
            return "全部状态";
        }
        return completed ? "仅已完成" : "仅待办";
    }
}
