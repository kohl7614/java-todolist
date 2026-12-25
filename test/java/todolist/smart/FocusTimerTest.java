package todolist.smart;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class FocusTimerTest {

    @Test
    void startCountsDownAndFinishesExactlyOnce() {
        FocusTimer timer = new FocusTimer();
        assertEquals(FocusTimer.State.IDLE, timer.getState());
        timer.start(60, 1000);
        assertEquals(FocusTimer.State.RUNNING, timer.getState());
        assertEquals(60, timer.remainingSeconds(1000));
        assertFalse(timer.tick(1009));
        assertEquals(51, timer.remainingSeconds(1009));
        assertTrue(timer.tick(1060));
        assertEquals(FocusTimer.State.FINISHED, timer.getState());
        assertEquals(0, timer.remainingSeconds(1060));
        assertFalse(timer.tick(1061));
    }

    @Test
    void pauseFreezesTimeAndResumeContinuesFromRemaining() {
        FocusTimer timer = new FocusTimer();
        timer.start(100, 0);
        assertFalse(timer.tick(20));
        timer.pause(20);
        assertEquals(FocusTimer.State.PAUSED, timer.getState());
        assertEquals(80, timer.remainingSeconds(20));
        assertFalse(timer.tick(500));
        assertEquals(80, timer.remainingSeconds(500));
        timer.resume(500);
        assertEquals(FocusTimer.State.RUNNING, timer.getState());
        assertFalse(timer.tick(579));
        assertTrue(timer.tick(580));
    }

    @Test
    void reachingDeadlineDuringPauseIsReportedOnNextTick() {
        FocusTimer timer = new FocusTimer();
        timer.start(10, 0);
        timer.pause(10);
        assertEquals(FocusTimer.State.FINISHED, timer.getState());
        assertTrue(timer.tick(10));
        assertFalse(timer.tick(11));
    }

    @Test
    void resetReturnsToIdleAndInvalidDurationIsRejected() {
        FocusTimer timer = new FocusTimer();
        assertThrows(IllegalArgumentException.class, new org.junit.jupiter.api.function.Executable() {
            @Override
            public void execute() {
                timer.start(0, 0);
            }
        });
        assertThrows(IllegalArgumentException.class, new org.junit.jupiter.api.function.Executable() {
            @Override
            public void execute() {
                timer.start(86401, 0);
            }
        });
        assertThrows(IllegalArgumentException.class, new org.junit.jupiter.api.function.Executable() {
            @Override
            public void execute() {
                timer.start(-5, 0);
            }
        });
        timer.start(30, 0);
        timer.reset();
        assertEquals(FocusTimer.State.IDLE, timer.getState());
        assertEquals(0, timer.remainingSeconds(100));
        assertFalse(timer.tick(100));
    }

    @Test
    void resumeOnlyWorksFromPausedState() {
        FocusTimer timer = new FocusTimer();
        timer.resume(0);
        assertEquals(FocusTimer.State.IDLE, timer.getState());
        timer.start(5, 0);
        timer.resume(2);
        assertEquals(FocusTimer.State.RUNNING, timer.getState());
        assertEquals(3, timer.remainingSeconds(2));
        timer.pause(2);
        timer.reset();
        timer.resume(200);
        assertEquals(FocusTimer.State.IDLE, timer.getState());
    }
}
