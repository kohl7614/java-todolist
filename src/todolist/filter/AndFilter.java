package todolist.filter;

import java.util.List;

import todolist.model.Task;

/**
 * 组合筛选器：内部持有若干条规则，任务必须同时满足全部规则才通过（逻辑与）。
 * <p>组合的每个元素都是父类 TaskFilter 引用，accept 调用会分派到
 * 各自子类的实现，是多态的典型应用场景。</p>
 */
public class AndFilter extends TaskFilter {

    private final List<TaskFilter> filters;

    public AndFilter(List<TaskFilter> filters) {
        this.filters = new java.util.ArrayList<TaskFilter>(filters);
    }

    @Override
    public boolean accept(Task task) {
        for (TaskFilter f : filters) {
            if (!f.accept(task)) {
                return false;
            }
        }
        return true;
    }

    @Override
    public String description() {
        StringBuilder sb = new StringBuilder();
        for (TaskFilter f : filters) {
            if (sb.length() > 0) {
                sb.append(" 且 ");
            }
            sb.append(f.description());
        }
        return sb.toString();
    }
}
