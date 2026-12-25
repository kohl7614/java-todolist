package todolist.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagLayout;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.ScrollPaneConstants;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;

import todolist.agent.DeepSeekConfig;
import todolist.agent.LlmException;
import todolist.agent.LlmTaskPlanner;
import todolist.agent.TaskBreakdown;
import todolist.exception.TaskValidationException;
import todolist.service.TaskService;

/**
 * v2.7 任务管家 Agent：唯一主路径是 DeepSeek 的真实流式思考。
 * 输入一个目标后，先显示深度思考状态，再按 NDJSON 流逐步出现步骤卡片；
 * 整份计划通过本地校验后，用户确认才会一次性写入待办。
 *
 * <p>没有规则模式、没有模型设置入口。DeepSeek API Key 来自本机环境变量
 * DEEPSEEK_API_KEY（由 {@link DeepSeekConfig} 读取），不会显示在界面上。</p>
 */
public class TaskPlannerDialog extends JDialog {

    private static final long serialVersionUID = 1L;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter MONTH_DAY_TIME =
            DateTimeFormatter.ofPattern("MM-dd HH:mm");
    private static final int CONTENT_WIDTH = 600;
    private static final int SUMMARY_WIDTH = 535;
    private static final String PLACEHOLDER =
            "例如：两周内完成 Java 课程设计报告，\n本周日截止，每天晚上最多 2 小时";
    private static final String[] EXAMPLES = {
            "写一份课程设计报告", "准备一场考试", "策划周末露营"
    };

    private enum Phase { EMPTY, THINKING, STREAMING, READY, ADDED, ERROR }

    private final TaskService service;
    private final DeepSeekConfig config;
    private final CardLayout cardLayout = new CardLayout();
    private final JPanel cards = new JPanel(cardLayout);
    private final JLabel footerLabel = new JLabel("", SwingConstants.CENTER);

    private final JTextArea promptArea = new PromptTextArea(PLACEHOLDER);
    private final JLabel promptNotice = new JLabel(" ");
    private final PillButton sendButton = new PillButton("开始拆解 →");

    private final JLabel userBubbleLabel = new JLabel();
    private final JLabel assistantStatus = new JLabel("正在规划");
    private final JLabel headlineLabel = new JLabel();
    private final JLabel summaryLabel = new JLabel();
    private final JLabel elapsedLabel = new JLabel("00:00");
    private final JPanel thinkingPanel = new JPanel();
    private final JPanel resultBlock = new JPanel();
    private JPanel stepsPanel;
    private final JPanel streamRow = new JPanel();
    private final JLabel streamLabel = new JLabel();
    private final JPanel actionBar = new JPanel();
    private final JLabel actionHint = new JLabel();
    private final JButton regenerateButton = new JButton("↻ 重新规划");
    private final PillButton addButton = new PillButton("添加到待办", true);

    private JScrollPane chatScroll;
    private JPanel transcript;

    private Phase phase = Phase.EMPTY;
    private TaskBreakdown breakdown;
    private Object activeRequest;
    private String lastRequest = "";
    private long requestStartedNanos;
    private Timer elapsedTimer;
    private SwingWorker<TaskBreakdown, StreamUpdate> currentWorker;
    private LlmTaskPlanner activePlanner;
    private final List<TaskBreakdown.Step> streamedSteps = new ArrayList<TaskBreakdown.Step>();

    public TaskPlannerDialog(Window owner, TaskService service) {
        this(owner, service, DeepSeekConfig.load());
    }

    public TaskPlannerDialog(Window owner, TaskService service, DeepSeekConfig config) {
        super(owner, "任务管家 Agent", ModalityType.APPLICATION_MODAL);
        if (service == null) {
            throw new IllegalArgumentException("service 不能为空");
        }
        this.service = service;
        this.config = config == null ? new DeepSeekConfig("") : config;
        setSize(760, 820);
        setMinimumSize(new Dimension(680, 640));
        setLocationRelativeTo(owner);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        getContentPane().setBackground(Theme.BG);
        getContentPane().setLayout(new BorderLayout());

        getContentPane().add(buildHeader(), BorderLayout.NORTH);
        cards.setOpaque(false);
        cards.add(buildEmptyPanel(), "empty");
        cards.add(buildChatPanel(), "chat");
        getContentPane().add(cards, BorderLayout.CENTER);
        getContentPane().add(buildFooter(), BorderLayout.SOUTH);
        cardLayout.show(cards, "empty");

        elapsedTimer = new Timer(1000, new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (phase == Phase.THINKING || phase == Phase.STREAMING) {
                    long seconds = (System.nanoTime() - requestStartedNanos) / 1000000000L;
                    elapsedLabel.setText(formatClockSeconds((int) seconds));
                }
            }
        });
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                activeRequest = null;
                if (currentWorker != null) {
                    currentWorker.cancel(true);
                }
                if (activePlanner != null) {
                    activePlanner.cancelStreaming();
                    activePlanner = null;
                }
                if (elapsedTimer != null) {
                    elapsedTimer.stop();
                }
            }
        });
        getAccessibleContext().setAccessibleName("任务管家 Agent");
        getAccessibleContext().setAccessibleDescription(
                "输入目标，使用 DeepSeek 流式思考拆解为可执行步骤。确认后才会写入待办。");
        setFooterText("生成计划后，确认才会写入待办");
    }

    private JPanel buildHeader() {
        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(Theme.BG);
        header.setBorder(BorderFactory.createEmptyBorder(18, 30, 10, 30));

        JPanel brand = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        brand.setOpaque(false);
        brand.add(new BrandMark(44, 14));
        JPanel names = new JPanel();
        names.setOpaque(false);
        names.setLayout(new BoxLayout(names, BoxLayout.Y_AXIS));
        JLabel name = new JLabel("任务管家 Agent");
        name.setFont(Theme.font(Font.BOLD, 17));
        name.setForeground(Theme.TEXT_MAIN);
        JLabel sub = new JLabel("AI 任务规划");
        sub.setFont(Theme.font(Font.PLAIN, 11));
        sub.setForeground(Theme.TEXT_SUB);
        names.add(name);
        names.add(sub);
        brand.add(names);
        header.add(brand, BorderLayout.WEST);

        RoundedPanel modelPill = new RoundedPanel(Theme.tint(Theme.PRIMARY), null, 18);
        modelPill.setLayout(new FlowLayout(FlowLayout.LEFT, 5, 3));
        modelPill.setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 12));
        JLabel dot = new JLabel("●");
        dot.setFont(Theme.font(Font.PLAIN, 8));
        dot.setForeground(config.isConfigured() ? Theme.ACCENT : Theme.TEXT_DONE);
        JLabel model = new JLabel(config.getDisplayName());
        model.setFont(Theme.font(Font.PLAIN, 11));
        model.setForeground(Theme.TEXT_SUB);
        modelPill.add(dot);
        modelPill.add(model);
        modelPill.setToolTipText("DeepSeek 官方 API · 固定模型 " + DeepSeekConfig.MODEL);
        header.add(modelPill, BorderLayout.EAST);
        return header;
    }

    private JPanel buildFooter() {
        JPanel footer = new JPanel(new BorderLayout());
        footer.setBackground(Theme.BG);
        footer.setBorder(BorderFactory.createEmptyBorder(0, 24, 15, 24));
        footerLabel.setFont(Theme.font(Font.PLAIN, 11));
        footerLabel.setForeground(Theme.TEXT_SUB);
        footer.add(footerLabel, BorderLayout.CENTER);
        return footer;
    }

    private void setFooterText(String text) {
        String html = "<html><font color='" + colorHex(Theme.ACCENT) + "'>✓</font> "
                + escapeHtml(text) + "</html>";
        footerLabel.setText(html);
    }

    private JPanel buildEmptyPanel() {
        JPanel wrapper = new JPanel(new GridBagLayout());
        wrapper.setBackground(Theme.BG);

        JPanel content = new JPanel();
        content.setOpaque(false);
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));

        JLabel eyebrow = new JLabel("AI 任务规划");
        eyebrow.setFont(Theme.font(Font.BOLD, 11));
        eyebrow.setForeground(Theme.PRIMARY);
        eyebrow.setAlignmentX(Component.LEFT_ALIGNMENT);
        content.add(eyebrow);
        content.add(Box.createVerticalStrut(10));

        JLabel title = new JLabel("今天，要完成什么？");
        title.setFont(Theme.font(Font.BOLD, 34));
        title.setForeground(Theme.TEXT_MAIN);
        title.setAlignmentX(Component.LEFT_ALIGNMENT);
        content.add(title);
        content.add(Box.createVerticalStrut(10));

        JLabel lead = new JLabel("<html>说一个目标，我来拆成可执行的步骤，估好时间，<br>"
                + "然后在你的确认下加入待办。</html>");
        lead.setFont(Theme.font(Font.PLAIN, 14));
        lead.setForeground(Theme.TEXT_SUB);
        lead.setAlignmentX(Component.LEFT_ALIGNMENT);
        content.add(lead);
        content.add(Box.createVerticalStrut(22));

        RoundedPanel composer = new RoundedPanel(Theme.CARD, Theme.LINE, 22);
        composer.setLayout(new BorderLayout(0, 8));
        composer.setBorder(BorderFactory.createEmptyBorder(14, 20, 12, 20));
        composer.setAlignmentX(Component.LEFT_ALIGNMENT);
        composer.setPreferredSize(new Dimension(CONTENT_WIDTH, 128));
        composer.setMaximumSize(new Dimension(CONTENT_WIDTH, 128));

        promptArea.setFont(Theme.font(Font.PLAIN, 15));
        promptArea.setForeground(Theme.TEXT_MAIN);
        promptArea.setCaretColor(Theme.TEXT_MAIN);
        promptArea.setLineWrap(true);
        promptArea.setWrapStyleWord(true);
        promptArea.setRows(2);
        promptArea.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));
        promptArea.setOpaque(false);
        promptArea.getAccessibleContext().setAccessibleName("任务目标输入框");
        promptArea.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER && !e.isShiftDown()) {
                    e.consume();
                    startPlanning();
                }
            }
        });
        promptArea.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent e) {
                hidePromptNotice();
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                hidePromptNotice();
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent e) {
                hidePromptNotice();
            }
        });
        JScrollPane promptScroll = new JScrollPane(promptArea);
        promptScroll.setBorder(null);
        promptScroll.setOpaque(false);
        promptScroll.getViewport().setOpaque(false);
        promptScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        promptScroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        promptScroll.setPreferredSize(new Dimension(CONTENT_WIDTH - 40, 54));
        composer.add(promptScroll, BorderLayout.CENTER);

        JPanel composerRow = new JPanel(new BorderLayout());
        composerRow.setOpaque(false);
        JLabel hint = new JLabel("Enter 发送，Shift+Enter 换行");
        hint.setFont(Theme.font(Font.PLAIN, 11));
        hint.setForeground(Theme.TEXT_SUB);
        composerRow.add(hint, BorderLayout.WEST);
        sendButton.setPreferredSize(new Dimension(124, 42));
        sendButton.onClick(new Runnable() {
            @Override
            public void run() {
                startPlanning();
            }
        });
        sendButton.getAccessibleContext().setAccessibleDescription("将目标发送给 DeepSeek 进行流式任务规划");
        composerRow.add(sendButton, BorderLayout.EAST);
        composer.add(composerRow, BorderLayout.SOUTH);
        content.add(composer);

        promptNotice.setFont(Theme.font(Font.PLAIN, 12));
        promptNotice.setForeground(Theme.OVERDUE);
        promptNotice.setAlignmentX(Component.LEFT_ALIGNMENT);
        promptNotice.setVisible(false);
        content.add(promptNotice);
        content.add(Box.createVerticalStrut(15));

        JPanel examples = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        examples.setOpaque(false);
        examples.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel tryLabel = new JLabel("试试");
        tryLabel.setFont(Theme.font(Font.PLAIN, 11));
        tryLabel.setForeground(Theme.TEXT_SUB);
        examples.add(tryLabel);
        for (String example : EXAMPLES) {
            final String fill = example;
            PillButton button = new PillButton(fill, false);
            button.setPreferredSize(new Dimension(22 + fill.length() * 12, 28));
            button.onClick(new Runnable() {
                @Override
                public void run() {
                    promptArea.setText(fill);
                    promptArea.requestFocusInWindow();
                    promptArea.setCaretPosition(promptArea.getText().length());
                }
            });
            examples.add(button);
        }
        examples.setMaximumSize(new Dimension(CONTENT_WIDTH, 32));
        content.add(examples);

        content.setPreferredSize(new Dimension(CONTENT_WIDTH,
                Math.max(400, content.getPreferredSize().height)));
        content.setMaximumSize(new Dimension(CONTENT_WIDTH,
                Math.max(400, content.getPreferredSize().height)));
        wrapper.add(content);
        return wrapper;
    }

    private void hidePromptNotice() {
        if (promptNotice.isVisible()) {
            promptNotice.setVisible(false);
            promptNotice.getParent().revalidate();
        }
    }

    private void showPromptNotice(String message) {
        promptNotice.setText(message);
        promptNotice.setVisible(true);
        promptNotice.getParent().revalidate();
        promptNotice.getParent().repaint();
    }

    private JPanel buildChatPanel() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBackground(Theme.BG);

        TranscriptPanel transcriptPanel = new TranscriptPanel();
        transcript = transcriptPanel;
        transcript.setLayout(new BoxLayout(transcript, BoxLayout.Y_AXIS));
        transcript.setOpaque(false);
        transcript.setBorder(BorderFactory.createEmptyBorder(10, 34, 10, 34));

        JPanel userRow = new JPanel(new BorderLayout());
        userRow.setOpaque(false);
        userRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        RoundedPanel userBubble = new RoundedPanel(Theme.tint(Theme.PRIMARY), null, 18);
        userBubble.setBorder(BorderFactory.createEmptyBorder(12, 18, 12, 18));
        userBubbleLabel.setFont(Theme.font(Font.PLAIN, 13));
        userBubbleLabel.setForeground(Theme.TEXT_MAIN);
        userBubble.add(userBubbleLabel, BorderLayout.CENTER);
        userRow.add(userBubble, BorderLayout.EAST);
        userRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 260));
        transcript.add(userRow);
        transcript.add(Box.createVerticalStrut(16));

        JPanel assistantRow = new JPanel(new BorderLayout(12, 0));
        assistantRow.setOpaque(false);
        assistantRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        assistantRow.add(new BrandMark(32, 10), BorderLayout.WEST);

        JPanel assistantBody = new JPanel();
        assistantBody.setOpaque(false);
        assistantBody.setLayout(new BoxLayout(assistantBody, BoxLayout.Y_AXIS));
        assistantRow.add(assistantBody, BorderLayout.CENTER);

        JPanel aiHeader = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        aiHeader.setOpaque(false);
        aiHeader.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel aiName = new JLabel("任务管家");
        aiName.setFont(Theme.font(Font.BOLD, 12));
        aiName.setForeground(Theme.TEXT_MAIN);
        assistantStatus.setFont(Theme.font(Font.PLAIN, 11));
        assistantStatus.setForeground(Theme.TEXT_SUB);
        aiHeader.add(aiName);
        aiHeader.add(assistantStatus);
        aiHeader.setMaximumSize(new Dimension(Integer.MAX_VALUE, 26));
        assistantBody.add(aiHeader);
        assistantBody.add(Box.createVerticalStrut(4));

        thinkingPanel.setOpaque(false);
        thinkingPanel.setLayout(new BoxLayout(thinkingPanel, BoxLayout.Y_AXIS));
        thinkingPanel.setAlignmentX(Component.LEFT_ALIGNMENT);
        thinkingPanel.add(buildThinkingCard());
        thinkingPanel.add(Box.createVerticalStrut(12));
        thinkingPanel.add(buildSkeletonCard());
        thinkingPanel.setVisible(false);
        assistantBody.add(thinkingPanel);

        resultBlock.setOpaque(false);
        resultBlock.setLayout(new BoxLayout(resultBlock, BoxLayout.Y_AXIS));
        resultBlock.setAlignmentX(Component.LEFT_ALIGNMENT);

        headlineLabel.setFont(Theme.font(Font.BOLD, 20));
        headlineLabel.setForeground(Theme.TEXT_MAIN);
        headlineLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        resultBlock.add(headlineLabel);
        resultBlock.add(Box.createVerticalStrut(4));

        summaryLabel.setFont(Theme.font(Font.PLAIN, 13));
        summaryLabel.setForeground(Theme.TEXT_SUB);
        summaryLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        summaryLabel.setVisible(false);
        resultBlock.add(summaryLabel);
        resultBlock.add(Box.createVerticalStrut(4));

        stepsPanel = new RoundedPanel(Theme.CARD, Theme.LINE, 19);
        stepsPanel.setLayout(new BoxLayout(stepsPanel, BoxLayout.Y_AXIS));
        stepsPanel.setBorder(BorderFactory.createEmptyBorder(4, 18, 4, 18));
        stepsPanel.setAlignmentX(Component.LEFT_ALIGNMENT);
        stepsPanel.setVisible(false);
        resultBlock.add(stepsPanel);

        streamRow.setLayout(new FlowLayout(FlowLayout.LEFT, 6, 0));
        streamRow.setOpaque(false);
        streamRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel liveDot = new JLabel("●");
        liveDot.setFont(Theme.font(Font.PLAIN, 8));
        liveDot.setForeground(Theme.PRIMARY);
        streamRow.add(liveDot);
        streamLabel.setFont(Theme.font(Font.PLAIN, 11));
        streamLabel.setForeground(Theme.TEXT_SUB);
        streamRow.add(streamLabel);
        streamRow.setVisible(false);
        resultBlock.add(Box.createVerticalStrut(5));
        resultBlock.add(streamRow);

        actionBar.setOpaque(false);
        actionBar.setLayout(new BorderLayout());
        actionBar.setAlignmentX(Component.LEFT_ALIGNMENT);
        actionBar.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
        regenerateButton.setFont(Theme.font(Font.PLAIN, 12));
        regenerateButton.setForeground(Theme.TEXT_SUB);
        regenerateButton.setContentAreaFilled(false);
        regenerateButton.setBorderPainted(false);
        regenerateButton.setFocusPainted(false);
        regenerateButton.setOpaque(false);
        regenerateButton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        regenerateButton.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        regenerateButton.setPreferredSize(new Dimension(102, 30));
        regenerateButton.setToolTipText("回到输入页面，修改目标后重新生成");
        regenerateButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                returnToInput();
            }
        });
        actionBar.add(regenerateButton, BorderLayout.WEST);
        JPanel rightActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        rightActions.setOpaque(false);
        actionHint.setFont(Theme.font(Font.PLAIN, 11));
        actionHint.setForeground(Theme.TEXT_SUB);
        rightActions.add(actionHint);
        addButton.setPreferredSize(new Dimension(136, 40));
        addButton.onClick(new Runnable() {
            @Override
            public void run() {
                addToTodos();
            }
        });
        rightActions.add(addButton);
        actionBar.add(rightActions, BorderLayout.EAST);
        actionBar.setVisible(false);
        resultBlock.add(actionBar);
        resultBlock.setVisible(false);
        assistantBody.add(resultBlock);

        transcript.add(assistantRow);

        chatScroll = new JScrollPane(transcript);
        chatScroll.setBorder(null);
        chatScroll.setOpaque(false);
        chatScroll.getViewport().setOpaque(false);
        chatScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        chatScroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        chatScroll.getVerticalScrollBar().setUnitIncrement(18);
        panel.add(chatScroll, BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildThinkingCard() {
        RoundedPanel card = new RoundedPanel(Theme.CARD, Theme.LINE, 18);
        card.setLayout(new BorderLayout(0, 7));
        card.setBorder(BorderFactory.createEmptyBorder(15, 18, 13, 18));
        card.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        left.setOpaque(false);
        JLabel orb = new JLabel("●");
        orb.setFont(Theme.font(Font.BOLD, 15));
        orb.setForeground(Theme.PRIMARY);
        JLabel title = new JLabel("正在深度思考");
        title.setFont(Theme.font(Font.BOLD, 13));
        title.setForeground(Theme.TEXT_MAIN);
        left.add(orb);
        left.add(title);
        top.add(left, BorderLayout.WEST);
        elapsedLabel.setFont(Theme.font(Font.PLAIN, 11));
        elapsedLabel.setForeground(Theme.TEXT_SUB);
        top.add(elapsedLabel, BorderLayout.EAST);
        card.add(top, BorderLayout.NORTH);

        JLabel desc = new JLabel("理解目标  ·  拆解步骤  ·  估算时间  ·  检查时间块");
        desc.setFont(Theme.font(Font.PLAIN, 11));
        desc.setForeground(Theme.TEXT_SUB);
        desc.setAlignmentX(Component.LEFT_ALIGNMENT);
        desc.setBorder(BorderFactory.createEmptyBorder(0, 27, 0, 0));
        card.add(desc, BorderLayout.CENTER);
        card.add(new ProgressLine(), BorderLayout.SOUTH);
        return card;
    }

    private JPanel buildSkeletonCard() {
        RoundedPanel card = new RoundedPanel(Theme.CARD, Theme.LINE, 16);
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBorder(BorderFactory.createEmptyBorder(2, 16, 2, 16));
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        for (int i = 0; i < 3; i++) {
            JPanel row = new JPanel(new BorderLayout(10, 0));
            row.setOpaque(false);
            row.setBorder(BorderFactory.createEmptyBorder(11, 0, 11, 0));
            row.add(new SkeletonDot(), BorderLayout.WEST);
            JPanel lines = new JPanel();
            lines.setOpaque(false);
            lines.setLayout(new BoxLayout(lines, BoxLayout.Y_AXIS));
            lines.add(new SkeletonBar(i == 1 ? 290 : 230, 10, Theme.tint(Theme.PRIMARY)));
            lines.add(Box.createVerticalStrut(6));
            lines.add(new SkeletonBar(i == 1 ? 330 : 360, 7, Theme.tint(Theme.TEXT_SUB)));
            row.add(lines, BorderLayout.CENTER);
            if (i < 2) {
                row.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.LINE),
                        BorderFactory.createEmptyBorder(11, 0, 11, 0)));
            }
            card.add(row);
        }
        return card;
    }

    private void startPlanning() {
        if (phase == Phase.THINKING || phase == Phase.STREAMING) {
            return;
        }
        final String input = promptArea.getText() == null ? "" : promptArea.getText().trim();
        if (input.isEmpty()) {
            showPromptNotice("请先输入一个要拆解的目标。");
            promptArea.requestFocusInWindow();
            return;
        }
        if (!config.isConfigured()) {
            showPromptNotice("未找到 DeepSeek API 配置：请在本机环境变量 DEEPSEEK_API_KEY 中填入后重试。");
            promptArea.requestFocusInWindow();
            return;
        }
        hidePromptNotice();
        lastRequest = input;
        final Object token = new Object();
        activeRequest = token;
        phase = Phase.THINKING;
        breakdown = null;
        streamedSteps.clear();
        userBubbleLabel.setText(wrapHtml(input, 390));
        promptArea.setText("");

        assistantStatus.setText("正在规划");
        headlineLabel.setText("");
        summaryLabel.setText("");
        summaryLabel.setForeground(Theme.TEXT_SUB);
        summaryLabel.setVisible(false);
        streamedSteps.clear();
        stepsPanel.removeAll();
        stepsPanel.setVisible(false);
        streamRow.setVisible(false);
        actionBar.setVisible(false);
        addButton.setEnabled(false);
        regenerateButton.setEnabled(false);
        actionHint.setText("");
        actionHint.setForeground(Theme.TEXT_SUB);
        showThinkingView();
        elapsedLabel.setText("00:00");
        requestStartedNanos = System.nanoTime();
        elapsedTimer.start();
        cardLayout.show(cards, "chat");
        chatScroll.getVerticalScrollBar().setValue(0);
        setFooterText("正在思考 · 确认之前不会修改任何任务");
        revalidate();

        final LlmTaskPlanner requestPlanner = new LlmTaskPlanner(config.toLlmSettings());
        activePlanner = requestPlanner;
        currentWorker = new SwingWorker<TaskBreakdown, StreamUpdate>() {
            @Override
            protected TaskBreakdown doInBackground() throws Exception {
                return requestPlanner.streamPlan(input,
                        LocalDateTime.now(service.getClock()),
                        new LlmTaskPlanner.StreamListener() {
                            @Override
                            public void onReasoningDelta(String delta) {
                                // 不展示模型原始思维链；只让界面保持“正在思考”状态。
                            }

                            @Override
                            public void onSummary(String summary) {
                                publish(StreamUpdate.summary(summary));
                            }

                            @Override
                            public void onStep(TaskBreakdown.Step step) {
                                publish(StreamUpdate.step(step));
                            }
                        });
            }

            @Override
            protected void process(List<StreamUpdate> chunks) {
                if (!isCurrentRequest(activeRequest, token)) {
                    return;
                }
                for (StreamUpdate update : chunks) {
                    if (update.summary != null) {
                        onStreamSummary(update.summary);
                    }
                    if (update.step != null) {
                        onStreamStep(update.step);
                    }
                }
            }

            @Override
            protected void done() {
                if (!isCurrentRequest(activeRequest, token)) {
                    return;
                }
                try {
                    TaskBreakdown result = get();
                    finishStreaming(result);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    handleFailure("请求被取消。");
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause();
                    String message = cause instanceof LlmException && cause.getMessage() != null
                            ? cause.getMessage() : "请求失败，请稍后重试。";
                    handleFailure(message);
                } catch (RuntimeException e) {
                    handleFailure("请求失败：" + e.getMessage());
                }
            }
        };
        currentWorker.execute();
    }

    private void showThinkingView() {
        thinkingPanel.setVisible(true);
        resultBlock.setVisible(false);
        actionBar.setVisible(false);
        revalidate();
    }

    private void showResultView() {
        thinkingPanel.setVisible(false);
        resultBlock.setVisible(true);
        revalidate();
    }

    private void onStreamSummary(String summary) {
        if (phase == Phase.THINKING) {
            enterStreaming();
        }
        summaryLabel.setForeground(Theme.TEXT_SUB);
        summaryLabel.setText(wrapHtml("规划思路：" + summary, SUMMARY_WIDTH));
        summaryLabel.setVisible(!summary.isEmpty());
        revalidate();
    }

    private void enterStreaming() {
        phase = Phase.STREAMING;
        elapsedTimer.stop();
        showResultView();
        assistantStatus.setText("正在拆解…");
        headlineLabel.setText("正在拆解步骤…");
        streamLabel.setText("正在流式输出");
        streamRow.setVisible(true);
        actionBar.setVisible(true);
        actionHint.setText("生成中，请稍候…");
        addButton.setText("添加到待办");
        addButton.setEnabled(false);
        regenerateButton.setEnabled(false);
        setFooterText("正在流式生成 · 完成后自动校验步骤与时间");
        revalidate();
    }

    private void onStreamStep(TaskBreakdown.Step step) {
        if (phase == Phase.THINKING) {
            enterStreaming();
        }
        streamedSteps.add(step);
        addStepRow(step, streamedSteps.size());
        stepsPanel.setVisible(true);
        streamLabel.setText("已生成 " + streamedSteps.size() + " 步 · 正在流式输出");
        revalidate();
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                scrollToBottom();
            }
        });
    }

    private void finishStreaming(TaskBreakdown result) {
        elapsedTimer.stop();
        activeRequest = null;
        activePlanner = null;
        breakdown = result;
        phase = Phase.READY;
        showResultView();
        assistantStatus.setText("刚刚完成规划");
        headlineLabel.setText(describePlan(result));
        summaryLabel.setForeground(Theme.TEXT_SUB);
        if (result.getSummary().isEmpty()) {
            summaryLabel.setVisible(false);
        } else {
            summaryLabel.setText(wrapHtml("规划思路：" + result.getSummary(), SUMMARY_WIDTH));
            summaryLabel.setVisible(true);
        }
        clearStepRows();
        streamedSteps.clear();
        streamedSteps.addAll(result.getSteps());
        renderStepRows(result.getSteps());
        stepsPanel.setVisible(true);
        streamRow.setVisible(false);
        actionBar.setVisible(true);
        actionHint.setText("将写入 #" + TaskBreakdown.TAG);
        actionHint.setForeground(Theme.TEXT_SUB);
        addButton.setText("添加到待办 · " + result.getSteps().size());
        addButton.setEnabled(true);
        regenerateButton.setEnabled(true);
        setFooterText("确认后才会写入待办 · 可一次撤销整批");
        chatScroll.getVerticalScrollBar().setValue(0);
        revalidate();
    }

    private void handleFailure(String message) {
        elapsedTimer.stop();
        activeRequest = null;
        activePlanner = null;
        breakdown = null;
        phase = Phase.ERROR;
        showResultView();
        assistantStatus.setText("未完成");
        headlineLabel.setText("没能完成这次规划");
        summaryLabel.setForeground(Theme.OVERDUE);
        summaryLabel.setText(wrapHtml("原因：" + message
                + "\n没有写入任何待办。可以修改目标后重试。", SUMMARY_WIDTH));
        summaryLabel.setVisible(true);
        clearStepRows();
        streamedSteps.clear();
        stepsPanel.setVisible(false);
        streamRow.setVisible(false);
        actionBar.setVisible(true);
        actionHint.setText("可修改目标后重试");
        addButton.setText("添加到待办");
        addButton.setEnabled(false);
        regenerateButton.setEnabled(true);
        setFooterText("没有写入任何待办 · 可以修改目标后重试");
        revalidate();
    }

    private void returnToInput() {
        if (phase == Phase.THINKING || phase == Phase.STREAMING) {
            return;
        }
        elapsedTimer.stop();
        activeRequest = null;
        breakdown = null;
        phase = Phase.EMPTY;
        promptArea.setText(lastRequest);
        promptArea.requestFocusInWindow();
        promptArea.setCaretPosition(promptArea.getText().length());
        hidePromptNotice();
        cardLayout.show(cards, "empty");
        setFooterText("生成计划后，确认才会写入待办");
        revalidate();
        repaint();
    }

    private void addToTodos() {
        if (phase != Phase.READY || breakdown == null) {
            return;
        }
        final TaskBreakdown adding = breakdown;
        try {
            int count = service.addTasks(adding.toTaskDetails(),
                    "AI 拆解并添加 " + adding.getSteps().size() + " 条待办");
            breakdown = null;
            phase = Phase.ADDED;
            assistantStatus.setText("已加入待办");
            addButton.setEnabled(false);
            addButton.setText("已添加 " + count + " 条");
            actionHint.setText("已写入待办");
            actionHint.setForeground(Theme.TEXT_SUB);
            setFooterText("已添加 " + count + " 条待办 · 可在主窗口一次撤销整批");
            revalidate();
        } catch (TaskValidationException e) {
            actionHint.setText("添加失败：" + e.getMessage());
            actionHint.setForeground(Theme.OVERDUE);
        }
    }

    private void clearStepRows() {
        stepsPanel.removeAll();
        stepsPanel.revalidate();
        stepsPanel.repaint();
    }

    private void renderStepRows(List<TaskBreakdown.Step> steps) {
        clearStepRows();
        for (int i = 0; i < steps.size(); i++) {
            addStepRow(steps.get(i), i + 1);
        }
    }

    private void addStepRow(TaskBreakdown.Step step, int number) {
        stepsPanel.add(buildStepRow(step, number));
    }

    private JPanel buildStepRow(TaskBreakdown.Step step, int number) {
        JPanel row = new JPanel(new BorderLayout(10, 0));
        row.setOpaque(false);
        row.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.LINE),
                BorderFactory.createEmptyBorder(10, 0, 10, 0)));
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        RoundedPanel badge = new RoundedPanel(Theme.tint(Theme.PRIMARY), null, 12);
        badge.setPreferredSize(new Dimension(24, 24));
        badge.setMaximumSize(new Dimension(24, 24));
        badge.setLayout(new BorderLayout());
        JLabel numberLabel = new JLabel(String.valueOf(number), SwingConstants.CENTER);
        numberLabel.setFont(Theme.font(Font.BOLD, 10));
        numberLabel.setForeground(Theme.PRIMARY);
        badge.add(numberLabel, BorderLayout.CENTER);
        JPanel badgeWrap = new JPanel(new BorderLayout());
        badgeWrap.setOpaque(false);
        badgeWrap.setBorder(BorderFactory.createEmptyBorder(2, 0, 0, 0));
        badgeWrap.add(badge, BorderLayout.NORTH);
        row.add(badgeWrap, BorderLayout.WEST);

        JPanel body = new JPanel();
        body.setOpaque(false);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        JLabel title = new JLabel(wrapHtml(step.getTitle(), 460));
        title.setFont(Theme.font(Font.BOLD, 13));
        title.setForeground(Theme.TEXT_MAIN);
        title.setAlignmentX(Component.LEFT_ALIGNMENT);
        body.add(title);
        body.add(Box.createVerticalStrut(2));
        JLabel meta = new JLabel(formatWindow(step) + "  ·  "
                + step.getEstimatedMinutes() + " 分钟  ·  "
                + step.getPriority().getLabel() + "优先级  ·  " + step.getCategory());
        meta.setFont(Theme.font(Font.PLAIN, 11));
        meta.setForeground(Theme.TEXT_SUB);
        meta.setAlignmentX(Component.LEFT_ALIGNMENT);
        body.add(meta);
        if (step.getDetail() != null && !step.getDetail().isEmpty()) {
            body.add(Box.createVerticalStrut(2));
            JLabel detail = new JLabel(wrapHtml(step.getDetail(), 460));
            detail.setFont(Theme.font(Font.PLAIN, 11));
            detail.setForeground(Theme.TEXT_SUB);
            detail.setAlignmentX(Component.LEFT_ALIGNMENT);
            body.add(detail);
        }
        row.add(body, BorderLayout.CENTER);
        return row;
    }

    private void scrollToBottom() {
        if (chatScroll == null) {
            return;
        }
        chatScroll.getVerticalScrollBar().setValue(
                chatScroll.getVerticalScrollBar().getMaximum());
    }

    static String describePlan(TaskBreakdown breakdown) {
        return "拆成 " + breakdown.getSteps().size() + " 步，预计 "
                + formatDuration(breakdown.getTotalEstimatedMinutes());
    }

    static String formatDuration(int totalMinutes) {
        int hours = totalMinutes / 60;
        int minutes = totalMinutes % 60;
        if (hours > 0 && minutes > 0) {
            return hours + " 小时 " + minutes + " 分钟";
        }
        if (hours > 0) {
            return hours + " 小时";
        }
        return minutes + " 分钟";
    }

    static String formatWindow(TaskBreakdown.Step step) {
        LocalDateTime start = step.getStartAt();
        LocalDateTime end = step.getDueAt();
        String startText = start.format(MONTH_DAY_TIME);
        String endText = end.toLocalDate().equals(start.toLocalDate())
                ? end.format(TIME) : end.format(MONTH_DAY_TIME);
        return startText + "–" + endText;
    }

    static String formatClockSeconds(int seconds) {
        int safe = Math.max(0, seconds);
        return String.format(java.util.Locale.ROOT, "%02d:%02d", safe / 60, safe % 60);
    }

    /** 只接受仍属于当前这次请求的异步回调；关闭或重发后旧 token 一律失效。 */
    static boolean isCurrentRequest(Object activeRequest, Object requestToken) {
        return requestToken != null && requestToken == activeRequest;
    }

    private static String wrapHtml(String text, int width) {
        return "<html><table width='" + width
                + "' cellpadding='0' cellspacing='0'><tr><td>"
                + escapeHtml(text == null ? "" : text).replace("\n", "<br>")
                + "</td></tr></table></html>";
    }

    private static String escapeHtml(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;").replace("\"", "&quot;");
    }

    private static String colorHex(Color color) {
        return String.format("#%02X%02X%02X", color.getRed(), color.getGreen(), color.getBlue());
    }

    /** 供截图工具展示一段已校验的演示计划，不会发网络请求或写任务。 */
    public void showBreakdownForScreenshot(TaskBreakdown breakdown) {
        if (breakdown == null) {
            return;
        }
        this.breakdown = breakdown;
        this.lastRequest = breakdown.getGoal();
        this.phase = Phase.READY;
        this.activeRequest = null;
        userBubbleLabel.setText(wrapHtml(breakdown.getGoal(), 390));
        assistantStatus.setText("刚刚完成规划");
        headlineLabel.setText(describePlan(breakdown));
        summaryLabel.setFont(Theme.font(Font.PLAIN, 13));
        summaryLabel.setForeground(Theme.TEXT_SUB);
        if (breakdown.getSummary().isEmpty()) {
            summaryLabel.setVisible(false);
        } else {
            summaryLabel.setText(wrapHtml("规划思路：" + breakdown.getSummary(), SUMMARY_WIDTH));
            summaryLabel.setVisible(true);
        }
        streamedSteps.clear();
        streamedSteps.addAll(breakdown.getSteps());
        renderStepRows(breakdown.getSteps());
        stepsPanel.setVisible(true);
        streamRow.setVisible(false);
        actionBar.setVisible(true);
        actionHint.setText("将写入 #" + TaskBreakdown.TAG);
        actionHint.setForeground(Theme.TEXT_SUB);
        addButton.setText("添加到待办 · " + breakdown.getSteps().size());
        addButton.setEnabled(true);
        regenerateButton.setEnabled(true);
        thinkingPanel.setVisible(false);
        resultBlock.setVisible(true);
        cardLayout.show(cards, "chat");
        setFooterText("确认后才会写入待办 · 可一次撤销整批");
        chatScroll.getVerticalScrollBar().setValue(0);
        revalidate();
    }

    /** 供截图工具展示流式生成中的中间态；不启动真实网络请求。 */
    public void showStreamingForScreenshot(String goal, String summary,
                                           List<TaskBreakdown.Step> visibleSteps) {
        this.lastRequest = goal == null ? "" : goal;
        this.phase = Phase.STREAMING;
        this.activeRequest = null;
        userBubbleLabel.setText(wrapHtml(lastRequest, 390));
        assistantStatus.setText("正在拆解…");
        headlineLabel.setText("正在拆解步骤…");
        summaryLabel.setFont(Theme.font(Font.PLAIN, 13));
        summaryLabel.setForeground(Theme.TEXT_SUB);
        summaryLabel.setText(wrapHtml("规划思路：" + (summary == null ? "" : summary), SUMMARY_WIDTH));
        summaryLabel.setVisible(true);
        streamedSteps.clear();
        clearStepRows();
        if (visibleSteps != null) {
            for (int i = 0; i < visibleSteps.size(); i++) {
                streamedSteps.add(visibleSteps.get(i));
                addStepRow(visibleSteps.get(i), i + 1);
            }
        }
        stepsPanel.setVisible(!streamedSteps.isEmpty());
        streamLabel.setText("已生成 " + streamedSteps.size() + " 步 · 正在流式输出");
        streamRow.setVisible(true);
        thinkingPanel.setVisible(false);
        resultBlock.setVisible(true);
        actionBar.setVisible(true);
        actionHint.setText("生成中，请稍候…");
        actionHint.setForeground(Theme.TEXT_SUB);
        addButton.setText("添加到待办");
        addButton.setEnabled(false);
        regenerateButton.setEnabled(false);
        cardLayout.show(cards, "chat");
        setFooterText("正在流式生成 · 完成后自动校验步骤与时间");
        chatScroll.getVerticalScrollBar().setValue(0);
        revalidate();
    }

    /** 供截图工具展示“深度思考中”的初始流式状态；不启动真实网络请求。 */
    public void showThinkingForScreenshot(String goal) {
        this.lastRequest = goal == null ? "" : goal;
        this.phase = Phase.THINKING;
        this.activeRequest = null;
        userBubbleLabel.setText(wrapHtml(lastRequest, 390));
        assistantStatus.setText("正在规划");
        elapsedLabel.setText("00:07");
        summaryLabel.setVisible(false);
        stepsPanel.setVisible(false);
        streamRow.setVisible(false);
        actionBar.setVisible(false);
        showThinkingView();
        cardLayout.show(cards, "chat");
        setFooterText("正在思考 · 确认之前不会修改任何任务");
        chatScroll.getVerticalScrollBar().setValue(0);
        revalidate();
    }

    private static final class StreamUpdate {
        final String summary;
        final TaskBreakdown.Step step;

        private StreamUpdate(String summary, TaskBreakdown.Step step) {
            this.summary = summary;
            this.step = step;
        }

        static StreamUpdate summary(String summary) {
            return new StreamUpdate(summary, null);
        }

        static StreamUpdate step(TaskBreakdown.Step step) {
            return new StreamUpdate(null, step);
        }
    }

    private static final class PromptTextArea extends JTextArea {
        private static final long serialVersionUID = 1L;
        private final String hint;

        PromptTextArea(String hint) {
            this.hint = hint;
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (getDocument().getLength() != 0) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                        RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g2.setColor(Theme.TEXT_SUB);
                g2.setFont(Theme.font(Font.PLAIN, 15));
                FontMetrics fm = g2.getFontMetrics();
                int y = getInsets().top + fm.getAscent();
                for (String line : hint.split("\n", -1)) {
                    g2.drawString(line, getInsets().left, y);
                    y += fm.getHeight();
                }
            } finally {
                g2.dispose();
            }
        }

        @Override
        public void updateUI() {
            super.updateUI();
            if (hint != null) {
                repaint();
            }
        }
    }

    private static final class BrandMark extends JComponent {
        private static final long serialVersionUID = 1L;
        private final int size;
        private final int radius;

        BrandMark(int size, int radius) {
            this.size = size;
            this.radius = radius;
            setPreferredSize(new Dimension(size, size));
            setMinimumSize(new Dimension(size, size));
            setMaximumSize(new Dimension(size, size));
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                        RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setPaint(new GradientPaint(0, 0, Theme.PRIMARY,
                        size, size, Theme.PRIMARY_DARK));
                g2.fillRoundRect(0, 0, size, size, radius * 2, radius * 2);
                g2.setColor(Color.WHITE);
                g2.setFont(Theme.font(Font.BOLD, Math.round(size * 0.5f)));
                String star = "✦";
                FontMetrics fm = g2.getFontMetrics();
                int x = (size - fm.stringWidth(star)) / 2;
                int y = (size - fm.getHeight()) / 2 + fm.getAscent();
                g2.drawString(star, x, y);
            } finally {
                g2.dispose();
            }
        }
    }

    private static final class RoundedPanel extends JPanel {
        private static final long serialVersionUID = 1L;
        private final Color fill;
        private final Color border;
        private final int radius;

        RoundedPanel(Color fill, Color border, int radius) {
            this.fill = fill;
            this.border = border;
            this.radius = radius;
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Theme.fillRound((Graphics2D) g, 0, 0, getWidth(), getHeight(), radius,
                    fill == null ? Theme.CARD : fill);
            if (border != null) {
                Theme.drawRound((Graphics2D) g, 0, 0, getWidth() - 1, getHeight() - 1, radius, border);
            }
            super.paintComponent(g);
        }
    }

    private static final class ProgressLine extends JComponent {
        private static final long serialVersionUID = 1L;

        ProgressLine() {
            setAlignmentX(Component.LEFT_ALIGNMENT);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(100, 4);
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, 4);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Theme.fillRound((Graphics2D) g, 0, 0, getWidth(), getHeight(), 2,
                    Theme.tint(Theme.PRIMARY));
            Theme.fillRound((Graphics2D) g, 0, 0, Math.max(4, getWidth() * 44 / 100), getHeight(), 2,
                    Theme.PRIMARY);
        }
    }

    private static final class SkeletonDot extends JComponent {
        private static final long serialVersionUID = 1L;
        private static final int SIZE = 22;

        SkeletonDot() {
            setPreferredSize(new Dimension(SIZE, SIZE));
            setMaximumSize(new Dimension(SIZE, SIZE));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Theme.fillRound((Graphics2D) g, 0, 0, getWidth(), getHeight(), 11,
                    Theme.tint(Theme.PRIMARY));
        }
    }

    private static final class SkeletonBar extends JComponent {
        private static final long serialVersionUID = 1L;
        private final int width;
        private final int height;
        private final Color color;

        SkeletonBar(int width, int height, Color color) {
            this.width = width;
            this.height = height;
            this.color = color;
            setAlignmentX(Component.LEFT_ALIGNMENT);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(width, height);
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(width, height);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Theme.fillRound((Graphics2D) g, 0, 0, getWidth(), getHeight(), Math.min(4, height),
                    color);
        }
    }

    /** 让 transcript 宽度跟随 JScrollPane 视口，而不是被长文本撑出横向滚动。 */
    private static final class TranscriptPanel extends JPanel implements Scrollable {
        private static final long serialVersionUID = 1L;

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(java.awt.Rectangle visibleRect,
                                               int orientation, int direction) {
            return 16;
        }

        @Override
        public int getScrollableBlockIncrement(java.awt.Rectangle visibleRect,
                                                int orientation, int direction) {
            return Math.max(32, visibleRect.height - 32);
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }
}
