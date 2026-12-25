package todolist.filter;

import java.util.Locale;

import todolist.model.Task;

/**
 * 关键词筛选器：标题或备注中包含指定关键词（忽略大小写）即通过。
 */
public class KeywordFilter extends TaskFilter {

    /** 小写形式的关键词，比较时统一转小写以忽略大小写 */
    private final String keyword;

    public KeywordFilter(String keyword) {
        this.keyword = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
    }

    @Override
    public boolean accept(Task task) {
        if (keyword.isEmpty()) {
            return true;   // 空关键词相当于不筛选
        }
        if (task.getTitle().toLowerCase(Locale.ROOT).contains(keyword)
                || task.getNote().toLowerCase(Locale.ROOT).contains(keyword)) {
            return true;
        }
        for (String tag : task.getTags()) {
            if (tag.toLowerCase(Locale.ROOT).contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public String description() {
        return "关键词“" + keyword + "”";
    }
}
