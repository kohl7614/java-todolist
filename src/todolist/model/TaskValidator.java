package todolist.model;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import todolist.exception.TaskValidationException;

/**
 * 所有新写入任务内容的统一校验/规范化入口。
 */
public final class TaskValidator {

    public static final int MAX_TITLE_LENGTH = 50;
    public static final int MAX_TAGS = 15;
    public static final int MAX_TAG_LENGTH = 20;
    public static final int MAX_SUBTASKS = 50;
    public static final int MAX_SUBTASK_LENGTH = 100;
    public static final int MAX_ESTIMATE_MINUTES = 1440;

    private TaskValidator() {
    }

    public static TaskDetails validate(TaskDetails raw) throws TaskValidationException {
        if (raw == null) {
            throw new TaskValidationException("任务内容不能为空。");
        }
        String title = raw.getTitle() == null ? "" : raw.getTitle().trim();
        if (title.isEmpty()) {
            throw new TaskValidationException("任务标题不能为空，请填写后再保存！");
        }
        if (title.length() > MAX_TITLE_LENGTH) {
            throw new TaskValidationException("任务标题不能超过 50 个字符！");
        }

        String category = raw.getCategory() == null ? "" : raw.getCategory().trim();
        if (category.isEmpty()) {
            category = "其他";
        }

        List<String> tags = normalizeTags(raw.getTags());
        List<Subtask> subtasks = normalizeSubtasks(raw.getSubtasks());
        if (raw.getEstimatedMinutes() < 0 || raw.getEstimatedMinutes() > MAX_ESTIMATE_MINUTES) {
            throw new TaskValidationException("预计耗时必须在 0 到 1440 分钟之间。");
        }
        RecurrenceRule rule = raw.getRecurrenceRule() == null
                ? RecurrenceRule.simple(raw.getRecurrence()) : raw.getRecurrenceRule();
        if (rule.getFrequency() == Recurrence.NONE) {
            rule = RecurrenceRule.simple(Recurrence.NONE);
        } else {
            if (raw.getDueAt() == null) {
                throw new TaskValidationException("重复任务必须设置截止日期。");
            }
            if (rule.getInterval() < 1 || rule.getInterval() > RecurrenceRule.MAX_INTERVAL) {
                throw new TaskValidationException("重复间隔必须在 1 到 365 之间。");
            }
            if (!rule.getWeekdays().isEmpty()) {
                if (rule.getFrequency() != Recurrence.WEEKLY) {
                    throw new TaskValidationException("只有每周重复可以指定星期。");
                }
                for (Integer weekday : rule.getWeekdays()) {
                    if (weekday == null || weekday < 1 || weekday > 7) {
                        throw new TaskValidationException("星期必须在周一到周日之间。");
                    }
                }
            }
            if (rule.getUntil() != null
                    && rule.getUntil().isBefore(raw.getDueAt().toLocalDate())) {
                throw new TaskValidationException("重复截止日期不能早于当前截止日期。");
            }
        }
        if (raw.getRemindBeforeMinutes() < 0 || raw.getRemindBeforeMinutes() > 10080) {
            throw new TaskValidationException("提前提醒必须在 0 到 10080 分钟之间。");
        }
        if (raw.getRemindBeforeMinutes() > 0 && raw.getDueAt() == null) {
            throw new TaskValidationException("设置提前提醒前，请先设置截止日期。");
        }

        return new TaskDetails(title, raw.getNote(), raw.getPriority(), category,
                raw.getDueAt(), subtasks, tags, rule, raw.getEstimatedMinutes(),
                raw.getRemindBeforeMinutes());
    }

    public static List<String> normalizeTags(List<String> rawTags)
            throws TaskValidationException {
        if (rawTags == null) {
            return java.util.Collections.emptyList();
        }
        Set<String> unique = new LinkedHashSet<String>();
        for (String raw : rawTags) {
            if (raw == null) {
                continue;
            }
            String tag = raw.trim();
            while (tag.startsWith("#")) {
                tag = tag.substring(1).trim();
            }
            if (tag.isEmpty()) {
                continue;
            }
            if (tag.length() > MAX_TAG_LENGTH) {
                throw new TaskValidationException("单个标签不能超过 20 个字符！");
            }
            unique.add(tag.toLowerCase(Locale.ROOT));
        }
        if (unique.size() > MAX_TAGS) {
            throw new TaskValidationException("最多只能添加 15 个标签。");
        }
        return java.util.Collections.unmodifiableList(new ArrayList<String>(unique));
    }

    private static List<Subtask> normalizeSubtasks(List<Subtask> rawSubtasks)
            throws TaskValidationException {
        if (rawSubtasks == null) {
            return java.util.Collections.emptyList();
        }
        if (rawSubtasks.size() > MAX_SUBTASKS) {
            throw new TaskValidationException("一个任务最多有 50 个子任务。");
        }
        List<Subtask> result = new ArrayList<Subtask>();
        for (Subtask raw : rawSubtasks) {
            if (raw == null) {
                throw new TaskValidationException("子任务内容不能为空。");
            }
            String title = raw.getTitle() == null ? "" : raw.getTitle().trim();
            if (title.isEmpty()) {
                throw new TaskValidationException("子任务标题不能为空。");
            }
            if (title.length() > MAX_SUBTASK_LENGTH) {
                throw new TaskValidationException("单个子任务不能超过 100 个字符。");
            }
            result.add(new Subtask(title, raw.isCompleted()));
        }
        return java.util.Collections.unmodifiableList(result);
    }
}
