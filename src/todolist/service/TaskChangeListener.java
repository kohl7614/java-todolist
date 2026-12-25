package todolist.service;

/**
 * 任务变更监听器接口（观察者模式）。
 * <p>每次回调都带一次操作的前后差异与撤销/重做来源。界面可据此只替换
 * 发生变化的卡片；排序位置需要重新查询即可。</p>
 */
public interface TaskChangeListener {

    /** 任务数据发生变化后回调。 */
    void onTasksChanged(TaskChangeSet changes);
}
