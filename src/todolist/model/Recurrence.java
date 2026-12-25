package todolist.model;

import java.time.LocalDateTime;
import java.time.YearMonth;

/**
 * 重复规则。推进时保留时分秒/纳秒，月末与闰年自动收敛到合法日期。
 */
public enum Recurrence {

    NONE("不重复"),
    DAILY("每天"),
    WEEKLY("每周"),
    MONTHLY("每月"),
    YEARLY("每年");

    private final String label;

    Recurrence(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    @Override
    public String toString() {
        return label;
    }

    /**
     * 计算下一个截止时刻；没有重复规则或当前时刻为空时返回 null。
     */
    public LocalDateTime next(LocalDateTime current) {
        if (current == null || this == NONE) {
            return null;
        }
        switch (this) {
            case DAILY:
                return current.plusDays(1);
            case WEEKLY:
                return current.plusWeeks(1);
            case MONTHLY:
                return addMonths(current, 1);
            case YEARLY:
                return addMonths(current, 12);
            default:
                return null;
        }
    }

    private static LocalDateTime addMonths(LocalDateTime current, int months) {
        YearMonth target = YearMonth.from(current).plusMonths(months);
        int day = Math.min(current.getDayOfMonth(), target.lengthOfMonth());
        return LocalDateTime.of(target.atDay(day), current.toLocalTime());
    }
}
