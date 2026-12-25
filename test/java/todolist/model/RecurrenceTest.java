package todolist.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

class RecurrenceTest {

    @Test
    void monthlyRecurrenceClampsToLastDayOfShortMonth() {
        LocalDateTime next = Recurrence.MONTHLY.next(LocalDateTime.of(2026, 1, 31, 9, 15));
        assertEquals(LocalDateTime.of(2026, 2, 28, 9, 15), next);
    }

    @Test
    void yearlyRecurrenceHandlesLeapDay() {
        LocalDateTime next = Recurrence.YEARLY.next(LocalDateTime.of(2028, 2, 29, 18, 0));
        assertEquals(LocalDateTime.of(2029, 2, 28, 18, 0), next);
    }

    @Test
    void dailyAndWeeklyAdvanceTheExpectedAmount() {
        LocalDateTime start = LocalDateTime.of(2026, 12, 25, 23, 0);
        assertEquals(LocalDateTime.of(2026, 12, 26, 23, 0), Recurrence.DAILY.next(start));
        assertEquals(LocalDateTime.of(2027, 1, 1, 23, 0), Recurrence.WEEKLY.next(start));
    }

    @Test
    void noneHasNoNextOccurrence() {
        assertNull(Recurrence.NONE.next(LocalDateTime.of(2026, 12, 25, 9, 0)));
        assertNull(Recurrence.DAILY.next(null));
    }
}
