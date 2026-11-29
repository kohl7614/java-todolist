package todolist.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.JOptionPane;

import todolist.exception.TaskStorageException;
import todolist.exception.TaskValidationException;
import todolist.filter.CategoryFilter;
import todolist.filter.StatusFilter;
import todolist.model.Task;
import todolist.service.TaskChangeListener;
import todolist.service.TaskService;

/**
 * 主窗口：整个应用的界面骨架。
 * <p>布局为经典的三段式——左侧导航栏（视图切换 + 分类快捷过滤）、
 * 顶部工具栏（当前视图标题 + 实时搜索 + 新建按钮）、中部内容区
 * （任务列表 / 统计面板，用 CardLayout 切换）、底部状态栏。
 * 主窗口自身也注册为观察者，负责刷新窗口标题与状态栏数字。</p>
 */
public class MainFrame extends JFrame implements TaskChangeListener {

    private static final long serialVersionUID = 1L;

    /** 分类快捷过滤栏使用的分类名 */
    private static final String[] CATEGORIES = {"工作", "学习", "生活", "其他"};

    private final TaskService service;

    // ---------- 视图组件 ----------
    private TaskListPanel taskListPanel;
    private StatsPanel statsPanel;
    private JPanel contentView;
    private java.awt.CardLayout contentCards;
    private RoundTextField searchField;
    private PillButton addBtn;
    private javax.swing.JLabel viewTitle;
    private javax.swing.JLabel statusLabel;
    /** 左侧导航按钮（全部/待办/已完成/统计） */
    private NavButton navAll, navTodo, navDone, navStats;
    /** 分类快捷过滤按钮（切换主视图时需要取消它们的选中态） */
    private final java.util.List<NavButton> categoryNavs = new java.util.ArrayList<NavButton>();
    /** 当前选中的导航按钮 */
    private NavButton activeNav;

    public MainFrame(TaskService service) {
        this.service = service;
        setTitle("To-Do List 任务清单管理系统");
        setSize(1080, 720);
        setMinimumSize(new Dimension(920, 620));
        setLocationRelativeTo(null);                       // 屏幕居中
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        getContentPane().setBackground(Theme.BG);

        buildSidebar();
        buildMainArea();
        // 注册观察者（注册顺序即通知顺序）：先刷新任务列表与统计面板，最后更新状态栏
        service.addChangeListener(taskListPanel);
        service.addChangeListener(statsPanel);
        service.addChangeListener(this);
        // 后台保存失败时的友好提示（回调来自后台线程，须切回界面线程弹窗）
        service.setSaveFailureHandler(new java.util.function.Consumer<String>() {
            @Override
            public void accept(final String message) {
                javax.swing.SwingUtilities.invokeLater(new Runnable() {
                    @Override
                    public void run() {
                        JOptionPane.showMessageDialog(MainFrame.this,
                                "数据自动保存失败：" + message
                                        + "\n\n请检查磁盘空间或文件权限，本次修改可能未写入磁盘。",
                                "自动保存失败", JOptionPane.WARNING_MESSAGE);
                    }
                });
            }
        });

        // 默认选中「全部任务」视图
        switchView(navAll, null, "全部任务", "暂无任务，点击右上角「新建任务」开始记录吧！");
    }

    // ==================== 左侧导航栏 ====================

    private void buildSidebar() {
        JPanel sidebar = new JPanel();
        sidebar.setLayout(new BoxLayout(sidebar, BoxLayout.Y_AXIS));
        sidebar.setBackground(Theme.CARD);
        sidebar.setPreferredSize(new Dimension(200, 0));
        sidebar.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, Theme.LINE));

        // 应用 Logo 区（自绘）
        JPanel logo = new JPanel() {
            private static final long serialVersionUID = 1L;

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                // 圆角渐变方块 Logo
                java.awt.GradientPaint gp = new java.awt.GradientPaint(
                        14, 10, Theme.PRIMARY, 46, 42, new Color(0x22B8A6));
                g2.setPaint(gp);
                g2.fillRoundRect(14, 10, 34, 34, 10, 10);
                g2.setColor(Color.WHITE);
                g2.setStroke(new java.awt.BasicStroke(2.6f, java.awt.BasicStroke.CAP_ROUND,
                        java.awt.BasicStroke.JOIN_ROUND));
                g2.drawLine(22, 27, 27, 32);    // 对勾第一笔
                g2.drawLine(27, 32, 39, 20);    // 对勾第二笔
                g2.dispose();
            }
        };
        logo.setBackground(Theme.CARD);
        logo.setPreferredSize(new Dimension(200, 56));
        logo.setMaximumSize(new Dimension(200, 56));   // 固定高度，防止被 BoxLayout 拉伸
        sidebar.add(logo);

        javax.swing.JLabel appName = new javax.swing.JLabel("To-Do List", javax.swing.SwingConstants.CENTER);
        appName.setFont(Theme.font(Font.BOLD, 18));
        appName.setForeground(Theme.TEXT_MAIN);
        appName.setAlignmentX(0.5f);
        sidebar.add(appName);
        javax.swing.JLabel subTitle = new javax.swing.JLabel("任务清单管理系统", javax.swing.SwingConstants.CENTER);
        subTitle.setFont(Theme.font(Font.PLAIN, 12));
        subTitle.setForeground(Theme.TEXT_SUB);
        subTitle.setAlignmentX(0.5f);
        subTitle.setBorder(BorderFactory.createEmptyBorder(2, 0, 18, 0));
        sidebar.add(subTitle);

        // 四个主视图导航按钮
        navAll = new NavButton("全部任务", Icon.LIST);
        navTodo = new NavButton("待办事项", Icon.CIRCLE);
        navDone = new NavButton("已完成", Icon.CHECK);
        navStats = new NavButton("统计分析", Icon.BARS);
        addNavAction(navAll, new Runnable() {
            public void run() {
                clearSearch();
                switchView(navAll, null, "全部任务", "暂无任务，点击右上角「新建任务」开始记录吧！");
            }
        });
        addNavAction(navTodo, new Runnable() {
            public void run() {
                clearSearch();
                switchView(navTodo, new StatusFilter(Boolean.FALSE), "待办事项", "太棒了，没有待办任务！");
            }
        });
        addNavAction(navDone, new Runnable() {
            public void run() {
                clearSearch();
                switchView(navDone, new StatusFilter(Boolean.TRUE), "已完成", "还没有已完成的任务");
            }
        });
        addNavAction(navStats, new Runnable() {
            public void run() {
                activeNav = navStats;
                selectOnly(navStats);
                viewTitle.setText("统计分析");
                contentCards.show(contentView, "stats");
                setStatusText();
            }
        });
        sidebar.add(navAll);
        sidebar.add(navTodo);
        sidebar.add(navDone);
        sidebar.add(navStats);

        // 分类快捷过滤
        sidebar.add(Box.createVerticalStrut(18));
        javax.swing.JLabel catTitle = new javax.swing.JLabel("  按分类查看");
        catTitle.setFont(Theme.font(Font.PLAIN, 12));
        catTitle.setForeground(Theme.TEXT_SUB);
        catTitle.setAlignmentX(0.5f);
        sidebar.add(catTitle);
        sidebar.add(Box.createVerticalStrut(6));
        for (final String cat : CATEGORIES) {
            NavButton b = new NavButton(cat, Icon.DOT, Theme.categoryColor(cat));
            categoryNavs.add(b);
            addNavAction(b, new Runnable() {
                public void run() {
                    clearSearch();
                    switchView(b, new CategoryFilter(cat), "分类 · " + cat, "该分类下暂无任务");
                }
            });
            sidebar.add(b);
        }

        // 底部版本信息
        sidebar.add(Box.createVerticalGlue());
        javax.swing.JLabel ver = new javax.swing.JLabel("  Java 课程设计 · v1.0");
        ver.setFont(Theme.font(Font.PLAIN, 11));
        ver.setForeground(new Color(0xC0C5D2));
        ver.setBorder(BorderFactory.createEmptyBorder(0, 0, 14, 0));
        sidebar.add(ver);

        getContentPane().add(sidebar, BorderLayout.WEST);
    }

    private void addNavAction(NavButton btn, final Runnable action) {
        btn.onClick(new Runnable() {
            public void run() {
                action.run();
            }
        });
    }

    // ==================== 主内容区 ====================

    private void buildMainArea() {
        JPanel main = new JPanel(new BorderLayout());
        main.setBackground(Theme.BG);

        // ---------- 顶部工具栏 ----------
        JPanel toolbar = new JPanel(new BorderLayout());
        toolbar.setBackground(Theme.CARD);
        toolbar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.LINE),
                BorderFactory.createEmptyBorder(14, 20, 14, 20)));
        viewTitle = new javax.swing.JLabel("全部任务");
        viewTitle.setFont(Theme.font(Font.BOLD, 19));
        viewTitle.setForeground(Theme.TEXT_MAIN);
        toolbar.add(viewTitle, BorderLayout.WEST);

        JPanel rightTools = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 12, 0));
        rightTools.setBackground(Theme.CARD);
        searchField = new RoundTextField("搜索任务标题 / 备注");
        searchField.setPreferredSize(new Dimension(220, 36));
        searchField.onTextChanged(new Runnable() {
            public void run() {
                // 实时搜索：每次输入变化都重建列表（与当前导航视图叠加过滤）
                String kw = searchField.getTextTrimmed();
                todolist.filter.TaskFilter base = currentBaseFilter;
                todolist.filter.TaskFilter f = kw.isEmpty() ? base
                        : (base == null ? new todolist.filter.KeywordFilter(kw) : base.and(new todolist.filter.KeywordFilter(kw)));
                taskListPanel.applyFilter(f, "没有找到匹配的任务");
            }
        });
        rightTools.add(searchField);

        addBtn = new PillButton("＋ 新建任务");
        addBtn.setPreferredSize(new Dimension(120, 36));
        addBtn.onClick(new Runnable() {
            public void run() {
                new TaskEditorDialog(MainFrame.this, service, null).setVisible(true);
            }
        });
        rightTools.add(addBtn);
        toolbar.add(rightTools, BorderLayout.EAST);
        main.add(toolbar, BorderLayout.NORTH);

        // ---------- 中部：卡片切换（列表 / 统计） ----------
        taskListPanel = new TaskListPanel(this, service);
        statsPanel = new StatsPanel(service);
        contentCards = new java.awt.CardLayout();
        contentView = new JPanel(contentCards);
        contentView.setBackground(Theme.BG);
        contentView.add(taskListPanel, "list");
        contentView.add(statsPanel, "stats");
        main.add(contentView, BorderLayout.CENTER);

        // ---------- 底部状态栏 ----------
        JPanel statusBar = new JPanel(new BorderLayout());
        statusBar.setBackground(Theme.CARD);
        statusBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.LINE),
                BorderFactory.createEmptyBorder(8, 20, 8, 20)));
        statusLabel = new javax.swing.JLabel();
        statusLabel.setFont(Theme.font(Font.PLAIN, 12));
        statusLabel.setForeground(Theme.TEXT_SUB);
        statusBar.add(statusLabel, BorderLayout.WEST);
        javax.swing.JLabel tip = new javax.swing.JLabel("双击卡片可快速编辑 · 数据自动保存");
        tip.setFont(Theme.font(Font.PLAIN, 12));
        tip.setForeground(new Color(0xC0C5D2));
        statusBar.add(tip, BorderLayout.EAST);
        main.add(statusBar, BorderLayout.SOUTH);

        getContentPane().add(main, BorderLayout.CENTER);
    }

    /** 搜索叠加前的基准筛选器（由导航视图决定） */
    private todolist.filter.TaskFilter currentBaseFilter;

    /** 切换到某个列表视图：更新导航选中态、标题、筛选器。 */
    private void switchView(NavButton nav, todolist.filter.TaskFilter filter,
                            String title, String emptyHint) {
        this.currentBaseFilter = filter;
        activeNav = nav;
        selectOnly(nav);
        viewTitle.setText(title);
        taskListPanel.applyFilter(filter, emptyHint);
        contentCards.show(contentView, "list");
        setStatusText();
    }

    /** 只让一个导航按钮保持选中（其余主视图与分类按钮全部取消）。 */
    private void selectOnly(NavButton nav) {
        navAll.setSelected(nav == navAll);
        navTodo.setSelected(nav == navTodo);
        navDone.setSelected(nav == navDone);
        navStats.setSelected(nav == navStats);
        for (NavButton b : categoryNavs) {
            b.setSelected(b == nav);
        }
    }

    private void clearSearch() {
        searchField.clear();
    }

    // ==================== 观察者回调 ====================

    @Override
    public void onTasksChanged() {
        setTitle("To-Do List 任务清单管理系统");
        setStatusText();
    }

    /** 刷新底部状态栏的任务数量摘要。 */
    private void setStatusText() {
        todolist.service.TaskStats s = service.statistics();
        statusLabel.setText(String.format("共 %d 项任务 · 待办 %d · 已完成 %d · 逾期 %d",
                s.getTotal(), s.getTodoCount(), s.getDoneCount(), s.getOverdueCount()));
    }

    /** 在窗口上弹出友好的业务异常提示（供内部模块复用）。 */
    void showBusinessError(Exception ex) {
        JOptionPane.showMessageDialog(this, ex.getMessage(), "提示", JOptionPane.WARNING_MESSAGE);
    }

    // ==================== 视图切换辅助方法（包内可见） ====================
    // 主要供截图工具 todolist.tools.ScreenshotTool 复用，效果与点击导航一致。

    public void switchToAllForScreenshot() {        clearSearch();
        switchView(navAll, null, "全部任务", "暂无任务，点击右上角「新建任务」开始记录吧！");
    }

    public void switchToTodoViewForScreenshot() {
        clearSearch();
        switchView(navTodo, new StatusFilter(Boolean.FALSE), "待办事项", "太棒了，没有待办任务！");
    }

    public void switchToStatsForScreenshot() {
        clearSearch();
        activeNav = navStats;
        selectOnly(navStats);
        viewTitle.setText("统计分析");
        contentCards.show(contentView, "stats");
        setStatusText();
    }

    /** 模拟在搜索框输入关键词（叠加当前视图的基准筛选器）。 */
    public void searchForScreenshot(String keyword) {
        searchField.setText(keyword);
        String kw = keyword.trim();
        todolist.filter.TaskFilter base = currentBaseFilter;
        todolist.filter.TaskFilter f = kw.isEmpty() ? base
                : (base == null ? new todolist.filter.KeywordFilter(kw)
                        : base.and(new todolist.filter.KeywordFilter(kw)));
        taskListPanel.applyFilter(f, "没有找到匹配的任务");
    }

    public void resetSearchForScreenshot() {
        clearSearch();
        taskListPanel.applyFilter(currentBaseFilter, "暂无任务");
    }

    // ==================== 导航按钮组件 ====================

    /** 简单的矢量图标枚举：每种图标对应一组绘制指令。 */
    private enum Icon {
        LIST, CIRCLE, CHECK, BARS, DOT
    }

    /**
     * 左侧导航按钮：白底扁平，选中时淡蓝底 + 主色文字 + 左侧蓝色圆角条，
     * 图标全部用 Graphics2D 矢量绘制，无需图片资源。
     */
    private class NavButton extends JComponent {

        private static final long serialVersionUID = 1L;

        private final String text;
        private final Icon icon;
        private final Color iconColor;
        private boolean selected = false;
        private boolean hover = false;
        private final java.util.List<Runnable> actions = new java.util.ArrayList<Runnable>();

        NavButton(String text, Icon icon) {
            this(text, icon, null);
        }

        NavButton(String text, Icon icon, Color iconColor) {
            this.text = text;
            this.icon = icon;
            this.iconColor = iconColor;
            setOpaque(false);
            setAlignmentX(0.5f);
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
            setPreferredSize(new Dimension(200, 40));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new java.awt.event.MouseAdapter() {
                @Override
                public void mouseEntered(java.awt.event.MouseEvent e) {
                    hover = true;
                    repaint();
                }

                @Override
                public void mouseExited(java.awt.event.MouseEvent e) {
                    hover = false;
                    repaint();
                }

                @Override
                public void mouseClicked(java.awt.event.MouseEvent e) {
                    for (Runnable r : actions) {
                        r.run();
                    }
                }
            });
        }

        void onClick(Runnable action) {
            actions.add(action);
        }

        void setSelected(boolean s) {
            selected = s;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                    RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();

            if (selected) {
                // 选中态：淡蓝底
                Theme.fillRound(g2, 10, 4, w - 20, h - 8, 10, new Color(0xEBF0FF));
                // 左侧主色圆角条
                g2.setColor(Theme.PRIMARY);
                g2.fillRoundRect(6, h / 2 - 9, 4, 18, 2, 2);
            } else if (hover) {
                Theme.fillRound(g2, 10, 4, w - 20, h - 8, 10, new Color(0xF3F5FA));
            }

            Color fg = selected ? Theme.PRIMARY : (hover ? Theme.TEXT_MAIN : Theme.TEXT_SUB);
            int iconX = 26;
            int cy = h / 2;
            paintIcon(g2, iconX, cy, selected ? Theme.PRIMARY
                    : (iconColor != null ? iconColor : Theme.TEXT_SUB));
            g2.setFont(Theme.font(selected ? Font.BOLD : Font.PLAIN, 14));
            g2.setColor(fg);
            g2.drawString(text, iconX + 26, cy + 5);
            g2.dispose();
        }

        /** 按图标类型绘制简单矢量图形。 */
        private void paintIcon(Graphics2D g2, int x, int cy, Color color) {
            g2.setColor(color);
            g2.setStroke(new java.awt.BasicStroke(2f, java.awt.BasicStroke.CAP_ROUND,
                    java.awt.BasicStroke.JOIN_ROUND));
            switch (icon) {
                case LIST:   // 清单：三条横线
                    for (int i = 0; i < 3; i++) {
                        g2.drawLine(x, cy - 6 + i * 6, x + 14, cy - 6 + i * 6);
                    }
                    break;
                case CIRCLE: // 待办：空心圆
                    g2.drawOval(x + 1, cy - 7, 14, 14);
                    break;
                case CHECK:  // 已完成：实心圆 + 对勾
                    g2.fillOval(x + 1, cy - 7, 14, 14);
                    g2.setColor(Color.WHITE);
                    g2.drawLine(x + 4, cy, x + 7, cy + 3);
                    g2.drawLine(x + 7, cy + 3, x + 12, cy - 4);
                    break;
                case BARS:   // 统计：三根柱子
                    g2.fillRect(x + 1, cy + 2, 4, 6);
                    g2.fillRect(x + 6, cy - 3, 4, 11);
                    g2.fillRect(x + 11, cy - 8, 4, 16);
                    break;
                case DOT:    // 分类：圆点
                    g2.fillOval(x + 4, cy - 4, 8, 8);
                    break;
            }
        }
    }
}
