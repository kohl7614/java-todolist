package todolist.ui;

import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Window;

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

import todolist.agent.LlmCommandClient;
import todolist.agent.LlmException;
import todolist.agent.LlmSettings;
import todolist.agent.TaskAgent;
import todolist.exception.TaskValidationException;
import todolist.service.TaskService;

/**
 * 任务管家 Agent 对话框：输入一句整理指令 → 预览计划 → 用户确认执行。
 * 计划生成是只读的；执行中只有“执行计划”按钮会调用 TaskService 批量 API。
 */
public class AgentDialog extends JDialog {

    private static final long serialVersionUID = 1L;

    private static final String[] EXAMPLES = {
            "把逾期任务推迟到明天",
            "完成今天到期的任务",
            "给 #论文 的任务加标签 #重要",
            "把 #论文 的任务设为高优先级",
            "今天先做什么？"
    };

    private static final String INITIAL_TEXT =
            "我会把你的整理指令变成一份可确认的计划。\n"
                    + "在点击“执行计划”之前，不会修改任何任务。\n\n"
                    + "可以输入：\n"
                    + "· 把逾期任务推迟到明天\n"
                    + "· 完成今天到期的任务\n"
                    + "· 给 #论文 的任务加标签 #重要\n"
                    + "· 把 #论文 的任务设为高优先级\n"
                    + "· 删除已完成的任务\n"
                    + "· 今天先做什么？\n\n"
                    + "默认使用离线规则 Agent，不联网。可在下方「联网设置…」中手动启用"
                    + "可选联网增强：仅在本地规则无法生成可执行计划时，才把这一句输入"
                    + "发送到你配置的服务，不会发送任务列表或备注。\n"
                    + "一次只做一种操作。";

    private final TaskService service;
    private final TaskAgent agent;
    private final RoundTextField inputField =
            new RoundTextField("例如：把逾期任务推迟到明天", false);
    private final JTextArea planArea = new JTextArea(INITIAL_TEXT);
    private final PillButton generateButton = new PillButton("生成计划", false);
    private final PillButton settingsButton = new PillButton("联网设置…", false);
    private final PillButton executeButton = new PillButton("执行计划", true);
    private final JLabel llmStatusLabel = new JLabel();
    private LlmSettings llmSettings = LlmSettings.load();
    private TaskAgent.Plan plan;
    private boolean llmBusy;
    private int llmSettingsVersion;

    public AgentDialog(Window owner, TaskService service) {
        super(owner, "任务管家 Agent", ModalityType.APPLICATION_MODAL);
        this.service = service;
        this.agent = new TaskAgent(service);
        setSize(720, 600);
        setMinimumSize(new Dimension(600, 480));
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
        JLabel title = new JLabel("✦ 任务管家 Agent");
        title.setFont(Theme.font(Font.BOLD, 20));
        title.setForeground(Theme.TEXT_MAIN);
        header.add(title, BorderLayout.NORTH);
        JLabel subtitle = new JLabel("默认离线规则 · 先计划、再确认、可撤销");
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
        JLabel label = new JLabel("用一句话告诉我你要整理什么");
        label.setFont(Theme.font(Font.BOLD, 13));
        label.setForeground(Theme.TEXT_MAIN);
        label.setAlignmentX(LEFT_ALIGNMENT);
        area.add(label);
        area.add(Box.createVerticalStrut(5));

        inputField.setPreferredSize(new Dimension(600, 36));
        inputField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        inputField.setAlignmentX(LEFT_ALIGNMENT);
        inputField.onSubmit(new Runnable() {
            @Override
            public void run() {
                generatePlan();
            }
        });
        inputField.onTextChanged(new Runnable() {
            @Override
            public void run() {
                if (plan != null) {
                    plan = null;
                    executeButton.setEnabled(false);
                    planArea.setText("输入已修改，请点击「生成计划」重新确认。");
                    planArea.setCaretPosition(0);
                }
            }
        });
        area.add(inputField);
        area.add(Box.createVerticalStrut(8));

        JPanel examples = new JPanel(new GridLayout(0, 2, 6, 5));
        examples.setOpaque(false);
        for (final String text : EXAMPLES) {
            PillButton button = new PillButton(text, false);
            button.setPreferredSize(new Dimension(280, 28));
            button.onClick(new Runnable() {
                @Override
                public void run() {
                    inputField.setText(text);
                    generatePlan();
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
                generatePlan();
            }
        });
        buttons.add(generateButton);
        executeButton.setPreferredSize(new Dimension(96, 32));
        executeButton.setEnabled(false);
        executeButton.onClick(new Runnable() {
            @Override
            public void run() {
                executePlan();
            }
        });
        buttons.add(executeButton);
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

        JPanel llmArea = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        llmArea.setOpaque(false);
        settingsButton.setPreferredSize(new Dimension(92, 32));
        settingsButton.setToolTipText("可选联网增强：默认关闭，需网络与 API key");
        settingsButton.onClick(new Runnable() {
            @Override
            public void run() {
                openLlmSettings();
            }
        });
        llmStatusLabel.setFont(Theme.font(Font.PLAIN, 12));
        llmStatusLabel.setForeground(Theme.TEXT_SUB);
        refreshLlmStatus();
        llmArea.add(settingsButton);
        llmArea.add(llmStatusLabel);
        footer.add(llmArea, BorderLayout.WEST);
        return footer;
    }

    private void generatePlan() {
        if (llmBusy) {
            return;
        }
        String input = inputField.getTextTrimmed();
        plan = agent.propose(input);
        planArea.setText(plan.getMessage());
        planArea.setCaretPosition(0);
        executeButton.setEnabled(plan.isExecutable());
        if (!plan.isExecutable() && !input.isEmpty() && llmSettings.isConfigured()) {
            startLlmRewrite(input, plan);
        }
    }

    /**
     * 联网请求不得阻塞 EDT：按钮立即禁用，SwingWorker 完成后在 EDT 上重新进入
     * TaskAgent.propose；输入被修改则丢弃旧结果。API key 只在 client 的 header 内。
     */
    private void startLlmRewrite(final String requestInput,
                                 final TaskAgent.Plan requestPlan) {
        llmBusy = true;
        generateButton.setEnabled(false);
        settingsButton.setEnabled(false);
        executeButton.setEnabled(false);
        final Cursor previous = getCursor();
        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        final String offlineMessage = requestPlan.getMessage();
        planArea.setText(offlineMessage + "\n\n正在请求可选联网增强…");
        planArea.setCaretPosition(0);
        final LlmSettings requestSettings = llmSettings;
        final int requestSettingsVersion = llmSettingsVersion;
        new SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() throws Exception {
                return new LlmCommandClient(requestSettings).rewriteCommand(requestInput);
            }

            @Override
            protected void done() {
                llmBusy = false;
                generateButton.setEnabled(true);
                settingsButton.setEnabled(true);
                setCursor(previous);
                if (isStaleLlmResult(requestPlan, plan, requestInput,
                        inputField.getTextTrimmed())) {
                    return;
                }
                if (requestSettingsVersion != llmSettingsVersion) {
                    plan = requestPlan;
                    planArea.setText(offlineMessage
                            + "\n\n联网设置已更改，请重新生成计划。");
                    planArea.setCaretPosition(0);
                    executeButton.setEnabled(false);
                    return;
                }
                try {
                    String rewritten = get();
                    TaskAgent.Plan enhanced = agent.propose(rewritten);
                    plan = enhanced;
                    planArea.setText("联网增强改写为：" + rewritten + "\n\n"
                            + enhanced.getMessage());
                    planArea.setCaretPosition(0);
                    executeButton.setEnabled(enhanced.isExecutable());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    showLlmFailure(offlineMessage, "请求被取消。");
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause();
                    showLlmFailure(offlineMessage, cause instanceof LlmException
                            && cause.getMessage() != null ? cause.getMessage() : "请求失败。");
                } catch (RuntimeException e) {
                    showLlmFailure(offlineMessage, "请求失败：" + e.getMessage());
                }
            }
        }.execute();
    }

    static boolean isStaleLlmResult(TaskAgent.Plan requestPlan, TaskAgent.Plan currentPlan,
                                    String requestInput, String currentInput) {
        return requestPlan == null || currentPlan != requestPlan
                || requestInput == null || !requestInput.equals(currentInput);
    }

    private void showLlmFailure(String offlineMessage, String detail) {
        planArea.setText(offlineMessage + "\n\n联网增强失败：" + detail);
        planArea.setCaretPosition(0);
        executeButton.setEnabled(false);
    }

    private void refreshLlmStatus() {
        if (llmSettings.isConfigured()) {
            llmStatusLabel.setText("联网增强：已启用");
            llmStatusLabel.setToolTipText("离线规则无法生成可执行计划时，才发送这一句输入");
        } else if (llmSettings.isEnabled()) {
            llmStatusLabel.setText("联网增强：配置不完整");
        } else {
            llmStatusLabel.setText("联网增强：关闭（默认离线）");
        }
    }

    private void openLlmSettings() {
        final JCheckBox enabled = new JCheckBox("启用联网增强（默认关闭）",
                llmSettings.isEnabled());
        final JTextField endpoint = new JTextField(llmSettings.getEndpoint(), 34);
        final JTextField model = new JTextField(llmSettings.getModel(), 22);
        final JPasswordField apiKey = new JPasswordField(llmSettings.getApiKey(), 24);
        JPanel form = new JPanel(new GridLayout(0, 1, 0, 4));
        form.add(enabled);
        form.add(new JLabel("OpenAI 兼容 chat/completions 完整 URL"));
        form.add(endpoint);
        form.add(new JLabel("模型名"));
        form.add(model);
        form.add(new JLabel("API Key（仅保存在本机 Preferences，未加密）"));
        form.add(apiKey);
        JTextArea notice = new JTextArea(
                "开启后，仅在本地规则无法生成可执行计划时，才把你输入的这句话发送到该服务；"
                        + "不会发送任务列表、任务标题或备注。结果必须重新经离线 Agent 解析，"
                        + "并仍需你点击「执行计划」才会修改任务。");
        notice.setEditable(false);
        notice.setLineWrap(true);
        notice.setWrapStyleWord(true);
        notice.setOpaque(false);
        notice.setRows(3);
        notice.setColumns(34);
        notice.setFont(Theme.font(Font.PLAIN, 12));
        notice.setForeground(Theme.TEXT_SUB);
        notice.setBorder(BorderFactory.createEmptyBorder(6, 0, 0, 0));
        form.add(notice);
        int result = JOptionPane.showConfirmDialog(this, form, "联网增强设置（可选）",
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
                    "启用联网增强需要 http(s) 完整 endpoint、模型名与 API Key。\n"
                            + "本次设置未保存。", "联网增强设置",
                    JOptionPane.WARNING_MESSAGE);
            return;
        }
        llmSettings = new LlmSettings(enabled.isSelected(), endpointText, modelText, keyText);
        llmSettings.save();
        llmSettingsVersion++;
        refreshLlmStatus();
    }

    private void executePlan() {
        if (plan == null || !plan.isExecutable()) {
            return;
        }
        try {
            int changed = agent.execute(plan);
            String undo = service.undoDescription();
            StringBuilder result = new StringBuilder();
            if (changed > 0) {
                result.append("✓ 已执行：").append(changed).append(" 项任务。");
                if (undo != null) {
                    result.append("\n撤销记录：").append(undo);
                }
                result.append("\n\n可以在主窗口的撤销按钮撤回这一批修改。");
            } else {
                result.append("计划已过期：没有任务被修改（目标可能已被删除或已处于目标状态）。");
            }
            result.append("\n\n—— 刚才的计划 ——\n").append(plan.getMessage());
            planArea.setText(result.toString());
            planArea.setCaretPosition(0);
            plan = null;
            executeButton.setEnabled(false);
        } catch (TaskValidationException e) {
            planArea.setText("无法执行：\n" + e.getMessage() + "\n\n—— 刚才的计划 ——\n"
                    + plan.getMessage());
            planArea.setCaretPosition(0);
            executeButton.setEnabled(false);
        }
    }

    /** 供截图工具展示一个已生成的计划（不执行）。 */
    public void showPlanForScreenshot(String command) {
        inputField.setText(command);
        generatePlan();
    }
}
