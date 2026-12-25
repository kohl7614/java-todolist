package todolist.service;

public enum Quadrant {

    URGENT_IMPORTANT("重要且紧急", "马上处理"),
    IMPORTANT_NOT_URGENT("重要不紧急", "安排时间"),
    URGENT_NOT_IMPORTANT("紧急不重要", "尽快处理"),
    NEITHER("不重要不紧急", "有空再说");

    private final String label;
    private final String hint;

    Quadrant(String label, String hint) {
        this.label = label;
        this.hint = hint;
    }

    public String getLabel() {
        return label;
    }

    public String getHint() {
        return hint;
    }
}
