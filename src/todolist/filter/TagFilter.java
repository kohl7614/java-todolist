package todolist.filter;

import java.util.Locale;

import todolist.model.Task;

/**
 * 标签筛选器：按标签精确匹配，并可与其他 TaskFilter 用 and 组合。
 * 空标签相当于不过滤（与 KeywordFilter 的空值语义一致）。
 */
public class TagFilter extends TaskFilter {

    private final String tag;

    public TagFilter(String tag) {
        String value = tag == null ? "" : tag.trim();
        while (value.startsWith("#")) {
            value = value.substring(1).trim();
        }
        this.tag = value.toLowerCase(Locale.ROOT);
    }

    @Override
    public boolean accept(Task task) {
        if (tag.isEmpty()) {
            return true;
        }
        return task != null && task.getTags().contains(tag);
    }

    @Override
    public String description() {
        return tag.isEmpty() ? "全部标签" : "标签 #" + tag;
    }
}
