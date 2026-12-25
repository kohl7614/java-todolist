package todolist.service;

import todolist.model.Task;

/** 今日优先评分的可解释结果。 */
public final class FocusScore {

    private final Task task;
    private final int score;
    private final String reason;

    public FocusScore(Task task, int score, String reason) {
        this.task = task;
        this.score = score;
        this.reason = reason == null ? "" : reason;
    }

    public Task getTask() {
        return task;
    }

    public int getScore() {
        return score;
    }

    public String getReason() {
        return reason;
    }

    @Override
    public String toString() {
        return score + " " + task.getTitle() + " (" + reason + ")";
    }
}
