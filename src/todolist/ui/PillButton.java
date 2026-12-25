package todolist.ui;

import java.awt.Color;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;

import javax.accessibility.AccessibleContext;
import javax.accessibility.AccessibleRole;
import javax.swing.AbstractAction;
import javax.swing.KeyStroke;
import javax.swing.JComponent;

/**
 * 胶囊形按钮（纯手绘组件，不依赖任何第三方 UI 库）。
 * <p>通过重写 paintComponent 自绘背景、文字和悬停/按下效果，
 * 让按钮呈现现代扁平化设计风格；支持渐变主色与普通浅色两种样式。</p>
 */
public class PillButton extends JComponent {

    private static final long serialVersionUID = 1L;

    /** 按钮显示文本 */
    private String text;
    /** 是否为主按钮（渐变蓝底白字），否则为浅底深字 */
    private final boolean primary;
    /** 鼠标是否悬停在按钮上 */
    private boolean hover = false;
    /** 鼠标是否按下 */
    private boolean pressed = false;
    /** 点击监听者（自己维护，避免与 MouseListener 冲突） */
    private final List<Runnable> actions = new ArrayList<Runnable>();

    /** 构造主按钮（渐变蓝底白字）。 */
    public PillButton(String text) {
        this(text, true);
    }

    public PillButton(String text, boolean primary) {
        this.text = text;
        this.primary = primary;
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setOpaque(false);
        MouseAdapter ma = new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                if (!isEnabled()) {
                    return;
                }
                hover = true;
                repaint();
            }

            @Override
            public void mouseExited(MouseEvent e) {
                hover = false;
                pressed = false;
                repaint();
            }

            @Override
            public void mousePressed(MouseEvent e) {
                if (!isEnabled()) {
                    return;
                }
                pressed = true;
                repaint();
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                pressed = false;
                if (isEnabled() && contains(e.getPoint())) {
                    fireActions();
                }
                repaint();
            }
        };
        addMouseListener(ma);
        setFocusable(true);
        getAccessibleContext().setAccessibleName(text);
        getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0),
                "activate");
        getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0),
                "activate");
        getActionMap().put("activate", new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                fireActions();
            }
        });
        addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                repaint();
            }

            @Override
            public void focusLost(FocusEvent e) {
                repaint();
            }
        });
    }

    @Override
    public AccessibleContext getAccessibleContext() {
        if (accessibleContext == null) {
            accessibleContext = new AccessibleJComponent() {
                private static final long serialVersionUID = 1L;

                @Override
                public AccessibleRole getAccessibleRole() {
                    return AccessibleRole.PUSH_BUTTON;
                }
            };
        }
        return accessibleContext;
    }

    /** 注册点击回调（可以使用 lambda）。 */
    public void onClick(Runnable action) {
        actions.add(action);
    }

    private void fireActions() {
        if (!isEnabled()) {
            return;
        }
        for (Runnable r : actions) {
            r.run();
        }
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        if (!enabled) {
            hover = false;
            pressed = false;
        }
        setCursor(Cursor.getPredefinedCursor(
                enabled ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
        repaint();
    }

    public void setText(String text) {
        this.text = text;
        getAccessibleContext().setAccessibleName(text);
        repaint();
    }

    @Override
    public void setToolTipText(String text) {
        super.setToolTipText(text);
        getAccessibleContext().setAccessibleDescription(text);
    }

    @Override
    public void addMouseListener(MouseListener l) {
        super.addMouseListener(l);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        int w = getWidth(), h = getHeight();
        boolean enabled = isEnabled();
        if (!enabled) {
            g2.setColor(Theme.FIELD_BG);
            g2.fillRoundRect(0, 0, w, h, h, h);
            g2.setColor(Theme.TEXT_DONE);
        } else if (primary) {
            // 主按钮：渐变蓝底；悬停加深、按下再加深
            boolean emphasized = pressed || isFocusOwner();
            Color c1 = emphasized ? Theme.PRIMARY_DARK
                    : (hover ? Theme.PRIMARY : Theme.PRIMARY);
            g2.setPaint(new GradientPaint(0, 0, c1, w, h,
                    emphasized ? c1 : Theme.PRIMARY_DARK));
            g2.fillRoundRect(0, 0, w, h, h, h);
            g2.setColor(Color.WHITE);
        } else {
            // 次按钮：浅灰底深字
            g2.setColor(hover ? Theme.tint(Theme.PRIMARY) : Theme.FIELD_BG);
            g2.fillRoundRect(0, 0, w, h, h, h);
            g2.setColor(Theme.TEXT_MAIN);
        }

        // 居中绘制文本
        FontMetrics fm = g2.getFontMetrics(Theme.font(primary ? Font.BOLD : Font.PLAIN, 13));
        int tx = (w - fm.stringWidth(text)) / 2;
        int ty = (h - fm.getHeight()) / 2 + fm.getAscent();
        g2.setFont(Theme.font(primary ? Font.BOLD : Font.PLAIN, 13));
        g2.drawString(text, tx, ty);
        if (isFocusOwner()) {
            g2.setColor(primary ? Color.WHITE : Theme.PRIMARY);
            g2.setStroke(new java.awt.BasicStroke(2f));
            g2.drawRoundRect(1, 1, w - 3, h - 3, h - 2, h - 2);
        }
        g2.dispose();
    }
}
