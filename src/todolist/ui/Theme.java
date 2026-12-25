package todolist.ui;

import java.awt.Color;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.swing.UIManager;

/**
 * 可切换的界面主题：浅色（默认）与深色共用同一组字段。切换后重建主窗口，
 * 所有自绘组件在重绘时读取当前调色板。
 */
public final class Theme {

    private Theme() {
    }

    public static Color BG;
    public static Color CARD;
    public static Color PRIMARY;
    public static Color PRIMARY_DARK;
    public static Color ACCENT;
    public static Color TEXT_MAIN;
    public static Color TEXT_SUB;
    public static Color TEXT_DONE;
    public static Color FIELD_BG;
    public static Color LINE;
    public static Color OVERDUE;
    public static Color DUE_TODAY;

    private static boolean dark;
    private static Font appFont;

    static {
        applyPalette(false);
        appFont = resolveFont();
        applyDefaults();
    }

    public static boolean isDark() {
        return dark;
    }

    public static void setDark(boolean value) {
        dark = value;
        applyPalette(value);
        if (appFont != null) {
            applyDefaults();
        }
    }

    public static void toggle() {
        setDark(!dark);
    }

    private static void applyPalette(boolean darkMode) {
        if (darkMode) {
            BG = new Color(0x0F1320);
            CARD = new Color(0x181E2E);
            PRIMARY = new Color(0x6F95FF);
            PRIMARY_DARK = new Color(0x496BE0);
            ACCENT = new Color(0x36C7B6);
            TEXT_MAIN = new Color(0xE9EDF7);
            TEXT_SUB = new Color(0x9AA3B7);
            TEXT_DONE = new Color(0x677189);
            FIELD_BG = new Color(0x232B41);
            LINE = new Color(0x2A3348);
            OVERDUE = new Color(0xFF6B6B);
            DUE_TODAY = new Color(0xF3B64B);
        } else {
            BG = new Color(0xF5F6FA);
            CARD = Color.WHITE;
            PRIMARY = new Color(0x4E7CF6);
            PRIMARY_DARK = new Color(0x3B5FD9);
            ACCENT = new Color(0x22B8A6);
            TEXT_MAIN = new Color(0x2B2F3A);
            TEXT_SUB = new Color(0x8A91A0);
            TEXT_DONE = new Color(0xB0B5C0);
            FIELD_BG = new Color(0xEEF1F8);
            LINE = new Color(0xE8EAF1);
            OVERDUE = new Color(0xF03E3E);
            DUE_TODAY = new Color(0xE8A50C);
        }
    }

    private static void applyDefaults() {
        UIManager.put("Label.foreground", TEXT_MAIN);
        UIManager.put("Label.font", font(Font.PLAIN, 13));
        UIManager.put("Button.font", font(Font.PLAIN, 13));
        UIManager.put("Button.background", FIELD_BG);
        UIManager.put("Button.foreground", TEXT_MAIN);
        UIManager.put("OptionPane.messageFont", font(Font.PLAIN, 13));
        UIManager.put("OptionPane.buttonFont", font(Font.PLAIN, 13));
        UIManager.put("OptionPane.background", CARD);
        UIManager.put("Panel.background", BG);
        UIManager.put("ComboBox.font", font(Font.PLAIN, 13));
        UIManager.put("ComboBox.background", FIELD_BG);
        UIManager.put("ComboBox.foreground", TEXT_MAIN);
        UIManager.put("CheckBox.font", font(Font.PLAIN, 13));
        UIManager.put("CheckBox.foreground", TEXT_MAIN);
        UIManager.put("TextField.font", font(Font.PLAIN, 13));
        UIManager.put("TextField.background", FIELD_BG);
        UIManager.put("TextField.foreground", TEXT_MAIN);
        UIManager.put("TextField.caretForeground", TEXT_MAIN);
        UIManager.put("TextArea.font", font(Font.PLAIN, 13));
        UIManager.put("TextArea.background", FIELD_BG);
        UIManager.put("TextArea.foreground", TEXT_MAIN);
        UIManager.put("TextArea.caretForeground", TEXT_MAIN);
    }

    /** 各分类对应的展示色（工作/学习/生活/其他）。 */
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

    private static Font resolveFont() {
        List<String> candidates = Arrays.asList(
                "PingFang SC", "Hiragino Sans GB", "Microsoft YaHei",
                "微软雅黑", "Noto Sans CJK SC", "WenQuanYi Micro Hei", "苹方-简");
        Set<String> available = new HashSet<String>(Arrays.asList(
                GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
        for (String name : candidates) {
            if (available.contains(name)) {
                return new Font(name, Font.PLAIN, 13);
            }
        }
        return new Font(Font.SANS_SERIF, Font.PLAIN, 13);
    }

    /** 取得指定字重与字号的界面字体。 */
    public static Font font(int style, int size) {
        return appFont.deriveFont(style, (float) size);
    }

    /** 把强调色与当前卡片底色混合成浅底标签色（深色主题下自动适配）。 */
    public static Color tint(Color accent) {
        int r = (int) Math.round(accent.getRed() * 0.14 + CARD.getRed() * 0.86);
        int g = (int) Math.round(accent.getGreen() * 0.14 + CARD.getGreen() * 0.86);
        int b = (int) Math.round(accent.getBlue() * 0.14 + CARD.getBlue() * 0.86);
        return new Color(r, g, b);
    }

    /** 以抗锯齿模式绘制圆角矩形（填充）。 */
    public static void fillRound(java.awt.Graphics2D g, int x, int y, int w, int h,
                                 int r, Color color) {
        java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
        g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setColor(color);
        g2.fillRoundRect(x, y, w, h, r * 2, r * 2);
        g2.dispose();
    }

    /** 绘制圆角矩形边框。 */
    public static void drawRound(java.awt.Graphics2D g, int x, int y, int w, int h,
                                 int r, Color color) {
        java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
        g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setColor(color);
        g2.drawRoundRect(x, y, w, h, r * 2, r * 2);
        g2.dispose();
    }
}
