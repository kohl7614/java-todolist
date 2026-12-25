package todolist.model;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * v2.4 高级重复规则：频率、间隔、每周星期（ISO 1=周一 … 7=周日）与重复截止日期。
 * 旧的无参数重复仍可用 {@link #simple(Recurrence)} 表示。
 */
public final class RecurrenceRule {

    public static final int MAX_INTERVAL = 365;
    private static final String[] WEEKDAY_LABELS = {
            "", "周一", "周二", "周三", "周四", "周五", "周六", "周日"
    };

    private final Recurrence frequency;
    private final int interval;
    private final List<Integer> weekdays;
    private final LocalDate until;

    private RecurrenceRule(Recurrence frequency, int interval, List<Integer> weekdays,
                           LocalDate until) {
        this.frequency = frequency == null ? Recurrence.NONE : frequency;
        this.interval = interval;
        List<Integer> cleaned = new ArrayList<Integer>();
        if (weekdays != null) {
            for (Integer weekday : weekdays) {
                if (weekday != null && !cleaned.contains(weekday)) {
                    cleaned.add(weekday);
                }
            }
        }
        Collections.sort(cleaned);
        this.weekdays = Collections.unmodifiableList(cleaned);
        this.until = until;
    }

    public static RecurrenceRule simple(Recurrence frequency) {
        return new RecurrenceRule(frequency, 1, Collections.<Integer>emptyList(), null);
    }

    public static RecurrenceRule of(Recurrence frequency, int interval,
                                    List<Integer> weekdays, LocalDate until) {
        return new RecurrenceRule(frequency, interval, weekdays, until);
    }

    public Recurrence getFrequency() {
        return frequency;
    }

    public int getInterval() {
        return interval;
    }

    public List<Integer> getWeekdays() {
        return weekdays;
    }

    public LocalDate getUntil() {
        return until;
    }

    public boolean repeats() {
        return frequency != Recurrence.NONE;
    }

    /**
     * 计算严格晚于 current 的下一次截止时刻；已经超过 until 时返回 null。
     */
    public LocalDateTime next(LocalDateTime current) {
        if (current == null || frequency == Recurrence.NONE || interval < 1) {
            return null;
        }
        LocalDateTime next;
        switch (frequency) {
            case DAILY:
                next = current.plusDays(interval);
                break;
            case WEEKLY:
                next = nextWeekly(current);
                break;
            case MONTHLY:
                next = addMonths(current, interval);
                break;
            case YEARLY:
                next = addMonths(current, (long) interval * 12L);
                break;
            default:
                return null;
        }
        if (next == null) {
            return null;
        }
        if (until != null && next.toLocalDate().isAfter(until)) {
            return null;
        }
        return next;
    }

    private LocalDateTime nextWeekly(LocalDateTime current) {
        if (weekdays.isEmpty()) {
            return current.plusWeeks(interval);
        }
        LocalDate anchorMonday = current.toLocalDate()
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate candidate = current.toLocalDate().plusDays(1);
        int limit = interval * 7 + 7;
        for (int i = 0; i < limit; i++, candidate = candidate.plusDays(1)) {
            if (!weekdays.contains(Integer.valueOf(candidate.getDayOfWeek().getValue()))) {
                continue;
            }
            LocalDate candidateMonday = candidate
                    .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            long weeks = ChronoUnit.WEEKS.between(anchorMonday, candidateMonday);
            if (Math.floorMod(weeks, (long) interval) == 0L) {
                return candidate.atTime(current.toLocalTime());
            }
        }
        return null;
    }

    private static LocalDateTime addMonths(LocalDateTime current, long months) {
        YearMonth target = YearMonth.from(current).plusMonths(months);
        int day = Math.min(current.getDayOfMonth(), target.lengthOfMonth());
        return LocalDateTime.of(target.atDay(day), current.toLocalTime());
    }

    /**
     * 给界面和任务卡片使用的可读描述，如“每 2 周 周一、周三（至 2027-01-31）”。
     */
    public String describe() {
        if (frequency == Recurrence.NONE) {
            return "不重复";
        }
        String base;
        switch (frequency) {
            case DAILY:
                base = interval == 1 ? "每天" : "每 " + interval + " 天";
                break;
            case WEEKLY:
                base = interval == 1 ? "每周" : "每 " + interval + " 周";
                if (!weekdays.isEmpty()) {
                    String joined = weekdayList(weekdays);
                    if (weekdays.size() == 1 && interval == 1) {
                        base += joined.substring(1);
                    } else {
                        base += " " + joined;
                    }
                }
                break;
            case MONTHLY:
                base = interval == 1 ? "每月" : "每 " + interval + " 个月";
                break;
            case YEARLY:
                base = interval == 1 ? "每年" : "每 " + interval + " 年";
                break;
            default:
                base = frequency.getLabel();
                break;
        }
        if (until != null) {
            base += "（至 " + until + "）";
        }
        return base;
    }

    public static String weekdayLabel(int isoWeekday) {
        return isoWeekday >= 1 && isoWeekday < WEEKDAY_LABELS.length
                ? WEEKDAY_LABELS[isoWeekday] : "";
    }

    private static String weekdayList(List<Integer> values) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                sb.append("、");
            }
            sb.append(weekdayLabel(values.get(i).intValue()));
        }
        return sb.toString();
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof RecurrenceRule)) {
            return false;
        }
        RecurrenceRule that = (RecurrenceRule) other;
        return interval == that.interval
                && frequency == that.frequency
                && Objects.equals(weekdays, that.weekdays)
                && Objects.equals(until, that.until);
    }

    @Override
    public int hashCode() {
        return Objects.hash(frequency, Integer.valueOf(interval), weekdays, until);
    }

    @Override
    public String toString() {
        return describe();
    }
}
