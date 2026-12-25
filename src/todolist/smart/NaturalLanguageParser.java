package todolist.smart;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import todolist.model.Priority;
import todolist.model.Recurrence;

/**
 * 规则版中文一句话解析：日期/时刻/优先级/标签/分类/预计耗时/重复。
 * 纯 JDK、无需网络，可被以后的模型解析器替换。
 */
public class NaturalLanguageParser {

    private static final Pattern TAG_PATTERN =
            Pattern.compile("(?<![\\p{L}\\p{N}_])#([\\p{L}\\p{N}_-]+)");
    private static final Pattern PRIORITY_PATTERN =
            Pattern.compile("(高优先级|中优先级|低优先级|高优先|中优先|低优先)");
    private static final Pattern RECURRENCE_PATTERN =
            Pattern.compile("(每天|每日|每周|每月|每年)");
    private static final Pattern CATEGORY_PATTERN =
            Pattern.compile("@([\\p{L}\\p{N}_-]+)");
    private static final Pattern DURATION_PATTERN = Pattern.compile(
            "(?:!|预计|耗时)\\s*(\\d{1,4})\\s*(?:分钟|min|m)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern ISO_DATE =
            Pattern.compile("(?<!\\d)(\\d{4})-(\\d{1,2})-(\\d{1,2})(?!\\d)");
    private static final Pattern MONTH_DAY =
            Pattern.compile("(\\d{1,2})月(\\d{1,2})[日号]");
    private static final Pattern RELATIVE_DAY =
            Pattern.compile("大后天|后天|明天|今天");
    private static final Pattern DAYS_LATER =
            Pattern.compile("(\\d{1,3})\\s*天后");
    private static final Pattern POINT_TIME = Pattern.compile(
            "(?<!\\d)(上午|早上|早晨|中午|下午|傍晚|晚上|夜里)?\\s*"
                    + "([01]?\\d|2[0-3])\\s*[点时]"
                    + "\\s*(?:(半)|(\\d{1,2})\\s*分?)?(?:钟)?");
    private static final Pattern COLON_TIME = Pattern.compile(
            "(?<!\\d)(上午|早上|早晨|中午|下午|傍晚|晚上|夜里)?\\s*"
                    + "([01]?\\d|2[0-3]):([0-5]\\d)");
    private static final Pattern MIDNIGHT_POINT = Pattern.compile(
            "(?<!\\d)(?:(?:晚上|夜里|下午|傍晚)\\s*)?24\\s*[点时]"
                    + "\\s*(?:0{1,2}\\s*分?)?(?:钟)?(?!\\d)");
    private static final Pattern MIDNIGHT_COLON = Pattern.compile(
            "(?<!\\d)(?:(?:晚上|夜里|下午|傍晚)\\s*)?24:00(?!\\d)");
    private static final Set<String> CATEGORIES = new HashSet<String>(
            Arrays.asList("工作", "学习", "生活", "其他"));

    private final Clock clock;

    public NaturalLanguageParser() {
        this(Clock.systemDefaultZone());
    }

    public NaturalLanguageParser(Clock clock) {
        this.clock = clock == null ? Clock.systemDefaultZone() : clock;
    }

    public ParsedInput parse(String input) {
        return parse(input, LocalDateTime.now(clock));
    }

    public ParsedInput parse(String input, LocalDateTime now) {
        String work = input == null ? "" : input.trim();
        List<String> rawTags = new ArrayList<String>();
        work = extractTags(work, rawTags);
        List<String> tags = normalizeTags(rawTags);

        Priority priority = Priority.MEDIUM;
        Matcher pm = PRIORITY_PATTERN.matcher(work);
        boolean priorityFound = false;
        StringBuffer sb = new StringBuffer();
        while (pm.find()) {
            if (!priorityFound) {
                priority = priorityOf(pm.group(1));
                priorityFound = true;
            }
            pm.appendReplacement(sb, " ");
        }
        pm.appendTail(sb);
        work = sb.toString();

        Recurrence recurrence = Recurrence.NONE;
        Matcher rm = RECURRENCE_PATTERN.matcher(work);
        boolean recurrenceFound = false;
        sb = new StringBuffer();
        while (rm.find()) {
            if (!recurrenceFound) {
                recurrence = recurrenceOf(rm.group(1));
                recurrenceFound = true;
            }
            rm.appendReplacement(sb, " ");
        }
        rm.appendTail(sb);
        work = sb.toString();

        String category = "其他";
        Matcher cm = CATEGORY_PATTERN.matcher(work);
        sb = new StringBuffer();
        while (cm.find()) {
            if (CATEGORIES.contains(cm.group(1))) {
                category = cm.group(1);
                cm.appendReplacement(sb, " ");
            } else {
                cm.appendReplacement(sb, Matcher.quoteReplacement(cm.group()));
            }
        }
        cm.appendTail(sb);
        work = sb.toString();

        int estimatedMinutes = 0;
        Matcher dm = DURATION_PATTERN.matcher(work);
        if (dm.find()) {
            estimatedMinutes = Integer.parseInt(dm.group(1));
            work = work.substring(0, dm.start()) + " " + work.substring(dm.end());
        }

        DateHit dateHit = findDate(work, now.toLocalDate());
        LocalDate date = null;
        if (dateHit != null) {
            date = dateHit.date;
            work = work.substring(0, dateHit.start) + " " + work.substring(dateHit.end);
        }

        TimeHit timeHit = findTime(work);
        if (timeHit != null) {
            work = work.substring(0, timeHit.start) + " " + work.substring(timeHit.end);
        }

        LocalDateTime dueAt;
        if (date != null && timeHit != null) {
            dueAt = LocalDateTime.of(date.plusDays(timeHit.dayOffset), timeHit.time);
        } else if (date != null) {
            dueAt = date.atTime(23, 59);
        } else if (timeHit != null) {
            LocalDateTime candidate = LocalDateTime.of(
                    now.toLocalDate().plusDays(timeHit.dayOffset), timeHit.time);
            if (candidate.isBefore(now)) {
                candidate = LocalDateTime.of(now.toLocalDate().plusDays(1), timeHit.time);
            }
            dueAt = candidate;
        } else {
            dueAt = null;
        }
        if (recurrence != Recurrence.NONE && dueAt == null) {
            dueAt = now.toLocalDate().atTime(23, 59);
        }

        String title = work.replaceAll("\\s+", " ").trim();
        title = title.replaceAll("^[，,。.;；:：、!?？@\\-]+|[，,。.;；:：、!?？@\\-]+$", "")
                .trim();
        return new ParsedInput(title, dueAt, priority, tags, category, recurrence,
                estimatedMinutes);
    }

    private String extractTags(String work, List<String> rawTags) {
        Matcher matcher = TAG_PATTERN.matcher(work);
        StringBuffer sb = new StringBuffer();
        while (matcher.find()) {
            rawTags.add(matcher.group(1));
            matcher.appendReplacement(sb, " ");
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    private List<String> normalizeTags(List<String> raw) {
        Set<String> unique = new LinkedHashSet<String>();
        for (String tag : raw) {
            if (tag == null) {
                continue;
            }
            String value = tag.trim();
            while (value.startsWith("#")) {
                value = value.substring(1).trim();
            }
            if (!value.isEmpty()) {
                unique.add(value.toLowerCase(Locale.ROOT));
            }
        }
        return new ArrayList<String>(unique);
    }

    private Priority priorityOf(String word) {
        if (word.startsWith("高")) {
            return Priority.HIGH;
        }
        if (word.startsWith("低")) {
            return Priority.LOW;
        }
        return Priority.MEDIUM;
    }

    private Recurrence recurrenceOf(String word) {
        if ("每天".equals(word) || "每日".equals(word)) {
            return Recurrence.DAILY;
        }
        if ("每周".equals(word)) {
            return Recurrence.WEEKLY;
        }
        if ("每月".equals(word)) {
            return Recurrence.MONTHLY;
        }
        if ("每年".equals(word)) {
            return Recurrence.YEARLY;
        }
        return Recurrence.NONE;
    }

    private DateHit findDate(String work, LocalDate today) {
        Matcher iso = ISO_DATE.matcher(work);
        if (iso.find()) {
            try {
                LocalDate date = LocalDate.of(Integer.parseInt(iso.group(1)),
                        Integer.parseInt(iso.group(2)), Integer.parseInt(iso.group(3)));
                return new DateHit(date, iso.start(), iso.end());
            } catch (DateTimeException e) {
                return null;
            }
        }
        Matcher monthDay = MONTH_DAY.matcher(work);
        if (monthDay.find()) {
            try {
                LocalDate date = LocalDate.of(today.getYear(),
                        Integer.parseInt(monthDay.group(1)),
                        Integer.parseInt(monthDay.group(2)));
                if (date.isBefore(today)) {
                    date = date.plusYears(1);
                }
                return new DateHit(date, monthDay.start(), monthDay.end());
            } catch (DateTimeException e) {
                return null;
            }
        }
        Matcher relative = RELATIVE_DAY.matcher(work);
        if (relative.find()) {
            String word = relative.group();
            int plus = "今天".equals(word) ? 0 : ("明天".equals(word) ? 1
                    : ("后天".equals(word) ? 2 : 3));
            return new DateHit(today.plusDays(plus), relative.start(), relative.end());
        }
        Matcher daysLater = DAYS_LATER.matcher(work);
        if (daysLater.find()) {
            int days = Integer.parseInt(daysLater.group(1));
            return new DateHit(today.plusDays(days), daysLater.start(), daysLater.end());
        }
        return null;
    }

    private TimeHit findTime(String work) {
        Matcher midnightPoint = MIDNIGHT_POINT.matcher(work);
        if (midnightPoint.find()) {
            return new TimeHit(LocalTime.MIDNIGHT, midnightPoint.start(), midnightPoint.end(), 1);
        }
        Matcher midnightColon = MIDNIGHT_COLON.matcher(work);
        if (midnightColon.find()) {
            return new TimeHit(LocalTime.MIDNIGHT, midnightColon.start(), midnightColon.end(), 1);
        }
        Matcher point = POINT_TIME.matcher(work);
        if (point.find()) {
            int hour = Integer.parseInt(point.group(2));
            int minute = 0;
            if (point.group(3) != null) {
                minute = 30;
            } else if (point.group(4) != null) {
                minute = Integer.parseInt(point.group(4));
            }
            if (minute > 59) {
                return null;
            }
            String period = point.group(1);
            int dayOffset = 0;
            if (("晚上".equals(period) || "夜里".equals(period)) && hour == 12) {
                hour = 0;
                dayOffset = 1;
            } else {
                hour = applyPeriod(period, hour);
            }
            return new TimeHit(LocalTime.of(hour, minute), point.start(), point.end(), dayOffset);
        }
        Matcher colon = COLON_TIME.matcher(work);
        if (colon.find()) {
            String period = colon.group(1);
            int hour = Integer.parseInt(colon.group(2));
            int dayOffset = 0;
            if (("晚上".equals(period) || "夜里".equals(period)) && hour == 12) {
                hour = 0;
                dayOffset = 1;
            } else {
                hour = applyPeriod(period, hour);
            }
            int minute = Integer.parseInt(colon.group(3));
            return new TimeHit(LocalTime.of(hour, minute), colon.start(), colon.end(), dayOffset);
        }
        return null;
    }

    private int applyPeriod(String period, int hour) {
        if (period == null) {
            return hour;
        }
        if ("下午".equals(period) || "傍晚".equals(period)
                || "晚上".equals(period) || "夜里".equals(period)) {
            return hour < 12 ? hour + 12 : hour;
        }
        if ("中午".equals(period)) {
            return hour < 11 ? hour + 12 : hour;
        }
        // 上午/早上/早晨
        return hour == 12 ? 0 : hour;
    }

    private static final class DateHit {
        final LocalDate date;
        final int start;
        final int end;

        DateHit(LocalDate date, int start, int end) {
            this.date = date;
            this.start = start;
            this.end = end;
        }
    }

    private static final class TimeHit {
        final LocalTime time;
        final int start;
        final int end;
        final int dayOffset;

        TimeHit(LocalTime time, int start, int end, int dayOffset) {
            this.time = time;
            this.start = start;
            this.end = end;
            this.dayOffset = dayOffset;
        }
    }
}
