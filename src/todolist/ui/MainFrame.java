package todolist.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.prefs.Preferences;

import javax.accessibility.AccessibleContext;
import javax.accessibility.AccessibleRole;
import javax.swing.AbstractAction;
import javax.swing.ActionMap;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.InputMap;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.plaf.FontUIResource;

import todolist.exception.TaskValidationException;
import todolist.filter.KeywordFilter;
import todolist.filter.StatusFilter;
import todolist.filter.TagFilter;
import todolist.filter.TaskFilter;
import todolist.filter.TodayFilter;
import todolist.model.Priority;
import todolist.model.Task;
import todolist.reminder.Reminder;
import todolist.reminder.ReminderMonitor;
import todolist.reminder.ReminderNotifier;
import todolist.reminder.ReminderSnoozeHandler;
import todolist.service.FocusPlanner;
import todolist.service.TaskChangeListener;
import todolist.service.TaskChangeSet;
import todolist.service.TaskService;
import todolist.smart.NaturalLanguageParser;
import todolist.smart.ParsedInput;
import todolist.storage.FocusHistoryStore;

/**
 * 主窗口：把命令事件内核接到所有视图、快捷键、撤销提示条与通知上。
 */
public class MainFrame extends JFrame implements TaskChangeListener {

    private static final long serialVersionUID = 1L;
    private static final String[] CATEGORIES = {"工作", "学习", "生活", "其他"};

    private final TaskService service;
    private final ReminderMonitor reminderMonitor;
    private final ReminderNotifier reminderNotifier;
    private final FocusHistoryStore focusHistoryStore;
    private final NaturalLanguageParser quickParser;

    private TaskListPanel taskListPanel;
    private StatsPanel statsPanel;
    private QuadrantPanel quadrantPanel;
    private TrashPanel trashPanel;
    private JPanel contentView;
    private CardLayout contentCards;
    private RoundTextField searchField;
    private RoundTextField quickField;
    private PillButton undoBtn;
    private PillButton redoBtn;
    private JLabel viewTitle;
    private JLabel statusLabel;
    private JLabel undoBannerLabel;
    private JPanel undoBanner;
    private javax.swing.Timer undoBannerTimer;
    private javax.swing.Timer reminderTimer;
    private JPanel tagBar;
    private JPanel tagChipPanel;
    private String selectedTag;
    private JPanel batchBar;
    private JLabel batchCountLabel;
    private PillButton batchModeButton;
    private PillButton batchSelectAllButton;
    private final List<PillButton> batchActionButtons = new ArrayList<PillButton>();
    private boolean listViewShowing;

    private NavButton navAll;
    private NavButton navTodo;
    private NavButton navDone;
    private NavButton navToday;
    private NavButton navQuadrants;
    private NavButton navStats;
    private NavButton navTrash;
    private final List<NavButton> categoryNavs = new ArrayList<NavButton>();
    private NavButton activeNav;
    private TaskFilter currentBaseFilter;
    private String currentEmptyHint = "暂无任务，点击右上角「新建任务」开始记录吧！";
    private boolean listenersAttached;

    public MainFrame(TaskService service) {
        this(service, new ReminderMonitor(), FocusHistoryStore.inMemory());
    }

    public MainFrame(TaskService service, ReminderMonitor reminderMonitor) {
        this(service, reminderMonitor, FocusHistoryStore.inMemory());
    }

    public MainFrame(TaskService service, ReminderMonitor reminderMonitor,
                     FocusHistoryStore focusHistoryStore) {
        this.service = service;
        this.reminderMonitor = reminderMonitor == null ? new ReminderMonitor() : reminderMonitor;
        this.focusHistoryStore = focusHistoryStore == null
                ? FocusHistoryStore.inMemory() : focusHistoryStore;
        this.reminderNotifier = new SwingReminderNotifier(new ReminderSnoozeHandler() {
            @Override
            public void onSnooze(Reminder reminder, int minutes) {
                MainFrame.this.reminderMonitor.snooze(reminder, minutes,
                        LocalDateTime.now(service.getClock()));
            }
        });
        this.quickParser = new NaturalLanguageParser(service.getClock());
        setTitle("To-Do List 任务清单管理系统");
        setSize(1120, 740);
        setMinimumSize(new Dimension(980, 640));
        setLocationRelativeTo(null);
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        getContentPane().setBackground(Theme.BG);

        buildSidebar();
        buildMainArea();
        attachService();
        installShortcuts();
        startReminderTimer();
        showAllTasks();
        refreshTagChips();
        updateBatchUi();
        updateUndoRedoButtons();
    }

    // ==================== 左侧导航 ====================

    private void buildSidebar() {
        JPanel sidebar = new JPanel();
        sidebar.setLayout(new BoxLayout(sidebar, BoxLayout.Y_AXIS));
        sidebar.setBackground(Theme.CARD);
        sidebar.setPreferredSize(new Dimension(200, 0));
        sidebar.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, Theme.LINE));

        JPanel logo = new JPanel() {
            private static final long serialVersionUID = 1L;

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                        RenderingHints.VALUE_ANTIALIAS_ON);
                GradientPaint gp = new GradientPaint(14, 10, Theme.PRIMARY, 46, 42, Theme.ACCENT);
                g2.setPaint(gp);
                g2.fillRoundRect(14, 10, 34, 34, 10, 10);
                g2.setColor(Color.WHITE);
                g2.setStroke(new java.awt.BasicStroke(2.6f,
                        java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
                g2.drawLine(22, 27, 27, 32);
                g2.drawLine(27, 32, 39, 20);
                g2.dispose();
            }
        };
        logo.setBackground(Theme.CARD);
        logo.setPreferredSize(new Dimension(200, 56));
        logo.setMaximumSize(new Dimension(200, 56));
        sidebar.add(logo);

        JLabel appName = new JLabel("To-Do List", JLabel.CENTER);
        appName.setFont(Theme.font(Font.BOLD, 18));
        appName.setForeground(Theme.TEXT_MAIN);
        appName.setAlignmentX(Component.CENTER_ALIGNMENT);
        sidebar.add(appName);
        JLabel subTitle = new JLabel("任务清单管理系统", JLabel.CENTER);
        subTitle.setFont(Theme.font(Font.PLAIN, 12));
        subTitle.setForeground(Theme.TEXT_SUB);
        subTitle.setAlignmentX(Component.CENTER_ALIGNMENT);
        subTitle.setBorder(BorderFactory.createEmptyBorder(2, 0, 12, 0));
        sidebar.add(subTitle);

        navAll = new NavButton("全部任务", Icon.LIST);
        navTodo = new NavButton("待办事项", Icon.CIRCLE);
        navDone = new NavButton("已完成", Icon.CHECK);
        navToday = new NavButton("今日聚焦", Icon.TODAY);
        NavButton agentNav = new NavButton("任务规划 Agent", Icon.SPARK);
        navQuadrants = new NavButton("四象限", Icon.GRID);
        navStats = new NavButton("统计分析", Icon.BARS);
        NavButton reviewNav = new NavButton("周复盘", Icon.WEEKLY);
        navTrash = new NavButton("回收站", Icon.TRASH);

        addNavAction(navAll, new Runnable() {
            @Override
            public void run() {
                showAllTasks();
            }
        });
        addNavAction(navTodo, new Runnable() {
            @Override
            public void run() {
                clearSearch();
                switchView(navTodo, new StatusFilter(Boolean.FALSE), "待办事项",
                        "太棒了，没有待办任务！", null);
            }
        });
        addNavAction(navDone, new Runnable() {
            @Override
            public void run() {
                clearSearch();
                switchView(navDone, new StatusFilter(Boolean.TRUE), "已完成",
                        "还没有已完成的任务", null);
            }
        });
        addNavAction(navToday, new Runnable() {
            @Override
            public void run() {
                clearSearch();
                LocalDateTime now = LocalDateTime.now(service.getClock());
                switchView(navToday, new TodayFilter(service.getClock()), "今日聚焦",
                        "今天没有到期任务，享受一下吧！", FocusPlanner.comparator(now));
            }
        });
        addNavAction(agentNav, new Runnable() {
            @Override
            public void run() {
                new TaskPlannerDialog(MainFrame.this, service).setVisible(true);
            }
        });
        addNavAction(navQuadrants, new Runnable() {
            @Override
            public void run() {
                clearSearch();
                showAux(navQuadrants, "四象限", "quadrants");
            }
        });
        addNavAction(navStats, new Runnable() {
            @Override
            public void run() {
                clearSearch();
                showAux(navStats, "统计分析", "stats");
            }
        });
        addNavAction(reviewNav, new Runnable() {
            @Override
            public void run() {
                openWeeklyReview();
            }
        });
        addNavAction(navTrash, new Runnable() {
            @Override
            public void run() {
                clearSearch();
                showAux(navTrash, "回收站", "trash");
            }
        });

        sidebar.add(navAll);
        sidebar.add(navTodo);
        sidebar.add(navDone);
        sidebar.add(navToday);
        sidebar.add(agentNav);
        sidebar.add(navQuadrants);
        sidebar.add(navStats);
        sidebar.add(reviewNav);
        sidebar.add(navTrash);

        sidebar.add(Box.createVerticalStrut(12));
        JLabel catTitle = new JLabel("  按分类查看");
        catTitle.setFont(Theme.font(Font.PLAIN, 12));
        catTitle.setForeground(Theme.TEXT_SUB);
        catTitle.setAlignmentX(Component.CENTER_ALIGNMENT);
        sidebar.add(catTitle);
        sidebar.add(Box.createVerticalStrut(4));
        for (final String cat : CATEGORIES) {
            NavButton button = new NavButton(cat, Icon.DOT, Theme.categoryColor(cat));
            categoryNavs.add(button);
            addNavAction(button, new Runnable() {
                @Override
                public void run() {
                    clearSearch();
                    switchView(button, new CategoryFilterAdapter(cat), "分类 · " + cat,
                            "该分类下暂无任务", null);
                }
            });
            sidebar.add(button);
        }

        sidebar.add(Box.createVerticalGlue());
        JPanel footerButtons = new JPanel(new FlowLayout(FlowLayout.CENTER, 4, 0));
        footerButtons.setOpaque(false);
        footerButtons.setAlignmentX(Component.CENTER_ALIGNMENT);
        footerButtons.setMaximumSize(new Dimension(200, 34));
        PillButton themeButton = new PillButton(Theme.isDark() ? "☀ 浅色" : "☾ 深色",
                false);
        themeButton.setPreferredSize(new Dimension(82, 30));
        themeButton.setToolTipText("切换主题，快捷键：" + shortcutLabel('D'));
        themeButton.onClick(new Runnable() {
            @Override
            public void run() {
                toggleTheme();
            }
        });
        PillButton dataButton = new PillButton("▤ 备份", false);
        dataButton.setPreferredSize(new Dimension(82, 30));
        dataButton.setToolTipText("数据与备份：恢复、导入、导出");
        dataButton.onClick(new Runnable() {
            @Override
            public void run() {
                openDataCenter();
            }
        });
        footerButtons.add(themeButton);
        footerButtons.add(dataButton);
        sidebar.add(footerButtons);
        JLabel ver = new JLabel("  Java 课程设计 · v2.6");
        ver.setFont(Theme.font(Font.PLAIN, 11));
        ver.setForeground(Theme.TEXT_DONE);
        ver.setAlignmentX(Component.CENTER_ALIGNMENT);
        ver.setBorder(BorderFactory.createEmptyBorder(6, 0, 10, 0));
        sidebar.add(ver);
        getContentPane().add(sidebar, BorderLayout.WEST);
    }

    private void openDataCenter() {
        todolist.storage.BackupService backups = service.getBackupService();
        if (backups == null) {
            JOptionPane.showMessageDialog(this,
                    "当前数据源是内存模式，没有可用的文件备份。\n"
                            + "请确认数据文件路径可写后重启应用。",
                    "数据与备份", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        new DataCenterDialog(this, service, backups).setVisible(true);
    }

    private static final class CategoryFilterAdapter extends TaskFilter {
        private final todolist.filter.CategoryFilter delegate;

        CategoryFilterAdapter(String category) {
            delegate = new todolist.filter.CategoryFilter(category);
        }

        @Override
        public boolean accept(Task task) {
            return delegate.accept(task);
        }
    }

    private void addNavAction(NavButton button, final Runnable action) {
        button.onClick(action);
    }

    // ==================== 主区域 ====================

    private void buildMainArea() {
        JPanel main = new JPanel(new BorderLayout());
        main.setBackground(Theme.BG);

        JPanel top = new JPanel();
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        top.setBackground(Theme.CARD);
        top.add(buildToolbar());
        top.add(buildQuickBar());
        top.add(buildTagBar());
        top.add(buildBatchBar());
        main.add(top, BorderLayout.NORTH);

        taskListPanel = new TaskListPanel(this, service);
        taskListPanel.setSelectionChangedListener(new Runnable() {
            @Override
            public void run() {
                updateBatchUi();
            }
        });
        statsPanel = new StatsPanel(service);
        quadrantPanel = new QuadrantPanel(this, service);
        trashPanel = new TrashPanel(this, service);
        contentCards = new CardLayout();
        contentView = new JPanel(contentCards);
        contentView.setBackground(Theme.BG);
        contentView.add(taskListPanel, "list");
        contentView.add(quadrantPanel, "quadrants");
        JScrollPane statsScroll = new JScrollPane(statsPanel);
        statsScroll.setBorder(null);
        statsScroll.getVerticalScrollBar().setUnitIncrement(18);
        statsScroll.getViewport().setBackground(Theme.BG);
        contentView.add(statsScroll, "stats");
        contentView.add(trashPanel, "trash");
        main.add(contentView, BorderLayout.CENTER);

        JPanel south = new JPanel(new BorderLayout());
        south.setBackground(Theme.CARD);
        south.add(buildUndoBanner(), BorderLayout.NORTH);
        south.add(buildStatusBar(), BorderLayout.SOUTH);
        main.add(south, BorderLayout.SOUTH);
        getContentPane().add(main, BorderLayout.CENTER);
    }

    private JPanel buildToolbar() {
        JPanel toolbar = new JPanel(new BorderLayout());
        toolbar.setBackground(Theme.CARD);
        toolbar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.LINE),
                BorderFactory.createEmptyBorder(13, 20, 12, 20)));
        viewTitle = new JLabel("全部任务");
        viewTitle.setFont(Theme.font(Font.BOLD, 19));
        viewTitle.setForeground(Theme.TEXT_MAIN);
        toolbar.add(viewTitle, BorderLayout.WEST);

        JPanel rightTools = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightTools.setBackground(Theme.CARD);
        searchField = new RoundTextField("搜索标题 / 备注 / 标签");
        searchField.setPreferredSize(new Dimension(178, 34));
        searchField.onTextChanged(new Runnable() {
            @Override
            public void run() {
                applySearchFilter();
            }
        });
        rightTools.add(searchField);

        undoBtn = new PillButton("↶ 撤销", false);
        undoBtn.setPreferredSize(new Dimension(76, 34));
        undoBtn.onClick(new Runnable() {
            @Override
            public void run() {
                service.undo();
            }
        });
        rightTools.add(undoBtn);

        redoBtn = new PillButton("↷ 重做", false);
        redoBtn.setPreferredSize(new Dimension(76, 34));
        redoBtn.onClick(new Runnable() {
            @Override
            public void run() {
                service.redo();
            }
        });
        rightTools.add(redoBtn);

        PillButton focusButton = new PillButton("◷ 专注", false);
        focusButton.setPreferredSize(new Dimension(76, 34));
        focusButton.setToolTipText("打开不阻塞的专注计时器");
        focusButton.onClick(new Runnable() {
            @Override
            public void run() {
                openFocusDialog();
            }
        });
        rightTools.add(focusButton);

        batchModeButton = new PillButton("☑ 批量", false);
        batchModeButton.setPreferredSize(new Dimension(88, 34));
        batchModeButton.setToolTipText("进入批量模式：一次完成、删除或修改多条任务");
        batchModeButton.onClick(new Runnable() {
            @Override
            public void run() {
                toggleBatchMode();
            }
        });
        rightTools.add(batchModeButton);

        PillButton addButton = new PillButton("＋ 新建任务", true);
        addButton.setPreferredSize(new Dimension(116, 34));
        addButton.onClick(new Runnable() {
            @Override
            public void run() {
                openNewTaskDialog();
            }
        });
        rightTools.add(addButton);
        toolbar.add(rightTools, BorderLayout.EAST);
        return toolbar;
    }

    private JPanel buildQuickBar() {
        JPanel quickBar = new JPanel(new BorderLayout(8, 0));
        quickBar.setBackground(Theme.CARD);
        quickBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.LINE),
                BorderFactory.createEmptyBorder(8, 20, 10, 20)));
        quickField = new RoundTextField(
                "一句话添加：明天下午3点 复习高数 #学习 高优先级", false);
        quickField.setPreferredSize(new Dimension(0, 34));
        quickField.onSubmit(new Runnable() {
            @Override
            public void run() {
                quickAdd();
            }
        });
        quickBar.add(quickField, BorderLayout.CENTER);
        PillButton quickButton = new PillButton("添加", true);
        quickButton.setPreferredSize(new Dimension(68, 34));
        quickButton.onClick(new Runnable() {
            @Override
            public void run() {
                quickAdd();
            }
        });
        quickBar.add(quickButton, BorderLayout.EAST);
        return quickBar;
    }

    private JPanel buildTagBar() {
        tagBar = new JPanel(new BorderLayout(8, 0));
        tagBar.setBackground(Theme.CARD);
        tagBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.LINE),
                BorderFactory.createEmptyBorder(5, 20, 5, 20)));
        JLabel label = new JLabel("标签筛选");
        label.setFont(Theme.font(Font.PLAIN, 12));
        label.setForeground(Theme.TEXT_SUB);
        tagBar.add(label, BorderLayout.WEST);

        tagChipPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        tagChipPanel.setOpaque(false);
        JScrollPane scroll = new JScrollPane(tagChipPanel);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        scroll.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_NEVER);
        scroll.setPreferredSize(new Dimension(0, 34));
        scroll.getHorizontalScrollBar().setUnitIncrement(16);
        tagBar.add(scroll, BorderLayout.CENTER);
        tagBar.setVisible(false);
        return tagBar;
    }

    private JPanel buildBatchBar() {
        batchBar = new JPanel(new BorderLayout(8, 0));
        batchBar.setBackground(Theme.tint(Theme.PRIMARY));
        batchBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.LINE),
                BorderFactory.createEmptyBorder(7, 20, 7, 20)));
        batchCountLabel = new JLabel("已选 0 / 可见 0 项");
        batchCountLabel.setFont(Theme.font(Font.BOLD, 13));
        batchCountLabel.setForeground(Theme.PRIMARY_DARK);
        batchBar.add(batchCountLabel, BorderLayout.WEST);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        actions.setOpaque(false);
        batchSelectAllButton = batchButton("全选可见", 82, new Runnable() {
            @Override
            public void run() {
                toggleSelectAllVisible();
            }
        });
        actions.add(batchSelectAllButton);
        addBatchAction(actions, "完成", 58, new Runnable() {
            @Override
            public void run() {
                batchCompleteSelected();
            }
        });
        addBatchAction(actions, "删除", 58, new Runnable() {
            @Override
            public void run() {
                batchDeleteSelected();
            }
        });
        addBatchAction(actions, "优先级", 68, new Runnable() {
            @Override
            public void run() {
                batchSetPrioritySelected();
            }
        });
        addBatchAction(actions, "截止时间", 80, new Runnable() {
            @Override
            public void run() {
                batchSetDueSelected();
            }
        });
        addBatchAction(actions, "加标签", 66, new Runnable() {
            @Override
            public void run() {
                batchAddTagSelected();
            }
        });
        PillButton exit = batchButton("退出批量", 78, new Runnable() {
            @Override
            public void run() {
                setBatchMode(false);
            }
        });
        actions.add(exit);
        batchBar.add(actions, BorderLayout.CENTER);
        batchBar.setVisible(false);
        return batchBar;
    }

    private PillButton batchButton(String text, int width, Runnable action) {
        PillButton button = new PillButton(text, false);
        button.setPreferredSize(new Dimension(width, 30));
        button.onClick(action);
        return button;
    }

    private void addBatchAction(JPanel actions, String text, int width, Runnable action) {
        PillButton button = batchButton(text, width, action);
        batchActionButtons.add(button);
        actions.add(button);
    }

    private JPanel buildUndoBanner() {
        undoBanner = new JPanel(new BorderLayout(8, 0));
        undoBanner.setBackground(Theme.tint(Theme.PRIMARY));
        undoBanner.setBorder(BorderFactory.createEmptyBorder(6, 20, 6, 20));
        undoBannerLabel = new JLabel("");
        undoBannerLabel.setFont(Theme.font(Font.PLAIN, 13));
        undoBannerLabel.setForeground(Theme.TEXT_MAIN);
        undoBanner.add(undoBannerLabel, BorderLayout.CENTER);
        PillButton undoAction = new PillButton("撤销", true);
        undoAction.setPreferredSize(new Dimension(66, 28));
        undoAction.onClick(new Runnable() {
            @Override
            public void run() {
                service.undo();
            }
        });
        undoBanner.add(undoAction, BorderLayout.EAST);
        undoBanner.setVisible(false);
        undoBannerTimer = new javax.swing.Timer(5000, new java.awt.event.ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                undoBanner.setVisible(false);
            }
        });
        undoBannerTimer.setRepeats(false);
        return undoBanner;
    }

    private JPanel buildStatusBar() {
        JPanel statusBar = new JPanel(new BorderLayout());
        statusBar.setBackground(Theme.CARD);
        statusBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.LINE),
                BorderFactory.createEmptyBorder(7, 20, 7, 20)));
        statusLabel = new JLabel();
        statusLabel.setFont(Theme.font(Font.PLAIN, 12));
        statusLabel.setForeground(Theme.TEXT_SUB);
        statusBar.add(statusLabel, BorderLayout.WEST);
        JLabel tip = new JLabel(shortcutLabel('N') + " 新建 · "
                + shortcutLabel('F') + " 搜索 · " + shortcutLabel('Z') + " 撤销 · "
                + shortcutLabel('D') + " 主题 · " + shortcutShiftLabel('F') + " 专注 · "
                + shortcutShiftLabel('R') + " 周复盘 · F1 帮助");
        tip.setFont(Theme.font(Font.PLAIN, 12));
        tip.setForeground(Theme.TEXT_DONE);
        statusBar.add(tip, BorderLayout.EAST);
        return statusBar;
    }

    // ==================== 视图切换与搜索 ====================

    private void showAllTasks() {
        clearSearch();
        switchView(navAll, null, "全部任务",
                "暂无任务，点击右上角「新建任务」开始记录吧！", null);
    }

    private void switchView(NavButton nav, TaskFilter filter, String title,
                            String emptyHint, Comparator<Task> sortComparator) {
        currentBaseFilter = filter;
        currentEmptyHint = emptyHint;
        activeNav = nav;
        selectOnly(nav);
        viewTitle.setText(title);
        taskListPanel.setSortComparator(sortComparator);
        listViewShowing = true;
        batchModeButton.setVisible(true);
        applyFilters();
        contentCards.show(contentView, "list");
        updateTagBarVisibility();
        setStatusText();
    }

    private void showAux(NavButton nav, String title, String card) {
        if (taskListPanel.isSelectionMode()) {
            setBatchMode(false);
        } else if (batchBar != null) {
            batchBar.setVisible(false);
        }
        currentBaseFilter = null;
        activeNav = nav;
        selectOnly(nav);
        viewTitle.setText(title);
        listViewShowing = false;
        batchModeButton.setVisible(false);
        updateTagBarVisibility();
        contentCards.show(contentView, card);
        setStatusText();
    }

    private void selectOnly(NavButton selected) {
        navAll.setSelected(selected == navAll);
        navTodo.setSelected(selected == navTodo);
        navDone.setSelected(selected == navDone);
        navToday.setSelected(selected == navToday);
        navQuadrants.setSelected(selected == navQuadrants);
        navStats.setSelected(selected == navStats);
        navTrash.setSelected(selected == navTrash);
        for (NavButton button : categoryNavs) {
            button.setSelected(selected == button);
        }
    }

    private void applySearchFilter() {
        applyFilters();
    }

    /** 当前导航筛选 ∧ 标签筛选 ∧ 搜索关键词。 */
    private void applyFilters() {
        if (taskListPanel == null) {
            return;
        }
        String keyword = searchField == null ? "" : searchField.getTextTrimmed();
        TaskFilter filter = currentBaseFilter;
        if (selectedTag != null) {
            TaskFilter tagFilter = new TagFilter(selectedTag);
            filter = filter == null ? tagFilter : filter.and(tagFilter);
        }
        if (!keyword.isEmpty()) {
            TaskFilter keywordFilter = new KeywordFilter(keyword);
            filter = filter == null ? keywordFilter : filter.and(keywordFilter);
        }
        String hint;
        if (!keyword.isEmpty()) {
            hint = "没有找到匹配的任务";
        } else if (selectedTag != null) {
            hint = "没有带 #" + selectedTag + " 标签的任务";
        } else {
            hint = currentEmptyHint;
        }
        taskListPanel.applyFilter(filter, hint);
    }

    /** 从非删除任务中汇总标签，重建可点击的胶囊按钮。 */
    private void refreshTagChips() {
        if (tagChipPanel == null) {
            return;
        }
        Set<String> tags = new TreeSet<String>();
        for (Task task : service.getAllTasks()) {
            tags.addAll(task.getTags());
        }
        boolean cleared = selectedTag != null && !tags.contains(selectedTag);
        if (cleared) {
            selectedTag = null;
        }
        tagChipPanel.removeAll();
        if (!tags.isEmpty()) {
            addTagChip("全部标签", null);
            for (String tag : tags) {
                addTagChip("#" + tag, tag);
            }
        }
        updateTagBarVisibility();
        tagChipPanel.revalidate();
        tagChipPanel.repaint();
        if (cleared) {
            applyFilters();
        }
    }

    private void addTagChip(String label, final String tagValue) {
        final boolean active = tagValue == null
                ? selectedTag == null : tagValue.equals(selectedTag);
        PillButton chip = new PillButton(label, active);
        int width = Math.max(56, getFontMetrics(Theme.font(Font.PLAIN, 13))
                .stringWidth(label) + 26);
        chip.setPreferredSize(new Dimension(width, 26));
        chip.onClick(new Runnable() {
            @Override
            public void run() {
                if (tagValue == null) {
                    selectedTag = null;
                } else if (tagValue.equals(selectedTag)) {
                    selectedTag = null;
                } else {
                    selectedTag = tagValue;
                }
                refreshTagChips();
                applyFilters();
            }
        });
        tagChipPanel.add(chip);
    }

    private void updateTagBarVisibility() {
        if (tagBar != null) {
            tagBar.setVisible(listViewShowing && tagChipPanel != null
                    && tagChipPanel.getComponentCount() > 0);
            tagBar.revalidate();
            tagBar.repaint();
        }
    }

    private void clearSearch() {
        if (searchField != null) {
            searchField.clear();
        }
    }

    private void toggleBatchMode() {
        setBatchMode(!taskListPanel.isSelectionMode());
    }

    private void setBatchMode(boolean enabled) {
        if (taskListPanel == null) {
            return;
        }
        if (taskListPanel.isSelectionMode() != enabled) {
            taskListPanel.setSelectionMode(enabled);
        }
        if (batchBar != null) {
            batchBar.setVisible(enabled);
        }
        updateBatchUi();
    }

    private void updateBatchUi() {
        if (taskListPanel == null || batchCountLabel == null
                || batchSelectAllButton == null || batchModeButton == null) {
            return;
        }
        int selected = taskListPanel.getSelectedCount();
        int visible = taskListPanel.getVisibleCount();
        batchCountLabel.setText("已选 " + selected + " / 可见 " + visible + " 项");
        for (PillButton button : batchActionButtons) {
            button.setEnabled(selected > 0);
        }
        batchSelectAllButton.setText(taskListPanel.areAllVisibleSelected()
                ? "取消全选" : "全选可见");
        batchSelectAllButton.setEnabled(visible > 0);
        batchModeButton.setText(taskListPanel.isSelectionMode()
                ? "✕ 退出批量" : "☑ 批量");
    }

    private void toggleSelectAllVisible() {
        if (taskListPanel.areAllVisibleSelected()) {
            taskListPanel.clearSelection();
        } else {
            taskListPanel.selectAllVisible();
        }
    }

    private void batchCompleteSelected() {
        List<Integer> ids = taskListPanel.getSelectedTaskIds();
        if (ids.isEmpty()) {
            return;
        }
        try {
            int changed = service.completeTasks(ids);
            finishBatch(changed, "已批量完成 " + changed + " 项",
                    "所选项中没有未完成任务。");
        } catch (TaskValidationException e) {
            showBusinessError(e);
        }
    }

    private void batchDeleteSelected() {
        List<Integer> ids = taskListPanel.getSelectedTaskIds();
        if (ids.isEmpty()) {
            return;
        }
        int answer = JOptionPane.showConfirmDialog(this,
                "将所选的 " + ids.size() + " 项移入回收站？\n"
                        + "可在回收站恢复，或立即撤销。",
                "批量删除", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (answer != JOptionPane.YES_OPTION) {
            return;
        }
        try {
            int changed = service.deleteTasks(ids);
            finishBatch(changed, "已批量移入回收站 " + changed + " 项",
                    "所选项已经不在任务列表中。");
        } catch (TaskValidationException e) {
            showBusinessError(e);
        }
    }

    private void batchSetPrioritySelected() {
        List<Integer> ids = taskListPanel.getSelectedTaskIds();
        if (ids.isEmpty()) {
            return;
        }
        String[] priorities = {"高优先级", "中优先级", "低优先级"};
        Object chosen = JOptionPane.showInputDialog(this,
                "为所选的 " + ids.size() + " 项选择优先级：", "批量设置优先级",
                JOptionPane.QUESTION_MESSAGE, null, priorities, "中优先级");
        if (chosen == null) {
            return;
        }
        Priority priority = "高优先级".equals(chosen) ? Priority.HIGH
                : ("低优先级".equals(chosen) ? Priority.LOW : Priority.MEDIUM);
        try {
            int changed = service.setPriorityForTasks(ids, priority);
            finishBatch(changed, "已批量设置优先级 " + changed + " 项",
                    "所选任务已经是这个优先级。");
        } catch (TaskValidationException e) {
            showBusinessError(e);
        }
    }

    private void batchSetDueSelected() {
        List<Integer> ids = taskListPanel.getSelectedTaskIds();
        if (ids.isEmpty()) {
            return;
        }
        String input = (String) JOptionPane.showInputDialog(this,
                "输入新的截止时间（一句话），例如：明天下午3点、12月31日 18:00。\n"
                        + "留空表示清除截止时间。",
                "批量设置截止时间", JOptionPane.QUESTION_MESSAGE);
        if (input == null) {
            return;
        }
        String text = input.trim();
        LocalDateTime dueAt = null;
        if (!text.isEmpty()) {
            ParsedInput parsed = quickParser.parse(text);
            dueAt = parsed.toTaskDetails().getDueAt();
            if (dueAt == null) {
                JOptionPane.showMessageDialog(this,
                        "没有从输入中识别到具体日期或时间。\n"
                                + "可以试试：明天下午3点、周五 18:00、12月31日 18:00。",
                        "无法识别时间", JOptionPane.WARNING_MESSAGE);
                return;
            }
        } else {
            int answer = JOptionPane.showConfirmDialog(this,
                    "确定清除所选任务的截止时间吗？\n"
                            + "带重复规则的任务不能被清除；若选中包含这类任务，整批不会修改。",
                    "清除截止时间", JOptionPane.YES_NO_OPTION,
                    JOptionPane.WARNING_MESSAGE);
            if (answer != JOptionPane.YES_OPTION) {
                return;
            }
        }
        try {
            int changed = service.setDueAtForTasks(ids, dueAt);
            finishBatch(changed,
                    dueAt == null ? "已批量清除截止时间 " + changed + " 项"
                            : "已批量设置截止时间 " + changed + " 项",
                    "所选任务已经是这个截止时间。");
        } catch (TaskValidationException e) {
            showBusinessError(e);
        }
    }

    private void batchAddTagSelected() {
        List<Integer> ids = taskListPanel.getSelectedTaskIds();
        if (ids.isEmpty()) {
            return;
        }
        String input = (String) JOptionPane.showInputDialog(this,
                "为所选的 " + ids.size() + " 项添加标签：\n"
                        + "可以直接输入名称，也可以带 #。",
                "批量添加标签", JOptionPane.QUESTION_MESSAGE);
        if (input == null) {
            return;
        }
        if (input.trim().isEmpty()) {
            JOptionPane.showMessageDialog(this, "标签不能为空。", "批量操作",
                    JOptionPane.WARNING_MESSAGE);
            return;
        }
        try {
            int changed = service.addTagToTasks(ids, input);
            finishBatch(changed, "已批量添加标签 " + changed + " 项",
                    "所选任务已经带有这个标签。");
        } catch (TaskValidationException e) {
            showBusinessError(e);
        }
    }

    private void finishBatch(int changed, String successMessage, String noChangeMessage) {
        if (changed > 0) {
            taskListPanel.clearSelection();
            if (undoBannerLabel != null) {
                undoBannerLabel.setText(successMessage + " · 5 秒内可撤销");
                undoBanner.setVisible(true);
                undoBannerTimer.restart();
                revalidate();
            }
        } else {
            JOptionPane.showMessageDialog(this, noChangeMessage, "批量操作",
                    JOptionPane.INFORMATION_MESSAGE);
        }
    }

    private void quickAdd() {
        String text = quickField.getTextTrimmed();
        if (text.isEmpty()) {
            return;
        }
        try {
            ParsedInput parsed = quickParser.parse(text);
            service.addTask(parsed.toTaskDetails());
            quickField.clear();
        } catch (TaskValidationException ex) {
            showBusinessError(ex);
        }
    }

    private void openNewTaskDialog() {
        new TaskEditorDialog(this, service, null).setVisible(true);
    }

    // ==================== 服务事件与撤销提示 ====================

    private void attachService() {
        service.addChangeListener(taskListPanel);
        service.addChangeListener(statsPanel);
        service.addChangeListener(quadrantPanel);
        service.addChangeListener(trashPanel);
        service.addChangeListener(this);
        listenersAttached = true;
        service.setSaveFailureHandler(new java.util.function.Consumer<String>() {
            @Override
            public void accept(final String message) {
                SwingUtilities.invokeLater(new Runnable() {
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
    }

    @Override
    public void onTasksChanged(TaskChangeSet changes) {
        updateUndoRedoButtons();
        setStatusText();
        refreshTagChips();
        updateBatchUi();
        if (changes.getOrigin() == TaskChangeSet.Origin.USER
                && changes.getChanges().size() == 1
                && changes.getChanges().get(0).isSoftDeleted()) {
            String title = changes.getChanges().get(0).getBefore().getTitle();
            undoBannerLabel.setText("已移入回收站：" + title + " · 5 秒内可撤销");
            undoBanner.setVisible(true);
            undoBannerTimer.restart();
            revalidate();
        } else {
            undoBanner.setVisible(false);
            undoBannerTimer.stop();
        }
    }

    private void updateUndoRedoButtons() {
        if (undoBtn == null || redoBtn == null) {
            return;
        }
        undoBtn.setEnabled(service.canUndo());
        undoBtn.setToolTipText(service.canUndo()
                ? "撤销：" + service.undoDescription() : "没有可撤销的操作");
        redoBtn.setEnabled(service.canRedo());
        redoBtn.setToolTipText(service.canRedo()
                ? "重做：" + service.redoDescription() : "没有可重做的操作");
    }

    private void setStatusText() {
        todolist.service.TaskStats stats = service.statistics();
        if (statusLabel != null) {
            statusLabel.setText(String.format(
                    "共 %d 项任务 · 待办 %d · 已完成 %d · 逾期 %d · 回收站 %d",
                    stats.getTotal(), stats.getTodoCount(), stats.getDoneCount(),
                    stats.getOverdueCount(), service.getDeletedTasks().size()));
        }
    }

    void showBusinessError(Exception ex) {
        JOptionPane.showMessageDialog(this, ex.getMessage(), "提示",
                JOptionPane.WARNING_MESSAGE);
    }

    // ==================== 快捷键与主题 ====================

    private void openFocusDialog() {
        new FocusDialog(this, service, focusHistoryStore).setVisible(true);
    }

    private void openWeeklyReview() {
        new WeeklyReviewDialog(this, service, focusHistoryStore).setVisible(true);
    }

    private void installShortcuts() {
        int mask = menuShortcutMask();
        InputMap inputMap = getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
        ActionMap actionMap = getRootPane().getActionMap();
        bindShortcut(inputMap, actionMap, KeyStroke.getKeyStroke(KeyEvent.VK_N, mask),
                "newTask", new Runnable() {
                    @Override
                    public void run() {
                        openNewTaskDialog();
                    }
                });
        bindShortcut(inputMap, actionMap, KeyStroke.getKeyStroke(KeyEvent.VK_F, mask),
                "focusSearch", new Runnable() {
                    @Override
                    public void run() {
                        searchField.focusInput();
                    }
                });
        bindShortcut(inputMap, actionMap, KeyStroke.getKeyStroke(KeyEvent.VK_Z, mask),
                "undoTask", new Runnable() {
                    @Override
                    public void run() {
                        service.undo();
                    }
                });
        bindShortcut(inputMap, actionMap, KeyStroke.getKeyStroke(KeyEvent.VK_Z,
                        mask | InputEvent.SHIFT_DOWN_MASK), "redoTask", new Runnable() {
                    @Override
                    public void run() {
                        service.redo();
                    }
                });
        bindShortcut(inputMap, actionMap, KeyStroke.getKeyStroke(KeyEvent.VK_Y, mask),
                "redoTaskAlt", new Runnable() {
                    @Override
                    public void run() {
                        service.redo();
                    }
                });
        bindShortcut(inputMap, actionMap, KeyStroke.getKeyStroke(KeyEvent.VK_D, mask),
                "toggleTheme", new Runnable() {
                    @Override
                    public void run() {
                        toggleTheme();
                    }
                });
        bindShortcut(inputMap, actionMap, KeyStroke.getKeyStroke(KeyEvent.VK_F,
                        mask | InputEvent.SHIFT_DOWN_MASK), "focusTimer", new Runnable() {
                    @Override
                    public void run() {
                        openFocusDialog();
                    }
                });
        bindShortcut(inputMap, actionMap, KeyStroke.getKeyStroke(KeyEvent.VK_R,
                        mask | InputEvent.SHIFT_DOWN_MASK), "weeklyReview", new Runnable() {
                    @Override
                    public void run() {
                        openWeeklyReview();
                    }
                });
        bindShortcut(inputMap, actionMap, KeyStroke.getKeyStroke(KeyEvent.VK_F1, 0),
                "shortcutHelp", new Runnable() {
                    @Override
                    public void run() {
                        showShortcutHelp();
                    }
                });
    }

    private void showShortcutHelp() {
        boolean mac = menuShortcutMask() == InputEvent.META_DOWN_MASK;
        String mod = mac ? "⌘" : "Ctrl+";
        String shift = mac ? "⇧" : "Shift+";
        String html = "<html><body style='font-family:sans-serif'>"
                + "<h3>快捷键</h3>"
                + "<table cellpadding='4'>"
                + row(mod + "N", "新建任务")
                + row(mod + "F", "搜索")
                + row(mod + "Z", "撤销")
                + row(shift + mod + "Z", "重做")
                + row(mod + "Y", "重做（Windows/Linux）")
                + row(mod + "D", "切换深色 / 浅色主题")
                + row(shift + mod + "F", "打开专注计时")
                + row(shift + mod + "R", "打开周复盘")
                + row("F1", "打开这份快捷键帮助")
                + "</table><p>键盘：Tab / Shift+Tab 在按钮、导航和任务卡片间移动焦点；"
                + "Enter 或空格激活按钮；任务卡片上空格切换完成（批量模式为选择），"
                + "非批量模式下 Enter 编辑，Delete 删除。</p>"
                + "<p>读屏：自绘控件均带 accessible name；任务卡片会读出标题、状态、"
                + "优先级与截止时间。</p></body></html>";
        JOptionPane pane = new JOptionPane(html, JOptionPane.INFORMATION_MESSAGE);
        final JDialog dialog = pane.createDialog(this, "快捷键与键盘操作");
        AbstractAction close = new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                dialog.dispose();
            }
        };
        dialog.getRootPane().registerKeyboardAction(close,
                KeyStroke.getKeyStroke(KeyEvent.VK_F1, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.getRootPane().registerKeyboardAction(close,
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.setVisible(true);
        dialog.dispose();
    }

    private static String row(String key, String description) {
        return "<tr><td><b>" + key + "</b></td><td>" + description + "</td></tr>";
    }

    private void bindShortcut(InputMap inputMap, ActionMap actionMap,
                              KeyStroke keyStroke, String name, final Runnable action) {
        inputMap.put(keyStroke, name);
        actionMap.put(name, new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                action.run();
            }
        });
    }

    private String shortcutLabel(char key) {
        return (menuShortcutMask() == InputEvent.META_DOWN_MASK ? "⌘" : "Ctrl+") + key;
    }

    private String shortcutShiftLabel(char key) {
        return (menuShortcutMask() == InputEvent.META_DOWN_MASK ? "⇧⌘" : "Ctrl+Shift+") + key;
    }

    private int menuShortcutMask() {
        if (System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT)
                .contains("mac")) {
            return InputEvent.META_DOWN_MASK;
        }
        try {
            return Toolkit.getDefaultToolkit().getMenuShortcutKeyMask();
        } catch (Exception e) {
            return InputEvent.CTRL_DOWN_MASK;
        }
    }

    private void toggleTheme() {
        Theme.toggle();
        try {
            Preferences.userNodeForPackage(Theme.class).putBoolean("darkMode", Theme.isDark());
        } catch (Exception ignored) {
            // 没有 Preferences 权限时仍切换本次运行主题
        }
        MainFrame next = new MainFrame(service, reminderMonitor, focusHistoryStore);
        next.setVisible(true);
        dispose();
    }

    // ==================== 提醒 ====================

    private void startReminderTimer() {
        reminderTimer = new javax.swing.Timer(30000, new java.awt.event.ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                checkReminders();
            }
        });
        reminderTimer.setInitialDelay(1200);
        reminderTimer.start();
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                checkReminders();
            }
        });
    }

    private void checkReminders() {
        try {
            List<Reminder> reminders = reminderMonitor.check(service.getAllTasks(),
                    LocalDateTime.now(service.getClock()));
            for (Reminder reminder : reminders) {
                reminderNotifier.notify(reminder);
            }
        } catch (RuntimeException ignored) {
            // 提醒失败不能影响任务操作
        }
    }

    @Override
    public void dispose() {
        if (reminderTimer != null) {
            reminderTimer.stop();
        }
        if (undoBannerTimer != null) {
            undoBannerTimer.stop();
        }
        if (listenersAttached) {
            service.removeChangeListener(taskListPanel);
            service.removeChangeListener(statsPanel);
            service.removeChangeListener(quadrantPanel);
            service.removeChangeListener(trashPanel);
            service.removeChangeListener(this);
            listenersAttached = false;
        }
        super.dispose();
    }

    // ==================== 兼容演示/截图工具 ====================

    public void switchToAllForScreenshot() {
        showAllTasks();
    }

    public void switchToTodoViewForScreenshot() {
        clearSearch();
        switchView(navTodo, new StatusFilter(Boolean.FALSE), "待办事项",
                "太棒了，没有待办任务！", null);
    }

    public void switchToStatsForScreenshot() {
        clearSearch();
        showAux(navStats, "统计分析", "stats");
    }

    public void switchToTodayForScreenshot() {
        clearSearch();
        LocalDateTime now = LocalDateTime.now(service.getClock());
        switchView(navToday, new TodayFilter(service.getClock()), "今日聚焦",
                "今天没有到期任务，享受一下吧！", FocusPlanner.comparator(now));
    }

    public void switchToQuadrantsForScreenshot() {
        clearSearch();
        showAux(navQuadrants, "四象限", "quadrants");
    }

    public void switchToTrashForScreenshot() {
        clearSearch();
        showAux(navTrash, "回收站", "trash");
    }

    public void searchForScreenshot(String keyword) {
        searchField.setText(keyword);
        applySearchFilter();
    }

    public void resetSearchForScreenshot() {
        clearSearch();
        applyFilters();
    }

    public void filterByTagForScreenshot(String tag) {
        selectedTag = tag == null ? null : tag.toLowerCase(java.util.Locale.ROOT);
        refreshTagChips();
        applyFilters();
    }

    public void enterBatchModeForScreenshot() {
        setBatchMode(true);
        taskListPanel.selectAllVisible();
    }

    public void exitBatchModeForScreenshot() {
        setBatchMode(false);
    }

    // ==================== 自绘导航按钮 ====================

    private enum Icon {
        LIST, CIRCLE, CHECK, BARS, DOT, TODAY, SPARK, GRID, TRASH, WEEKLY
    }

    private class NavButton extends JComponent {

        private static final long serialVersionUID = 1L;
        private final String text;
        private final Icon icon;
        private final Color iconColor;
        private boolean selected;
        private boolean hover;
        private final List<Runnable> actions = new ArrayList<Runnable>();

        NavButton(String text, Icon icon) {
            this(text, icon, null);
        }

        NavButton(String text, Icon icon, Color iconColor) {
            this.text = text;
            this.icon = icon;
            this.iconColor = iconColor;
            setOpaque(false);
            setAlignmentX(Component.CENTER_ALIGNMENT);
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
            setPreferredSize(new Dimension(200, 36));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setFocusable(true);
            getAccessibleContext().setAccessibleName(text);
            getInputMap(WHEN_FOCUSED).put(
                    KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0), "activate");
            getInputMap(WHEN_FOCUSED).put(
                    KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "activate");
            getActionMap().put("activate", new AbstractAction() {
                private static final long serialVersionUID = 1L;

                @Override
                public void actionPerformed(ActionEvent e) {
                    for (Runnable action : new ArrayList<Runnable>(actions)) {
                        action.run();
                    }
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
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    hover = true;
                    repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hover = false;
                    repaint();
                }

                @Override
                public void mouseClicked(MouseEvent e) {
                    for (Runnable action : new ArrayList<Runnable>(actions)) {
                        action.run();
                    }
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
                        return AccessibleRole.PAGE_TAB;
                    }
                };
            }
            return accessibleContext;
        }

        void onClick(Runnable action) {
            actions.add(action);
        }

        void setSelected(boolean value) {
            selected = value;
            getAccessibleContext().setAccessibleDescription(
                    value ? "当前视图" : "按 Enter 或空格打开");
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                    RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            if (selected) {
                Theme.fillRound(g2, 10, 3, w - 20, h - 6, 10, Theme.tint(Theme.PRIMARY));
                g2.setColor(Theme.PRIMARY);
                g2.fillRoundRect(6, h / 2 - 8, 4, 16, 2, 2);
            } else if (hover) {
                Theme.fillRound(g2, 10, 3, w - 20, h - 6, 10, Theme.FIELD_BG);
            }
            Color fg = selected ? Theme.PRIMARY
                    : (hover ? Theme.TEXT_MAIN : Theme.TEXT_SUB);
            paintIcon(g2, 26, h / 2, selected ? Theme.PRIMARY
                    : (iconColor != null ? iconColor : Theme.TEXT_SUB));
            g2.setFont(Theme.font(selected ? Font.BOLD : Font.PLAIN, 14));
            g2.setColor(fg);
            g2.drawString(text, 52, h / 2 + 5);
            if (isFocusOwner()) {
                g2.setColor(Theme.PRIMARY);
                g2.setStroke(new java.awt.BasicStroke(2f));
                g2.drawRoundRect(4, 2, w - 9, h - 5, 10, 10);
            }
            g2.dispose();
        }

        private void paintIcon(Graphics2D g2, int x, int cy, Color color) {
            g2.setColor(color);
            g2.setStroke(new java.awt.BasicStroke(2f,
                    java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
            switch (icon) {
                case LIST:
                    for (int i = 0; i < 3; i++) {
                        g2.drawLine(x, cy - 6 + i * 6, x + 14, cy - 6 + i * 6);
                    }
                    break;
                case CIRCLE:
                    g2.drawOval(x + 1, cy - 7, 14, 14);
                    break;
                case CHECK:
                    g2.fillOval(x + 1, cy - 7, 14, 14);
                    g2.setColor(Color.WHITE);
                    g2.drawLine(x + 4, cy, x + 7, cy + 3);
                    g2.drawLine(x + 7, cy + 3, x + 12, cy - 4);
                    break;
                case BARS:
                    g2.fillRect(x + 1, cy + 2, 4, 6);
                    g2.fillRect(x + 6, cy - 3, 4, 11);
                    g2.fillRect(x + 11, cy - 8, 4, 16);
                    break;
                case DOT:
                    g2.fillOval(x + 4, cy - 4, 8, 8);
                    break;
                case TODAY:
                    g2.drawOval(x + 2, cy - 6, 12, 12);
                    g2.fillOval(x + 5, cy - 3, 6, 6);
                    break;
                case SPARK:
                    g2.drawLine(x + 7, cy - 8, x + 7, cy + 8);
                    g2.drawLine(x, cy, x + 14, cy);
                    g2.drawLine(x + 3, cy - 4, x + 11, cy + 4);
                    g2.drawLine(x + 3, cy + 4, x + 11, cy - 4);
                    break;
                case GRID:
                    g2.drawRect(x + 1, cy - 7, 5, 5);
                    g2.drawRect(x + 9, cy - 7, 5, 5);
                    g2.drawRect(x + 1, cy + 1, 5, 5);
                    g2.drawRect(x + 9, cy + 1, 5, 5);
                    break;
                case TRASH:
                    g2.drawRect(x + 3, cy - 3, 11, 10);
                    g2.drawLine(x + 1, cy - 5, x + 15, cy - 5);
                    g2.drawLine(x + 6, cy - 7, x + 10, cy - 7);
                    break;
                case WEEKLY:
                    g2.drawRoundRect(x + 1, cy - 7, 15, 15, 3, 3);
                    g2.drawLine(x + 1, cy - 1, x + 16, cy - 1);
                    g2.fillRect(x + 5, cy - 10, 2, 4);
                    g2.fillRect(x + 11, cy - 10, 2, 4);
                    g2.fillOval(x + 5, cy + 3, 2, 2);
                    g2.fillOval(x + 10, cy + 3, 2, 2);
                    break;
                default:
                    break;
            }
        }
    }
}
