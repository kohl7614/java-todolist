package todolist.filter;

import todolist.model.Task;

/**
 * 分类筛选器：只保留指定分类（工作/学习/生活/其他）的任务。
 */
public class CategoryFilter extends TaskFilter {

    private final String category;

    public CategoryFilter(String category) {
        this.category = category;
    }

    @Override
    public boolean accept(Task task) {
        return category == null || task.getCategory().equals(category);
    }

    @Override
    public String description() {
        return category == null ? "全部分类" : "分类：" + category;
    }
}
