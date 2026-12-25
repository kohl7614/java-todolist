package todolist.smart;

/**
 * 专注计时状态机，时间完全由调用方传入的纪元秒驱动，方便测试。
 * IDLE → RUNNING ↔ PAUSED → FINISHED；单次时长 1..86400 秒。
 */
public class FocusTimer {

    public enum State {
        IDLE, RUNNING, PAUSED, FINISHED
    }

    private static final long MAX_SECONDS = 24L * 60L * 60L;

    private State state = State.IDLE;
    private int totalSeconds;
    private long accumulatedSeconds;
    private long segmentStartEpochSecond;
    private boolean finishNotified;

    public void start(int totalSeconds, long nowEpochSecond) {
        if (totalSeconds <= 0 || totalSeconds > MAX_SECONDS) {
            throw new IllegalArgumentException("专注时长必须在 1 秒到 24 小时之间。");
        }
        this.totalSeconds = totalSeconds;
        this.accumulatedSeconds = 0;
        this.segmentStartEpochSecond = nowEpochSecond;
        this.state = State.RUNNING;
        this.finishNotified = false;
    }

    public void pause(long nowEpochSecond) {
        if (state != State.RUNNING) {
            return;
        }
        accumulatedSeconds += Math.max(0L, nowEpochSecond - segmentStartEpochSecond);
        if (accumulatedSeconds >= totalSeconds) {
            accumulatedSeconds = totalSeconds;
            state = State.FINISHED;
            // finishNotified 仍为 false，下一次 tick 会报告首次结束
        } else {
            state = State.PAUSED;
        }
    }

    public void resume(long nowEpochSecond) {
        if (state != State.PAUSED) {
            return;
        }
        segmentStartEpochSecond = nowEpochSecond;
        state = State.RUNNING;
    }

    public void reset() {
        state = State.IDLE;
        totalSeconds = 0;
        accumulatedSeconds = 0;
        segmentStartEpochSecond = 0;
        finishNotified = false;
    }

    public long remainingSeconds(long nowEpochSecond) {
        if (state == State.IDLE || state == State.FINISHED) {
            return 0;
        }
        long elapsed = accumulatedSeconds;
        if (state == State.RUNNING) {
            elapsed += Math.max(0L, nowEpochSecond - segmentStartEpochSecond);
        }
        return Math.max(0L, totalSeconds - elapsed);
    }

    /**
     * 返回 true 当且仅当本次调用第一次观察到计时完成。
     */
    public boolean tick(long nowEpochSecond) {
        if (state == State.IDLE) {
            return false;
        }
        if (state == State.FINISHED) {
            if (!finishNotified) {
                finishNotified = true;
                return true;
            }
            return false;
        }
        if (remainingSeconds(nowEpochSecond) <= 0) {
            state = State.FINISHED;
            finishNotified = true;
            return true;
        }
        return false;
    }

    public State getState() {
        return state;
    }

    public int getTotalSeconds() {
        return totalSeconds;
    }
}
