package todolist.service;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.time.LocalDateTime;

import todolist.model.Priority;
import todolist.model.Task;

/**
 * 任务统计结果类。
 * <p>把「统计」这一业务的计算结果封装成独立的值对象，界面只负责
 * 展示，计算规则集中在 {@link TaskService#statistics()} 中，职责单一。</p>
 */
public class TaskStats {

    private final List<Task> allTasks;
    private final LocalDateTime now;

    public TaskStats(List<Task> allTasks) {
        this(allTasks, LocalDateTime.now());
    }

    public TaskStats(List<Task> allTasks, LocalDateTime now) {
        this.allTasks = allTasks;
        this.now = now;
    }

    public int getTotal() {
        return allTasks.size();
    }

    public int getDoneCount() {
        return countBy(true);
    }

    public int getTodoCount() {
        return countBy(false);
    }

    /** 已逾期（未完成且已过截止日期）的任务数量 */
    public int getOverdueCount() {
        int n = 0;
        for (Task t : allTasks) {
            if (t.isOverdue(now)) {
                n++;
            }
        }
        return n;
    }

    /** 完成率（0.0 ~ 1.0）；没有任务时返回 0 */
    public double getCompletionRate() {
        return getTotal() == 0 ? 0.0 : (double) getDoneCount() / getTotal();
    }

    /** 各优先级的任务数量分布，key 顺序固定为 高/中/低 */
    public Map<Priority, Integer> getPriorityCounts() {
        Map<Priority, Integer> map = new LinkedHashMap<Priority, Integer>();
        for (Priority p : Priority.values()) {
            int n = 0;
            for (Task t : allTasks) {
                if (t.getPriority() == p) {
                    n++;
                }
            }
            map.put(p, n);
        }
        return map;
    }

    /** 各分类的任务数量分布，按出现顺序排列 */
    public Map<String, Integer> getCategoryCounts() {
        Map<String, Integer> map = new LinkedHashMap<String, Integer>();
        for (Task t : allTasks) {
            Integer n = map.get(t.getCategory());
            map.put(t.getCategory(), n == null ? 1 : n + 1);
        }
        return map;
    }

    private int countBy(boolean completed) {
        int n = 0;
        for (Task t : allTasks) {
            if (t.isCompleted() == completed) {
                n++;
            }
        }
        return n;
    }

    /** 只读视图：全部任务（供界面绘制明细列表用） */
    public List<Task> getAllTasks() {
        return Collections.unmodifiableList(allTasks);
    }
}
