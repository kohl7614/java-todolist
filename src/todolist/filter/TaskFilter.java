package todolist.filter;

import todolist.model.Task;

/**
 * 任务筛选器的抽象父类。
 * <p>所有具体筛选规则（关键词、状态、分类……）都继承本类并实现
 * {@link #accept(Task)} 方法。业务层持有的是 TaskFilter 类型的引用，
 * 调用 accept 时自动执行到具体子类的实现——这就是多态。
 * 好处：新增一种筛选规则只需要新增一个子类，现有代码零改动，
 * 符合「开闭原则」。</p>
 */
public abstract class TaskFilter {

    /**
     * 判断任务是否被当前规则接受（返回 true 表示显示该任务）。
     *
     * @param task 待判断的任务
     * @return 是否通过筛选
     */
    public abstract boolean accept(Task task);

    /**
     * 筛选规则的描述文本，用于界面提示当前筛选条件。
     */
    public String description() {
        return getClass().getSimpleName();
    }

    /**
     * 与另一条规则做「与」组合，返回组合后的新筛选器。
     * 这里的参数类型是父类 TaskFilter，同样依赖多态工作。
     */
    public TaskFilter and(TaskFilter other) {
        java.util.List<TaskFilter> list = new java.util.ArrayList<TaskFilter>();
        list.add(this);
        list.add(other);
        return new AndFilter(list);
    }
}
