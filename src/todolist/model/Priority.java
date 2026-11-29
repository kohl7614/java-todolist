package todolist.model;

import java.awt.Color;

/**
 * 任务优先级枚举。
 * <p>使用枚举而非普通常量，可以保证取值安全，并且可以为每个优先级
 * 携带「显示名称」「颜色」「排序权重」等属性，方便界面与排序模块直接使用。</p>
 */
public enum Priority {

    /** 高优先级：红色系，权重 0（排序时最先展示） */
    HIGH("高", new Color(0xE8590C), new Color(0xFF, 0xE8, 0xDE), 0),

    /** 中优先级：橙色系，权重 1 */
    MEDIUM("中", new Color(0xE8A50C), new Color(0xFF, 0xF2, 0xDE), 1),

    /** 低优先级：绿色系，权重 2 */
    LOW("低", new Color(0x2F9E44), new Color(0xE2, 0xF5, 0xE6), 2);

    /** 界面上显示的优先级名称 */
    private final String label;
    /** 优先级主色（文字/图形用） */
    private final Color color;
    /** 优先级浅色底（标签背景用） */
    private final Color lightColor;
    /** 排序权重，数值越小优先级越高 */
    private final int weight;

    Priority(String label, Color color, Color lightColor, int weight) {
        this.label = label;
        this.color = color;
        this.lightColor = lightColor;
        this.weight = weight;
    }

    public String getLabel() {
        return label;
    }

    public Color getColor() {
        return color;
    }

    public Color getLightColor() {
        return lightColor;
    }

    public int getWeight() {
        return weight;
    }

    /**
     * 根据名称反查优先级，找不到时返回默认的 MEDIUM。
     * 主要用于从 JSON 文件恢复数据时的容错处理。
     */
    public static Priority fromLabel(String label) {
        for (Priority p : values()) {
            if (p.label.equals(label)) {
                return p;
            }
        }
        return MEDIUM;
    }
}
