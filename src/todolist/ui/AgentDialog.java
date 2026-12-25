package todolist.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Window;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;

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
                    + "这是离线规则 Agent，不联网、不调用大模型；一次只做一种操作。";

    private final TaskService service;
    private final TaskAgent agent;
    private final RoundTextField inputField =
            new RoundTextField("例如：把逾期任务推迟到明天", false);
    private final JTextArea planArea = new JTextArea(INITIAL_TEXT);
    private final PillButton executeButton = new PillButton("执行计划", true);
    private TaskAgent.Plan plan;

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
        JLabel subtitle = new JLabel("离线规则 · 先计划、再确认、可撤销");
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
        PillButton generateButton = new PillButton("生成计划", false);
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
        return footer;
    }

    private void generatePlan() {
        plan = agent.propose(inputField.getTextTrimmed());
        planArea.setText(plan.getMessage());
        planArea.setCaretPosition(0);
        executeButton.setEnabled(plan.isExecutable());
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
