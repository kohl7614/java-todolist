package todolist.service;

/**
 * 任务变更监听器接口（观察者模式）。
 * <p>凡是关心任务数据变化的组件（任务列表、统计面板、状态栏……）
 * 都实现本接口并注册到 TaskService。数据一旦变化，服务会逐一回调
 * 所有监听者的 onTasksChanged 方法，监听者各自刷新界面。</p>
 * <p>这样业务数据与界面完全解耦：新增一种视图只需要实现本接口，
 * 不需要修改任何已有代码。</p>
 */
public interface TaskChangeListener {

    /** 任务数据发生任何增删改后回调，实现者应刷新自身显示。 */
    void onTasksChanged();
}
