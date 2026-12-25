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
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.prefs.Preferences;

import javax.swing.AbstractAction;
import javax.swing.ActionMap;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.InputMap;
import javax.swing.JComponent;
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
import todolist.filter.TaskFilter;
import todolist.filter.TodayFilter;
import todolist.model.Task;
import todolist.reminder.Reminder;
import todolist.reminder.ReminderMonitor;
import todolist.reminder.ReminderNotifier;
import todolist.service.FocusPlanner;
import todolist.service.TaskChangeListener;
import todolist.service.TaskChangeSet;
import todolist.service.TaskService;
import todolist.smart.NaturalLanguageParser;
import todolist.smart.ParsedInput;

/**
 * 主窗口：把命令事件内核接到所有视图、快捷键、撤销提示条与通知上。
 */
public class MainFrame extends JFrame implements TaskChangeListener {

    private static final long serialVersionUID = 1L;
    private static final String[] CATEGORIES = {"工作", "学习", "生活", "其他"};

    private final TaskService service;
    private final ReminderMonitor reminderMonitor;
    private final ReminderNotifier reminderNotifier = new SwingReminderNotifier();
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
        this(service, new ReminderMonitor());
    }

    public MainFrame(TaskService service, ReminderMonitor reminderMonitor) {
        this.service = service;
        this.reminderMonitor = reminderMonitor == null ? new ReminderMonitor() : reminderMonitor;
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
        navQuadrants = new NavButton("四象限", Icon.GRID);
        navStats = new NavButton("统计分析", Icon.BARS);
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
        sidebar.add(navQuadrants);
        sidebar.add(navStats);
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
        JLabel ver = new JLabel("  Java 课程设计 · v2.1");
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

        JPanel top = new JPanel(new BorderLayout());
        top.setBackground(Theme.CARD);
        top.add(buildToolbar(), BorderLayout.NORTH);
        top.add(buildQuickBar(), BorderLayout.SOUTH);
        main.add(top, BorderLayout.NORTH);

        taskListPanel = new TaskListPanel(this, service);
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
                new FocusDialog(MainFrame.this, service).setVisible(true);
            }
        });
        rightTools.add(focusButton);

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
                + shortcutLabel('D') + " 切换主题");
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
        taskListPanel.applyFilter(filter, emptyHint);
        contentCards.show(contentView, "list");
        setStatusText();
    }

    private void showAux(NavButton nav, String title, String card) {
        currentBaseFilter = null;
        activeNav = nav;
        selectOnly(nav);
        viewTitle.setText(title);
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
        if (taskListPanel == null) {
            return;
        }
        String keyword = searchField == null ? "" : searchField.getTextTrimmed();
        TaskFilter filter = currentBaseFilter;
        if (!keyword.isEmpty()) {
            TaskFilter keywordFilter = new KeywordFilter(keyword);
            filter = filter == null ? keywordFilter : filter.and(keywordFilter);
        }
        taskListPanel.applyFilter(filter,
                keyword.isEmpty() ? currentEmptyHint : "没有找到匹配的任务");
    }

    private void clearSearch() {
        if (searchField != null) {
            searchField.clear();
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
        MainFrame next = new MainFrame(service, reminderMonitor);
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
        taskListPanel.applyFilter(currentBaseFilter, currentEmptyHint);
    }

    // ==================== 自绘导航按钮 ====================

    private enum Icon {
        LIST, CIRCLE, CHECK, BARS, DOT, TODAY, GRID, TRASH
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

        void onClick(Runnable action) {
            actions.add(action);
        }

        void setSelected(boolean value) {
            selected = value;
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
                default:
                    break;
            }
        }
    }
}
