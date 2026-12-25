package todolist.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class SwingReminderNotifierTest {

    @Test
    void mapsTheThreeDialogChoicesToSnoozeMinutes() {
        assertEquals(10, SwingReminderNotifier.snoozeMinutesForChoice(0));
        assertEquals(60, SwingReminderNotifier.snoozeMinutesForChoice(1));
        assertEquals(0, SwingReminderNotifier.snoozeMinutesForChoice(2));
        assertEquals(0, SwingReminderNotifier.snoozeMinutesForChoice(-1));
    }

    @Test
    void optionStringsFromAJOptionPaneAreMappedBackToTheirIndex() {
        Object[] options = {"10 分钟后提醒", "1 小时后提醒", "知道了"};
        assertEquals(0, SwingReminderNotifier.choiceOf("10 分钟后提醒", options));
        assertEquals(1, SwingReminderNotifier.choiceOf("1 小时后提醒", options));
        assertEquals(2, SwingReminderNotifier.choiceOf("知道了", options));
        assertEquals(1, SwingReminderNotifier.choiceOf(Integer.valueOf(1), options));
        assertEquals(-1, SwingReminderNotifier.choiceOf("关闭", options));
    }
}
