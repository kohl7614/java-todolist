package todolist.ui;

import java.awt.Color;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.util.Arrays;
import java.util.List;

import javax.swing.UIManager;

/**
 * 界面主题：集中定义整套界面的配色、字体与通用绘制工具。
 * <p>配色采用「浅色极简风」：浅灰背景 + 白色卡片 + 蓝色主色，
 * 三种优先级分别使用红/橙/绿，视觉上一目了然。
 * 把这些常量集中管理，调色、换肤时只需修改一个文件。</p>
 */
public final class Theme {

    private Theme() {
    }

    // ==================== 配色 ====================

    /** 窗口背景（浅灰） */
    public static final Color BG = new Color(0xF5F6FA);
    /** 卡片/侧边栏背景（白） */
    public static final Color CARD = Color.WHITE;
    /** 主色（按钮、选中态、进度环） */
    public static final Color PRIMARY = new Color(0x4E7CF6);
    /** 主色深色（按下态/渐变终点） */
    public static final Color PRIMARY_DARK = new Color(0x3B5FD9);
    /** 主标题文字色 */
    public static final Color TEXT_MAIN = new Color(0x2B2F3A);
    /** 次要文字色（日期、备注、辅助说明） */
    public static final Color TEXT_SUB = new Color(0x8A91A0);
    /** 已完成任务的淡化文字色 */
    public static final Color TEXT_DONE = new Color(0xB0B5C0);
    /** 输入框/标签浅底色 */
    public static final Color FIELD_BG = new Color(0xEEF1F8);
    /** 分隔线颜色 */
    public static final Color LINE = new Color(0xE8EAF1);
    /** 逾期警示红 */
    public static final Color OVERDUE = new Color(0xF03E3E);
    /** 今日到期橙 */
    public static final Color DUE_TODAY = new Color(0xE8A50C);

    /** 各分类对应的展示色（工作/学习/生活/其他） */
    public static Color categoryColor(String category) {
        if ("工作".equals(category)) {
            return new Color(0x4E7CF6);
        }
        if ("学习".equals(category)) {
            return new Color(0x8C6CE8);
        }
        if ("生活".equals(category)) {
            return new Color(0x22B8A6);
        }
        return new Color(0x9AA1B2);
    }

    // ==================== 字体 ====================

    /** 应用主字体（懒加载，启动时根据系统可用字体解析一次） */
    private static Font appFont;

    static {
        appFont = resolveFont();
        // 让弹窗（JOptionPane）等原生组件也使用中文字体，避免乱码或衬线字
        UIManager.put("Label.font", font(Font.PLAIN, 13));
        UIManager.put("Button.font", font(Font.PLAIN, 13));
        UIManager.put("OptionPane.messageFont", font(Font.PLAIN, 13));
        UIManager.put("OptionPane.buttonFont", font(Font.PLAIN, 13));
        UIManager.put("ComboBox.font", font(Font.PLAIN, 13));
        UIManager.put("CheckBox.font", font(Font.PLAIN, 13));
    }

    /**
     * 从常见中文字体候选中挑选第一个系统可用的字体，
     * 跨平台（Windows/macOS/Linux）都能得到清晰的中文字形。
     */
    private static Font resolveFont() {
        List<String> candidates = Arrays.asList(
                "PingFang SC", "Hiragino Sans GB", "Microsoft YaHei",
                "微软雅黑", "Noto Sans CJK SC", "WenQuanYi Micro Hei", "苹方-简");
        java.util.Set<String> available = new java.util.HashSet<String>(Arrays.asList(
                GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
        for (String name : candidates) {
            if (available.contains(name)) {
                return new Font(name, Font.PLAIN, 13);
            }
        }
        return new Font(Font.SANS_SERIF, Font.PLAIN, 13);
    }

    /** 取得应用字体的指定字重与字号。 */
    public static Font font(int style, int size) {
        return appFont.deriveFont(style, (float) size);
    }

    // ==================== 通用绘制工具 ====================

    /**
     * 以抗锯齿模式绘制圆角矩形（填充）。
     *
     * @param g      画笔
     * @param x,y    左上角坐标
     * @param w,h    宽高
     * @param r      圆角半径
     * @param color  填充颜色
     */
    public static void fillRound(java.awt.Graphics2D g, int x, int y, int w, int h, int r, Color color) {
        java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
        g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setColor(color);
        g2.fillRoundRect(x, y, w, h, r * 2, r * 2);
        g2.dispose();
    }

    /**
     * 绘制圆角矩形边框。
     */
    public static void drawRound(java.awt.Graphics2D g, int x, int y, int w, int h, int r, Color color) {
        java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
        g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setColor(color);
        g2.drawRoundRect(x, y, w, h, r * 2, r * 2);
        g2.dispose();
    }
}
