package todolist.model;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 任务实体类（不可变对象）。
 * <p>一条待办任务包含：编号、标题、备注、优先级、分类、截止日期、
 * 完成状态和创建时间。所有字段都用 {@code final} 修饰，一旦创建便不可修改，
 * 「编辑」「勾选完成」等操作通过构造新的 Task 对象整体替换，从源头上避免了
 * 多处代码共享可变状态带来的隐患。</p>
 */
public class Task {

    /** 用于界面显示的截止日期格式 */
    private static final DateTimeFormatter DUE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final int id;                 // 任务唯一编号
    private final String title;           // 任务标题
    private final String note;            // 备注说明
    private final Priority priority;      // 优先级
    private final String category;        // 分类：工作/学习/生活/其他
    private final LocalDate dueDate;      // 截止日期（可为 null，表示无期限）
    private final boolean completed;      // 是否已完成
    private final LocalDateTime createdAt;// 创建时间

    /**
     * 构造一个任务对象。
     *
     * @param id         任务编号（正整数，由 TaskService 统一分配）
     * @param title      任务标题（不允许空白）
     * @param note       备注说明（可为空串）
     * @param priority   优先级（不允许 null）
     * @param category   分类名称（不允许 null）
     * @param dueDate    截止日期，null 表示没有期限
     * @param completed  是否已完成
     * @param createdAt  创建时间
     */
    public Task(int id, String title, String note, Priority priority,
                String category, LocalDate dueDate, boolean completed,
                LocalDateTime createdAt) {
        this.id = id;
        this.title = title;
        this.note = note == null ? "" : note;
        this.priority = priority == null ? Priority.MEDIUM : priority;
        this.category = category == null ? "其他" : category;
        this.dueDate = dueDate;
        this.completed = completed;
        this.createdAt = createdAt == null ? LocalDateTime.now() : createdAt;
    }

    /** 返回「完成状态取反」的新任务对象，用于勾选/取消勾选。 */
    public Task withCompleted(boolean newCompleted) {
        return new Task(id, title, note, priority, category, dueDate, newCompleted, createdAt);
    }

    /**
     * 判断任务是否已逾期：未完成且截止日期早于今天。
     * 业务规则集中在一个方法里，界面与统计模块共用，避免规则散落。
     */
    public boolean isOverdue() {
        return !completed && dueDate != null && dueDate.isBefore(LocalDate.now());
    }

    /** 距离截止日期的人性化描述，例如「已逾期2天」「今天到期」「还剩3天」。 */
    public String dueText() {
        if (dueDate == null) {
            return "无期限";
        }
        if (completed) {
            return dueDate.format(DUE_FORMAT);
        }
        long days = LocalDate.now().until(dueDate).getDays();
        if (days < 0) {
            return "已逾期 " + (-days) + " 天";
        }
        if (days == 0) {
            return "今天到期";
        }
        return "还剩 " + days + " 天";
    }

    public int getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public String getNote() {
        return note;
    }

    public Priority getPriority() {
        return priority;
    }

    public String getCategory() {
        return category;
    }

    public LocalDate getDueDate() {
        return dueDate;
    }

    public boolean isCompleted() {
        return completed;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    /** 截止日期的 yyyy-MM-dd 文本，无期限时返回空串。 */
    public String dueDateText() {
        return dueDate == null ? "" : dueDate.format(DUE_FORMAT);
    }

    @Override
    public String toString() {
        return "#" + id + " [" + priority.getLabel() + "][" + category + "] "
                + title + (completed ? "（已完成）" : "") + dueDateText();
    }
}
