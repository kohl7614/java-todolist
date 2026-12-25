package todolist.ui;

import java.awt.BorderLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;

import javax.swing.JTextField;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

/**
 * 圆角搜索输入框。
 * <p>外层组件负责绘制圆角底与占位提示文字，内部嵌入一个无边框的
 * JTextField 接收输入。支持注册「输入变化」回调，实现实时搜索。</p>
 */
public class RoundTextField extends javax.swing.JComponent {

    private static final long serialVersionUID = 1L;

    /** 内嵌的文本输入框 */
    private final JTextField field = new JTextField();
    /** 输入框为空时显示的灰色提示文字 */
    private final String placeholder;
    /** 每次输入内容变化后的回调（用于实时搜索） */
    private Runnable onChanged;
    /** 左侧是否显示放大镜（搜索框显示，快捷输入框隐藏） */
    private final boolean showIcon;

    public RoundTextField(String placeholder) {
        this(placeholder, true);
    }

    public RoundTextField(String placeholder, boolean showIcon) {
        this.placeholder = placeholder;
        this.showIcon = showIcon;
        setLayout(new BorderLayout());
        setOpaque(false);

        field.setBorder(null);
        field.setOpaque(false);
        field.setFont(Theme.font(java.awt.Font.PLAIN, 13));
        field.setForeground(Theme.TEXT_MAIN);
        field.getAccessibleContext().setAccessibleName(placeholder);
        add(field, BorderLayout.CENTER);

        // 失去焦点时刷新一次，保证占位文字正确显隐
        field.addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
                repaint();
            }
        });
    }

    /** 文本变化回调注册（输入框内容每次增删字符都会触发）。 */
    public void onTextChanged(Runnable callback) {
        this.onChanged = callback;
        field.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { fire(); }
            @Override public void removeUpdate(DocumentEvent e) { fire(); }
            @Override public void changedUpdate(DocumentEvent e) { fire(); }
            private void fire() {
                repaint();
                if (onChanged != null) {
                    onChanged.run();
                }
            }
        });
    }

    /** 注册回车提交回调。 */
    public void onSubmit(Runnable callback) {
        final Runnable action = callback;
        field.addActionListener(new java.awt.event.ActionListener() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                if (action != null) {
                    action.run();
                }
            }
        });
    }

    /** 把键盘焦点放到内部输入框。 */
    public boolean focusInput() {
        return field.requestFocusInWindow();
    }

    /** 取得当前输入文本（去首尾空白）。 */
    public String getTextTrimmed() {
        return field.getText().trim();
    }

    /** 清空输入框内容。 */
    public void clear() {
        field.setText("");
    }

    /** 直接设置输入框内容（会触发文本变化回调）。 */
    public void setText(String text) {
        field.setText(text);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        // 圆角浅灰底
        g2.setColor(Theme.FIELD_BG);
        g2.fillRoundRect(0, 0, getWidth(), getHeight(), getHeight(), getHeight());
        // 无输入且无焦点时绘制灰色占位提示（放大镜图标用矢量绘制，避免字体缺字形）
        if (field.getText().isEmpty() && !field.hasFocus()) {
            g2.setFont(Theme.font(java.awt.Font.PLAIN, 13));
            g2.setColor(Theme.TEXT_SUB);
            java.awt.FontMetrics fm = g2.getFontMetrics();
            int ty = (getHeight() - fm.getHeight()) / 2 + fm.getAscent();
            // 矢量放大镜：小圆 + 手柄
            if (showIcon) {
                g2.setStroke(new java.awt.BasicStroke(1.6f, java.awt.BasicStroke.CAP_ROUND,
                        java.awt.BasicStroke.JOIN_ROUND));
                g2.drawOval(12, getHeight() / 2 - 8, 9, 9);
                g2.drawLine(20, getHeight() / 2 + 2, 24, getHeight() / 2 + 6);
                g2.drawString(placeholder, 32, ty);
            } else {
                g2.drawString(placeholder, 12, ty);
            }
        }
        g2.dispose();
        super.paintComponent(g);
    }

    @Override
    protected void paintBorder(Graphics g) {
        // 边框由 paintComponent 的圆角底承担，这里留空
    }
}
