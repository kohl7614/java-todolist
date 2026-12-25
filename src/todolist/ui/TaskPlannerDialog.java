package todolist.ui;

import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Window;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingWorker;

import java.util.concurrent.ExecutionException;

import todolist.agent.LlmException;
import todolist.agent.LlmSettings;
import todolist.agent.LlmTaskPlanner;
import todolist.agent.TaskBreakdown;
import todolist.exception.TaskValidationException;
import todolist.service.TaskService;

/**
 * 思考型任务规划 Agent：一个目标 → 模型拆解步骤并估算耗时/排期 → 本地预览 →
 * 用户确认后一次性批量写入待办。网络请求只由已配置的 OpenAI 兼容模型完成。
 */
public class TaskPlannerDialog extends JDialog {

    private static final long serialVersionUID = 1L;
    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("HH:mm");

    private static final String[] EXAMPLES = {
            "两周内完成 Java 课程设计报告",
            "三天准备高数期末考试",
            "策划一次周末露营",
            "读完一本书并整理笔记"
    };

    private static final String INITIAL_TEXT =
            "输入一个目标，例如「两周内完成 Java 课程设计报告」。\n\n"
                    + "点击「生成拆解」后，你配置的思考模型会把目标拆成 2–10 个可执行步骤，"
                    + "为每一步估算分钟数并安排时间块。\n\n"
                    + "确认前不会修改任何任务；点击「添加到待办」才会把这组步骤写入待办，"
                    + "统一加 #" + TaskBreakdown.TAG + " 标签，可在主窗口一次撤销整批。\n\n"
                    + "思考模型需要联网：请点击「模型设置…」启用并配置 OpenAI 兼容 endpoint、"
                    + "模型与 API Key。未配置时不会发送任何网络请求。";

    private final TaskService service;
    private final RoundTextField goalField =
            new RoundTextField("例如：两周内完成 Java 课程设计报告", false);
    private final RoundTextField constraintField =
            new RoundTextField("可选：本周日截止；每天最多 2 小时", false);
    private final JTextArea planArea = new JTextArea(INITIAL_TEXT);
    private final PillButton generateButton = new PillButton("生成拆解", false);
    private final PillButton addButton = new PillButton("添加到待办", true);
    private final PillButton settingsButton = new PillButton("模型设置…", false);
    private final PillButton legacyButton = new PillButton("规则快捷指令…", false);
    private final JLabel modelStatusLabel = new JLabel();

    private LlmSettings llmSettings;
    private TaskBreakdown breakdown;
    private boolean busy;
    private int settingsVersion;
    /** 用于丢弃已经过期的异步结果；任何输入修改都会把它清空。 */
    private Object activeRequest;

    public TaskPlannerDialog(Window owner, TaskService service) {
        this(owner, service, LlmSettings.load());
    }

    public TaskPlannerDialog(Window owner, TaskService service, LlmSettings settings) {
        super(owner, "思考任务规划 Agent", ModalityType.APPLICATION_MODAL);
        if (service == null) {
            throw new IllegalArgumentException("service 不能为空");
        }
        this.service = service;
        this.llmSettings = settings == null ? LlmSettings.disabled() : settings;
        setSize(780, 760);
        setMinimumSize(new Dimension(680, 560));
        setLocationRelativeTo(owner);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        getContentPane().setBackground(Theme.BG);
        getContentPane().setLayout(new BorderLayout());
        getContentPane().add(buildHeader(), BorderLayout.NORTH);
        getContentPane().add(buildCenter(), BorderLayout.CENTER);
        getContentPane().add(buildFooter(), BorderLayout.SOUTH);
    }

    private JPanel buildHeader() {
        JPanel header = new JPanel(new BorderLayout(0, 4));
        header.setBackground(Theme.CARD);
        header.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.LINE),
                BorderFactory.createEmptyBorder(18, 22, 13, 22)));
        JPanel titleRow = new JPanel(new BorderLayout());
        titleRow.setOpaque(false);
        JLabel title = new JLabel("✦ 思考任务规划 Agent");
        title.setFont(Theme.font(Font.BOLD, 20));
        title.setForeground(Theme.TEXT_MAIN);
        titleRow.add(title, BorderLayout.WEST);

        legacyButton.setPreferredSize(new Dimension(132, 30));
        legacyButton.setToolTipText("打开旧的离线规则快捷指令窗口");
        legacyButton.onClick(new Runnable() {
            @Override
            public void run() {
                new AgentDialog(TaskPlannerDialog.this, service).setVisible(true);
                LlmSettings latest = LlmSettings.load();
                if (!sameSettings(llmSettings, latest)) {
                    llmSettings = latest;
                    settingsVersion++;
                    refreshModelStatus();
                    if (breakdown != null) {
                        invalidatePlan();
                        planArea.setText("模型设置已更改，请点击「生成拆解」重新确认。");
                    }
                }
            }
        });
        titleRow.add(legacyButton, BorderLayout.EAST);
        header.add(titleRow, BorderLayout.NORTH);

        JLabel subtitle = new JLabel("拆解目标 · 估算耗时 · 规划时间 → 确认后加入待办");
        subtitle.setFont(Theme.font(Font.PLAIN, 12));
        subtitle.setForeground(Theme.TEXT_SUB);
        header.add(subtitle, BorderLayout.SOUTH);
        return header;
    }

    private JPanel buildCenter() {
        JPanel center = new JPanel(new BorderLayout(0, 8));
        center.setBackground(Theme.BG);
        center.setBorder(BorderFactory.createEmptyBorder(12, 22, 8, 22));
        center.add(buildInputArea(), BorderLayout.NORTH);
        center.add(buildPlanArea(), BorderLayout.CENTER);
        return center;
    }

    private JPanel buildInputArea() {
        JPanel area = new JPanel();
        area.setLayout(new BoxLayout(area, BoxLayout.Y_AXIS));
        area.setOpaque(false);
        JLabel label = new JLabel("输入一个目标，我帮你拆成步骤并排好时间");
        label.setFont(Theme.font(Font.BOLD, 13));
        label.setForeground(Theme.TEXT_MAIN);
        label.setAlignmentX(LEFT_ALIGNMENT);
        area.add(label);
        area.add(Box.createVerticalStrut(5));

        goalField.setPreferredSize(new Dimension(640, 38));
        goalField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        goalField.setAlignmentX(LEFT_ALIGNMENT);
        goalField.onSubmit(new Runnable() {
            @Override
            public void run() {
                startBreakdown();
            }
        });
        goalField.onTextChanged(new Runnable() {
            @Override
            public void run() {
                invalidatePlan();
            }
        });
        area.add(goalField);
        area.add(Box.createVerticalStrut(5));

        JLabel optional = new JLabel("补充要求（可选）");
        optional.setFont(Theme.font(Font.PLAIN, 12));
        optional.setForeground(Theme.TEXT_SUB);
        optional.setAlignmentX(LEFT_ALIGNMENT);
        area.add(optional);
        area.add(Box.createVerticalStrut(3));
        constraintField.setPreferredSize(new Dimension(640, 32));
        constraintField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));
        constraintField.setAlignmentX(LEFT_ALIGNMENT);
        constraintField.onSubmit(new Runnable() {
            @Override
            public void run() {
                startBreakdown();
            }
        });
        constraintField.onTextChanged(new Runnable() {
            @Override
            public void run() {
                invalidatePlan();
            }
        });
        area.add(constraintField);
        area.add(Box.createVerticalStrut(7));

        JLabel examplesLabel = new JLabel("示例目标（点击填入）");
        examplesLabel.setFont(Theme.font(Font.PLAIN, 12));
        examplesLabel.setForeground(Theme.TEXT_SUB);
        examplesLabel.setAlignmentX(LEFT_ALIGNMENT);
        area.add(examplesLabel);
        area.add(Box.createVerticalStrut(3));

        JPanel examples = new JPanel(new GridLayout(0, 2, 6, 5));
        examples.setOpaque(false);
        for (final String text : EXAMPLES) {
            PillButton button = new PillButton(text, false);
            button.setPreferredSize(new Dimension(310, 28));
            button.onClick(new Runnable() {
                @Override
                public void run() {
                    goalField.setText(text);
                    constraintField.clear();
                    goalField.focusInput();
                }
            });
            examples.add(button);
        }
        examples.setAlignmentX(LEFT_ALIGNMENT);
        int rows = (EXAMPLES.length + 1) / 2;
        examples.setMaximumSize(new Dimension(Integer.MAX_VALUE, rows * 28 + (rows - 1) * 5));
        area.add(examples);
        return area;
    }

    private JScrollPane buildPlanArea() {
        planArea.setEditable(false);
        planArea.setLineWrap(true);
        planArea.setWrapStyleWord(true);
        planArea.setFont(Theme.font(Font.PLAIN, 14));
        planArea.setBackground(Theme.FIELD_BG);
        planArea.setForeground(Theme.TEXT_MAIN);
        planArea.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));
        planArea.getAccessibleContext().setAccessibleName("任务拆解计划预览");
        JScrollPane scroll = new JScrollPane(planArea);
        scroll.setBorder(BorderFactory.createLineBorder(Theme.LINE, 1, true));
        scroll.getViewport().setBackground(Theme.FIELD_BG);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        return scroll;
    }

    private JPanel buildFooter() {
        JPanel footer = new JPanel(new BorderLayout());
        footer.setBackground(Theme.BG);
        footer.setBorder(BorderFactory.createEmptyBorder(0, 22, 15, 22));
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        generateButton.setPreferredSize(new Dimension(96, 32));
        generateButton.onClick(new Runnable() {
            @Override
            public void run() {
                startBreakdown();
            }
        });
        buttons.add(generateButton);
        addButton.setPreferredSize(new Dimension(112, 32));
        addButton.setEnabled(false);
        addButton.onClick(new Runnable() {
            @Override
            public void run() {
                addToTodos();
            }
        });
        buttons.add(addButton);
        PillButton closeButton = new PillButton("关闭", false);
        closeButton.setPreferredSize(new Dimension(72, 32));
        closeButton.onClick(new Runnable() {
            @Override
            public void run() {
                dispose();
            }
        });
        buttons.add(closeButton);
        footer.add(buttons, BorderLayout.CENTER);

        JPanel modelArea = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        modelArea.setOpaque(false);
        settingsButton.setPreferredSize(new Dimension(92, 32));
        settingsButton.setToolTipText("配置思考任务规划使用的 OpenAI 兼容模型");
        settingsButton.onClick(new Runnable() {
            @Override
            public void run() {
                openModelSettings();
            }
        });
        modelStatusLabel.setFont(Theme.font(Font.PLAIN, 12));
        modelStatusLabel.setForeground(Theme.TEXT_SUB);
        refreshModelStatus();
        modelArea.add(settingsButton);
        modelArea.add(modelStatusLabel);
        footer.add(modelArea, BorderLayout.WEST);
        return footer;
    }

    private void startBreakdown() {
        if (busy) {
            return;
        }
        String goal = goalField.getTextTrimmed();
        if (goal.isEmpty()) {
            breakdown = null;
            addButton.setEnabled(false);
            planArea.setText("请先输入一个要拆解的目标。例如：两周内完成 Java 课程设计报告");
            planArea.setCaretPosition(0);
            return;
        }
        if (!llmSettings.isConfigured()) {
            breakdown = null;
            addButton.setEnabled(false);
            planArea.setText("思考模型还没有配置。\n\n"
                    + "1. 点击下方「模型设置…」\n"
                    + "2. 勾选启用并填写 OpenAI 兼容 endpoint、模型名与 API Key\n"
                    + "3. 再点击「生成拆解」\n\n"
                    + "未配置时不会发出任何网络请求，也不会修改任务。");
            planArea.setCaretPosition(0);
            return;
        }
        final String requestGoal = goal;
        final String requestConstraints = constraintField.getTextTrimmed();
        final LlmSettings requestSettings = llmSettings;
        final int requestSettingsVersion = settingsVersion;
        final Object token = new Object();
        activeRequest = token;
        busy = true;
        breakdown = null;
        addButton.setEnabled(false);
        generateButton.setEnabled(false);
        settingsButton.setEnabled(false);
        legacyButton.setEnabled(false);
        final Cursor previous = getCursor();
        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        planArea.setText("正在让思考模型拆解目标并规划时间…\n\n目标：" + requestGoal
                + "\n\n配置的模型支持深度思考时可能需要更久，请稍候。");
        planArea.setCaretPosition(0);
        new SwingWorker<TaskBreakdown, Void>() {
            @Override
            protected TaskBreakdown doInBackground() throws Exception {
                return new LlmTaskPlanner(requestSettings).plan(requestGoal,
                        requestConstraints, LocalDateTime.now(service.getClock()));
            }

            @Override
            protected void done() {
                busy = false;
                generateButton.setEnabled(true);
                settingsButton.setEnabled(true);
                legacyButton.setEnabled(true);
                setCursor(previous);
                if (isStalePlannerResult(token, activeRequest, requestGoal,
                        goalField.getTextTrimmed(), requestConstraints,
                        constraintField.getTextTrimmed())) {
                    return;
                }
                activeRequest = null;
                if (requestSettingsVersion != settingsVersion) {
                    breakdown = null;
                    addButton.setEnabled(false);
                    planArea.setText("模型设置已更改，请点击「生成拆解」重新确认。");
                    planArea.setCaretPosition(0);
                    return;
                }
                try {
                    TaskBreakdown result = get();
                    breakdown = result;
                    planArea.setText(renderBreakdown(result));
                    planArea.setCaretPosition(0);
                    addButton.setEnabled(true);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    showFailure("请求被取消。");
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause();
                    showFailure(cause instanceof LlmException && cause.getMessage() != null
                            ? cause.getMessage() : "请求失败，请稍后重试。");
                } catch (RuntimeException e) {
                    showFailure("请求失败：" + e.getMessage());
                }
            }
        }.execute();
    }

    private void showFailure(String detail) {
        breakdown = null;
        addButton.setEnabled(false);
        planArea.setText("无法生成拆解：\n" + detail
                + "\n\n你的目标没有被修改。请稍后点击「生成拆解」重试，"
                + "或在「模型设置…」中检查 endpoint、模型名和 API Key。");
        planArea.setCaretPosition(0);
    }

    private void invalidatePlan() {
        activeRequest = null;
        breakdown = null;
        addButton.setEnabled(false);
        planArea.setText("目标或补充要求已修改，请点击「生成拆解」重新确认。");
        planArea.setCaretPosition(0);
    }

    private void addToTodos() {
        if (busy || breakdown == null) {
            return;
        }
        final TaskBreakdown adding = breakdown;
        try {
            int count = service.addTasks(adding.toTaskDetails(),
                    "AI 拆解并添加 " + adding.getSteps().size() + " 条待办");
            String undo = service.undoDescription();
            String preview = planArea.getText();
            StringBuilder success = new StringBuilder();
            success.append("✓ 已添加 ").append(count).append(" 条待办。");
            if (undo != null) {
                success.append("\n撤销记录：").append(undo)
                        .append("\n可在主窗口撤销按钮一次撤回整批。");
            }
            success.append("\n\n—— 已添加的拆解计划 ——\n").append(preview);
            planArea.setText(success.toString());
            planArea.setCaretPosition(0);
            breakdown = null;
            activeRequest = null;
            addButton.setEnabled(false);
        } catch (TaskValidationException e) {
            planArea.setText("无法添加到待办：\n" + e.getMessage()
                    + "\n\n—— 刚才的拆解计划 ——\n" + planArea.getText());
            planArea.setCaretPosition(0);
        }
    }

    /**
     * 把模型计划转成用户可读的预览文本。模型只提供候选内容，预览/写入的
     * 步骤与时间块均为经过本地校验的当次对象。
     */
    static String renderBreakdown(TaskBreakdown breakdown) {
        StringBuilder sb = new StringBuilder();
        sb.append("目标：").append(breakdown.getGoal()).append("\n");
        if (!breakdown.getSummary().isEmpty()) {
            sb.append("规划思路：").append(breakdown.getSummary()).append("\n");
        }
        sb.append("共 ").append(breakdown.getSteps().size()).append(" 步，预计 ")
                .append(formatDuration(breakdown.getTotalEstimatedMinutes())).append("。\n\n");
        List<TaskBreakdown.Step> steps = breakdown.getSteps();
        for (int i = 0; i < steps.size(); i++) {
            TaskBreakdown.Step step = steps.get(i);
            sb.append(i + 1).append(". [").append(step.getPriority().getLabel())
                    .append("优先级] ").append(step.getTitle()).append("\n");
            sb.append("   时间：").append(step.getStartAt().format(DATE_TIME))
                    .append("–").append(step.getDueAt().format(TIME))
                    .append("（").append(step.getEstimatedMinutes()).append(" 分钟） · ")
                    .append(step.getCategory()).append("\n");
            if (!step.getDetail().isEmpty()) {
                sb.append("   完成标准：").append(step.getDetail()).append("\n");
            }
        }
        sb.append("\n点击「添加到待办」会创建 ").append(steps.size())
                .append(" 条待办，统一标签 #").append(TaskBreakdown.TAG)
                .append("；主窗口可一次撤销整批。");
        return sb.toString();
    }

    /**
     * 异步结果只在这一个请求仍是最新、且目标和补充要求逐字未变（trim 后）时可用。
     * 文档监听器会在任何编辑时清空 activeRequest，即使改回原文也不能复活旧结果。
     */
    static boolean isStalePlannerResult(Object requestToken, Object activeToken,
                                        String requestGoal, String currentGoal,
                                        String requestConstraints, String currentConstraints) {
        return requestToken == null || requestToken != activeToken
                || !requestGoal.equals(currentGoal)
                || !requestConstraints.equals(currentConstraints);
    }

    private static String formatDuration(int totalMinutes) {
        int hours = totalMinutes / 60;
        int minutes = totalMinutes % 60;
        if (hours > 0 && minutes > 0) {
            return hours + " 小时 " + minutes + " 分钟（" + totalMinutes + " 分钟）";
        }
        if (hours > 0) {
            return hours + " 小时（" + totalMinutes + " 分钟）";
        }
        return totalMinutes + " 分钟";
    }

    private void refreshModelStatus() {
        if (llmSettings.isConfigured()) {
            String model = llmSettings.getModel();
            if (model.length() > 22) {
                model = model.substring(0, 22) + "…";
            }
            modelStatusLabel.setText("思考模型：" + model);
            modelStatusLabel.setToolTipText("已配置；生成拆解会把目标和补充要求发送给该模型");
        } else if (llmSettings.isEnabled()) {
            modelStatusLabel.setText("思考模型：配置不完整");
        } else {
            modelStatusLabel.setText("思考模型：未配置");
        }
    }

    private void openModelSettings() {
        final JCheckBox enabled = new JCheckBox("启用思考模型（OpenAI 兼容，默认关闭）",
                llmSettings.isEnabled());
        final JTextField endpoint = new JTextField(llmSettings.getEndpoint(), 38);
        final JTextField model = new JTextField(llmSettings.getModel(), 26);
        final JPasswordField apiKey = new JPasswordField(llmSettings.getApiKey(), 30);
        JPanel form = new JPanel(new GridLayout(0, 1, 0, 4));
        form.add(enabled);
        form.add(new JLabel("chat/completions 完整 URL（http/https）"));
        form.add(endpoint);
        form.add(new JLabel("模型名（例如支持思考的 deepseek-reasoner）"));
        form.add(model);
        form.add(new JLabel("API Key（保存在本机 Preferences，未加密，不写日志）"));
        form.add(apiKey);
        JTextArea notice = new JTextArea(
                "生成拆解时会把你的目标、补充要求和当前时间发送到该服务，"
                        + "不会发送已有任务列表、标题、备注、标签或专注历史。"
                        + "模型返回的步骤会先在本地校验并预览，点击「添加到待办」前不会修改任务。"
                        + "网络或模型失败时不影响离线使用。");
        notice.setEditable(false);
        notice.setLineWrap(true);
        notice.setWrapStyleWord(true);
        notice.setOpaque(false);
        notice.setRows(4);
        notice.setColumns(38);
        notice.setFont(Theme.font(Font.PLAIN, 12));
        notice.setForeground(Theme.TEXT_SUB);
        notice.setBorder(BorderFactory.createEmptyBorder(6, 0, 0, 0));
        form.add(notice);
        int result = JOptionPane.showConfirmDialog(this, form, "思考模型设置",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (result != JOptionPane.OK_OPTION) {
            return;
        }
        String endpointText = endpoint.getText().trim();
        String modelText = model.getText().trim();
        String keyText = new String(apiKey.getPassword()).trim();
        if (enabled.isSelected() && (!LlmSettings.isHttpUrl(endpointText)
                || modelText.isEmpty() || keyText.isEmpty())) {
            JOptionPane.showMessageDialog(this,
                    "启用思考模型需要 http(s) 完整 endpoint、模型名与 API Key。\n本次设置未保存。",
                    "思考模型设置", JOptionPane.WARNING_MESSAGE);
            return;
        }
        llmSettings = new LlmSettings(enabled.isSelected(), endpointText, modelText, keyText);
        llmSettings.save();
        settingsVersion++;
        refreshModelStatus();
        if (breakdown != null) {
            invalidatePlan();
            planArea.setText("模型设置已更改，请点击「生成拆解」重新确认。");
        }
    }

    private static boolean sameSettings(LlmSettings a, LlmSettings b) {
        return a.isEnabled() == b.isEnabled()
                && a.getEndpoint().equals(b.getEndpoint())
                && a.getModel().equals(b.getModel())
                && a.getApiKey().equals(b.getApiKey());
    }

    /** 供截图工具展示一段已校验的演示计划，不会发网络请求或写任务。 */
    public void showBreakdownForScreenshot(TaskBreakdown breakdown) {
        if (breakdown == null) {
            return;
        }
        goalField.setText(breakdown.getGoal());
        constraintField.clear();
        this.breakdown = breakdown;
        planArea.setText(renderBreakdown(breakdown));
        planArea.setCaretPosition(0);
        addButton.setEnabled(true);
    }
}
