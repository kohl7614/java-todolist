package todolist.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collections;

import org.junit.jupiter.api.Test;

class RecurrenceRuleTest {

    @Test
    void dailyIntervalAdvancesByNthDayAndKeepsTime() {
        RecurrenceRule rule = RecurrenceRule.of(Recurrence.DAILY, 3, null, null);

        assertEquals(LocalDateTime.of(2026, 12, 28, 9, 15),
                rule.next(LocalDateTime.of(2026, 12, 25, 9, 15)));
        assertEquals("每 3 天", rule.describe());
    }

    @Test
    void weeklyIntervalWithoutWeekdaysAdvancesNWeeks() {
        RecurrenceRule rule = RecurrenceRule.of(Recurrence.WEEKLY, 2, null, null);

        assertEquals(LocalDateTime.of(2026, 1, 19, 21, 0),
                rule.next(LocalDateTime.of(2026, 1, 5, 21, 0)));
        assertEquals("每 2 周", rule.describe());
    }

    @Test
    void weeklyWeekdaysFindNextAllowedDayAndSkipInactiveWeeks() {
        RecurrenceRule rule = RecurrenceRule.of(Recurrence.WEEKLY, 1,
                Arrays.asList(5, 3), null);

        LocalDateTime monday = LocalDateTime.of(2026, 1, 5, 9, 30);
        LocalDateTime wednesday = LocalDateTime.of(2026, 1, 7, 9, 30);
        LocalDateTime friday = LocalDateTime.of(2026, 1, 9, 9, 30);
        assertEquals(wednesday, rule.next(monday));
        assertEquals(friday, rule.next(wednesday));
        assertEquals(LocalDateTime.of(2026, 1, 14, 9, 30), rule.next(friday));
        assertEquals("每周 周三、周五", rule.describe());

        RecurrenceRule everyTwoWeeks = RecurrenceRule.of(Recurrence.WEEKLY, 2,
                Arrays.asList(1, 3), null);
        assertEquals(LocalDateTime.of(2026, 1, 19, 9, 30),
                everyTwoWeeks.next(LocalDateTime.of(2026, 1, 7, 9, 30)));
    }

    @Test
    void monthlyAndYearlyIntervalsClampAndLeapYearsAreSupported() {
        assertEquals(LocalDateTime.of(2026, 3, 31, 8, 0),
                RecurrenceRule.of(Recurrence.MONTHLY, 2, null, null)
                        .next(LocalDateTime.of(2026, 1, 31, 8, 0)));
        assertEquals(LocalDateTime.of(2027, 2, 28, 18, 0),
                RecurrenceRule.of(Recurrence.MONTHLY, 3, null, null)
                        .next(LocalDateTime.of(2026, 11, 30, 18, 0)));
        assertEquals(LocalDateTime.of(2032, 2, 29, 18, 0),
                RecurrenceRule.of(Recurrence.YEARLY, 4, null, null)
                        .next(LocalDateTime.of(2028, 2, 29, 18, 0)));
    }

    @Test
    void untilIsInclusiveAndStopsTheFollowingOccurrence() {
        RecurrenceRule rule = RecurrenceRule.of(Recurrence.DAILY, 1, null,
                LocalDate.of(2026, 12, 26));
        LocalDateTime due = LocalDateTime.of(2026, 12, 25, 9, 0);

        assertEquals(LocalDateTime.of(2026, 12, 26, 9, 0), rule.next(due));
        assertNull(rule.next(LocalDateTime.of(2026, 12, 26, 9, 0)));
    }

    @Test
    void untilAlsoStopsWeekdayRulesAndDescribeMentionsIt() {
        RecurrenceRule rule = RecurrenceRule.of(Recurrence.WEEKLY, 1,
                Collections.singletonList(1), LocalDate.of(2026, 1, 18));
        assertNull(rule.next(LocalDateTime.of(2026, 1, 12, 9, 0)));
        assertTrue(rule.describe().contains("至 2026-01-18"));
        assertEquals("每周一", RecurrenceRule.of(Recurrence.WEEKLY, 1,
                Collections.singletonList(1), null).describe());
    }

    @Test
    void simpleNoneHasNoNextOccurrence() {
        RecurrenceRule rule = RecurrenceRule.simple(Recurrence.NONE);
        assertNull(rule.next(LocalDateTime.of(2026, 12, 25, 9, 0)));
        assertEquals("不重复", rule.describe());
        assertEquals(1, rule.getInterval());
        assertTrue(rule.getWeekdays().isEmpty());
    }
}
