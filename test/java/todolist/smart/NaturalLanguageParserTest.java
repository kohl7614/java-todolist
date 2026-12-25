package todolist.smart;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Arrays;

import org.junit.jupiter.api.Test;

import todolist.model.Priority;
import todolist.model.Recurrence;

class NaturalLanguageParserTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    @Test
    void parsesTheCanonicalChinesePhrase() {
        ParsedInput parsed = parser(LocalDateTime.of(2026, 12, 25, 9, 0))
                .parse("明天下午3点 复习高数 #学习 #考试 高优先级");
        assertEquals("复习高数", parsed.getTitle());
        assertEquals(LocalDateTime.of(2026, 12, 26, 15, 0), parsed.getDueAt());
        assertEquals(Priority.HIGH, parsed.getPriority());
        assertEquals(Arrays.asList("学习", "考试"), parsed.getTags());
        assertEquals("其他", parsed.getCategory());
        assertEquals(Recurrence.NONE, parsed.getRecurrence());
        assertEquals(0, parsed.getEstimatedMinutes());
        assertEquals("复习高数", parsed.toTaskDetails().getTitle());
        assertEquals(LocalDateTime.of(2026, 12, 26, 15, 0),
                parsed.toTaskDetails().getDueAt());
    }

    @Test
    void parsesPastNoonTimeMinutesDurationAndCategory() {
        ParsedInput parsed = parser(LocalDateTime.of(2026, 12, 25, 9, 0))
                .parse("后天 3点30分 交报告 低优先级 @工作 预计45分钟");
        assertEquals("交报告", parsed.getTitle());
        assertEquals(LocalDateTime.of(2026, 12, 27, 3, 30), parsed.getDueAt());
        assertEquals(Priority.LOW, parsed.getPriority());
        assertEquals("工作", parsed.getCategory());
        assertEquals(45, parsed.getEstimatedMinutes());
    }

    @Test
    void timeOnlyIsTodayIfFutureAndTomorrowOncePassed() {
        NaturalLanguageParser morning = parser(LocalDateTime.of(2026, 12, 25, 9, 0));
        ParsedInput sameDay = morning.parse("下午3点 开会");
        assertEquals("开会", sameDay.getTitle());
        assertEquals(LocalDateTime.of(2026, 12, 25, 15, 0), sameDay.getDueAt());

        NaturalLanguageParser evening = parser(LocalDateTime.of(2026, 12, 25, 17, 0));
        ParsedInput tomorrow = evening.parse("下午3点 开会");
        assertEquals(LocalDateTime.of(2026, 12, 26, 15, 0), tomorrow.getDueAt());
    }

    @Test
    void pointAndMinutesAreTimeNotDuration() {
        ParsedInput parsed = parser(LocalDateTime.of(2026, 12, 25, 9, 0))
                .parse("3点30分 做题");
        assertEquals(LocalDateTime.of(2026, 12, 26, 3, 30), parsed.getDueAt());
        assertEquals(0, parsed.getEstimatedMinutes());
        assertEquals("做题", parsed.getTitle());
    }

    @Test
    void recurrenceOnlyGetsTodayEndOfDayAndDurationFormsWork() {
        ParsedInput daily = parser(LocalDateTime.of(2026, 12, 25, 10, 0))
                .parse("每天 喝水 #健康 耗时15分钟");
        assertEquals("喝水", daily.getTitle());
        assertEquals(Recurrence.DAILY, daily.getRecurrence());
        assertEquals(LocalDateTime.of(2026, 12, 25, 23, 59), daily.getDueAt());
        assertEquals(15, daily.getEstimatedMinutes());
        assertEquals(Arrays.asList("健康"), daily.getTags());

        ParsedInput bang = parser(LocalDateTime.of(2026, 12, 25, 10, 0))
                .parse("写周报 !20min");
        assertEquals(20, bang.getEstimatedMinutes());
        assertEquals("写周报", bang.getTitle());
    }

    @Test
    void explicitDateWithoutTimeIsEndOfDayAndTagsNormalizeDedup() {
        ParsedInput parsed = parser(LocalDateTime.of(2026, 12, 25, 9, 0))
                .parse("12月26日 写总结 #STUDY #study");
        assertEquals("写总结", parsed.getTitle());
        assertEquals(LocalDateTime.of(2026, 12, 26, 23, 59), parsed.getDueAt());
        assertEquals(Arrays.asList("study"), parsed.getTags());
        assertEquals(Recurrence.NONE, parsed.getRecurrence());
    }

    @Test
    void unknownCategoryStaysInTitleAndRecognizedOnlyProducesEmptyTitle() {
        ParsedInput unknown = parser(LocalDateTime.of(2026, 12, 25, 9, 0))
                .parse("整理资料 @健身");
        assertEquals("整理资料 @健身", unknown.getTitle());
        assertEquals("其他", unknown.getCategory());

        ParsedInput empty = parser(LocalDateTime.of(2026, 12, 25, 9, 0))
                .parse("高优先级 #学习");
        assertEquals("", empty.getTitle());
        assertEquals("", empty.toTaskDetails().getTitle());
    }

    @Test
    void plainTextLeavesDeadlineUnsetAndInvalidDateRemainsAsTitle() {
        NaturalLanguageParser parser = parser(LocalDateTime.of(2026, 12, 25, 9, 0));
        ParsedInput plain = parser.parse("  写一份  说明书 ");
        assertEquals("写一份 说明书", plain.getTitle());
        assertNull(plain.getDueAt());
        assertEquals(Recurrence.NONE, plain.getRecurrence());

        ParsedInput invalid = parser.parse("2月30日 开会");
        assertNull(invalid.getDueAt());
        assertEquals("2月30日 开会", invalid.getTitle());
    }

    @Test
    void explicitTodayWithPastTimeStaysAPastDeadline() {
        ParsedInput parsed = parser(LocalDateTime.of(2026, 12, 25, 17, 0))
                .parse("今天上午9点 开会");
        assertEquals(LocalDateTime.of(2026, 12, 25, 9, 0), parsed.getDueAt());
        assertTrue(parsed.getDueAt().isBefore(LocalDateTime.of(2026, 12, 25, 17, 0)));
    }

    @Test
    void malformedHourNumbersStayInTheTitleInsteadOfBecomingAnotherTime() {
        NaturalLanguageParser parser = parser(LocalDateTime.of(2026, 12, 25, 9, 0));
        ParsedInput twentyFive = parser.parse("25点 开会");
        assertNull(twentyFive.getDueAt());
        assertEquals("25点 开会", twentyFive.getTitle());

        ParsedInput longHour = parser.parse("123:45 开会");
        assertNull(longHour.getDueAt());
        assertEquals("123:45 开会", longHour.getTitle());
    }

    @Test
    void eveningTwelveAndTwentyFourAreNextMidnightNotNoonOrFour() {
        NaturalLanguageParser parser = parser(LocalDateTime.of(2026, 12, 25, 9, 0));
        ParsedInput twelve = parser.parse("晚上12点 睡觉");
        assertEquals("睡觉", twelve.getTitle());
        assertEquals(LocalDateTime.of(2026, 12, 26, 0, 0), twelve.getDueAt());

        ParsedInput twentyFour = parser.parse("晚上24点 睡觉");
        assertEquals("睡觉", twentyFour.getTitle());
        assertEquals(LocalDateTime.of(2026, 12, 26, 0, 0), twentyFour.getDueAt());

        ParsedInput explicitTomorrow = parser.parse("明天晚上12点 睡觉");
        assertEquals("睡觉", explicitTomorrow.getTitle());
        assertEquals(LocalDateTime.of(2026, 12, 27, 0, 0), explicitTomorrow.getDueAt());

        ParsedInput noon = parser.parse("下午12点 开会");
        assertEquals("开会", noon.getTitle());
        assertEquals(LocalDateTime.of(2026, 12, 25, 12, 0), noon.getDueAt());
    }

    @Test
    void languageNameWithSharpDoesNotBecomeATag() {
        ParsedInput parsed = parser(LocalDateTime.of(2026, 12, 25, 9, 0))
                .parse("C#语言 学习");
        assertEquals("C#语言 学习", parsed.getTitle());
        assertTrue(parsed.getTags().isEmpty());
    }

    private static NaturalLanguageParser parser(LocalDateTime now) {
        Clock clock = Clock.fixed(now.atZone(ZONE).toInstant(), ZONE);
        return new NaturalLanguageParser(clock);
    }
}
