package todolist.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.time.LocalDate;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JTextField;

import todolist.exception.TaskException;
import todolist.model.Priority;
import todolist.model.Task;
import todolist.service.TaskService;

/**
 * 任务编辑对话框：同时承担「新建任务」和「编辑已有任务」两种功能。
 * <p>表单包含：标题、备注、优先级（下拉框）、分类（下拉框）、
 * 截止日期（复选框启用 + 年/月/日三个下拉框）。
 * 保存时把表单数据交给 TaskService，若抛出业务异常
 * （如标题为空）则弹窗提示，不关闭对话框，让用户继续修改。</p>
 */
public class TaskEditorDialog extends JDialog {

    private static final long serialVersionUID = 1L;

    private final TaskService service;
    /** 正在编辑的任务；null 表示新建模式 */
    private final Task editing;

    private final JTextField titleField = new JTextField();
    private final JTextArea noteArea = new JTextArea(3, 20);
    private final JComboBox<Priority> priorityCombo = new JComboBox<Priority>(Priority.values());
    private final JComboBox<String> categoryCombo;
    private final JCheckBox dueCheck = new JCheckBox("设定截止日期");
    private final JComboBox<Integer> yearCombo = new JComboBox<Integer>();
    private final JComboBox<Integer> monthCombo = new JComboBox<Integer>();
    private final JComboBox<Integer> dayCombo = new JComboBox<Integer>();

    public TaskEditorDialog(java.awt.Window owner, TaskService service, Task editing) {
        super(owner, editing == null ? "新建任务" : "编辑任务", ModalityType.APPLICATION_MODAL);
        this.service = service;
        this.editing = editing;

        String[] categories = {"工作", "学习", "生活", "其他"};
        categoryCombo = new JComboBox<String>(categories);

        setSize(460, 470);
        setLocationRelativeTo(owner);
        setResizable(false);
        getContentPane().setBackground(Color.WHITE);
        getContentPane().setLayout(new BorderLayout());

        // ---------- 标题栏 ----------
        JLabel header = new JLabel(editing == null ? "✚ 新建任务" : "✎ 编辑任务");
        header.setFont(Theme.font(Font.BOLD, 18));
        header.setForeground(Theme.TEXT_MAIN);
        header.setBorder(BorderFactory.createEmptyBorder(18, 24, 6, 24));
        getContentPane().add(header, BorderLayout.NORTH);

        // ---------- 表单区 ----------
        JPanel form = new JPanel(new GridBagLayout());
        form.setBackground(Color.WHITE);
        form.setBorder(BorderFactory.createEmptyBorder(8, 24, 8, 24));
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0; gc.gridy = 0;
        gc.anchor = GridBagConstraints.WEST;
        gc.insets = new Insets(8, 0, 6, 0);

        form.add(label("标题 *"), gc);
        gc.gridy++;
        gc.weightx = 1.0;
        gc.fill = GridBagConstraints.HORIZONTAL;
        titleField.setFont(Theme.font(Font.PLAIN, 14));
        titleField.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Theme.LINE, 1, true),
                BorderFactory.createEmptyBorder(8, 10, 8, 10)));
        form.add(titleField, gc);

        gc.gridy++;
        gc.insets = new Insets(14, 0, 6, 0);
        form.add(label("备注"), gc);
        gc.gridy++;
        gc.insets = new Insets(0, 0, 6, 0);
        noteArea.setFont(Theme.font(Font.PLAIN, 13));
        noteArea.setLineWrap(true);
        noteArea.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Theme.LINE, 1, true),
                BorderFactory.createEmptyBorder(8, 10, 8, 10)));
        form.add(noteArea, gc);
        gc.gridy++;
        gc.insets = new Insets(14, 0, 6, 0);
        JPanel row1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        row1.setBackground(Color.WHITE);
        row1.add(label("优先级"));
        priorityCombo.setFont(Theme.font(Font.PLAIN, 13));
        priorityCombo.setRenderer(new PriorityRenderer());
        row1.add(priorityCombo);
        row1.add(javax.swing.Box.createHorizontalStrut(18));
        row1.add(label("分类"));
        categoryCombo.setFont(Theme.font(Font.PLAIN, 13));
        row1.add(categoryCombo);
        form.add(row1, gc);

        gc.gridy++;
        gc.insets = new Insets(14, 0, 6, 0);
        dueCheck.setFont(Theme.font(Font.PLAIN, 13));
        dueCheck.setOpaque(false);
        form.add(dueCheck, gc);

        gc.gridy++;
        gc.insets = new Insets(0, 0, 6, 0);
        JPanel dateRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        dateRow.setBackground(Color.WHITE);
        buildDateCombos();
        for (javax.swing.JComboBox<?> c : new javax.swing.JComboBox<?>[] {yearCombo, monthCombo, dayCombo}) {
            c.setFont(Theme.font(Font.PLAIN, 13));
            dateRow.add(c);
        }
        dateRow.add(label("（年 / 月 / 日）"));
        form.add(dateRow, gc);

        // 日期复选框联动：未勾选时禁用三个日期下拉框
        java.awt.event.ItemListener dateToggle = new java.awt.event.ItemListener() {
            @Override
            public void itemStateChanged(java.awt.event.ItemEvent e) {
                boolean on = dueCheck.isSelected();
                yearCombo.setEnabled(on);
                monthCombo.setEnabled(on);
                dayCombo.setEnabled(on);
            }
        };
        dueCheck.addItemListener(dateToggle);
        dueCheck.setSelected(true);   // 先触发一次让状态同步
        dateToggle.itemStateChanged(null);
        dueCheck.setSelected(editing == null || editing.getDueDate() != null);

        getContentPane().add(form, BorderLayout.CENTER);

        // ---------- 底部按钮区 ----------
        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 14));
        bottom.setBackground(Color.WHITE);
        JButton cancelBtn = new JButton("取 消");
        cancelBtn.setFont(Theme.font(Font.PLAIN, 13));
        cancelBtn.addActionListener(new java.awt.event.ActionListener() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                dispose();
            }
        });
        PillButton saveBtn = new PillButton("保 存");
        saveBtn.setPreferredSize(new Dimension(110, 36));
        saveBtn.onClick(new Runnable() {
            @Override
            public void run() {
                save();
            }
        });
        bottom.add(cancelBtn);
        bottom.add(saveBtn);
        getContentPane().add(bottom, BorderLayout.SOUTH);

        // ---------- 编辑模式：回填旧数据 ----------
        if (editing != null) {
            titleField.setText(editing.getTitle());
            noteArea.setText(editing.getNote());
            priorityCombo.setSelectedItem(editing.getPriority());
            categoryCombo.setSelectedItem(editing.getCategory());
            if (editing.getDueDate() != null) {
                yearCombo.setSelectedItem(Integer.valueOf(editing.getDueDate().getYear()));
                monthCombo.setSelectedItem(Integer.valueOf(editing.getDueDate().getMonthValue()));
                syncDays();
                dayCombo.setSelectedItem(Integer.valueOf(editing.getDueDate().getDayOfMonth()));
            }
        }
        getRootPane().setDefaultButton(null);
    }

    private JLabel label(String text) {
        JLabel l = new JLabel(text);
        l.setFont(Theme.font(Font.PLAIN, 13));
        l.setForeground(Theme.TEXT_SUB);
        return l;
    }

    /** 初始化年（当前年~当前年+5）、月（1-12）、日（1-31）三个下拉框。 */
    private void buildDateCombos() {
        int thisYear = LocalDate.now().getYear();
        for (int y = thisYear; y <= thisYear + 5; y++) {
            yearCombo.addItem(y);
        }
        for (int m = 1; m <= 12; m++) {
            monthCombo.addItem(m);
        }
        for (int d = 1; d <= 31; d++) {
            dayCombo.addItem(d);
        }
        yearCombo.setSelectedItem(thisYear);
        monthCombo.setSelectedItem(LocalDate.now().getMonthValue());
        dayCombo.setSelectedItem(LocalDate.now().getDayOfMonth());
        // 月/年变化时同步天数（例如 2 月最多 28/29 天），防止拼出非法日期
        java.awt.event.ItemListener resync = new java.awt.event.ItemListener() {
            @Override
            public void itemStateChanged(java.awt.event.ItemEvent e) {
                syncDays();
            }
        };
        yearCombo.addItemListener(resync);
        monthCombo.addItemListener(resync);
    }

    /** 根据所选年月重新生成「日」下拉框的可选项，并尽量保持原选择。 */
    private void syncDays() {
        Integer year = (Integer) yearCombo.getSelectedItem();
        Integer month = (Integer) monthCombo.getSelectedItem();
        if (year == null || month == null) {
            return;
        }
        int maxDay = LocalDate.of(year, month, 1).lengthOfMonth();
        Integer old = (Integer) dayCombo.getSelectedItem();
        dayCombo.removeAllItems();
        for (int d = 1; d <= maxDay; d++) {
            dayCombo.addItem(d);
        }
        if (old != null && old <= maxDay) {
            dayCombo.setSelectedItem(old);
        }
    }

    /** 收集表单数据并保存；业务异常弹窗提示，不关闭对话框。 */
    private void save() {
        try {
            LocalDate due = dueCheck.isSelected()
                    ? LocalDate.of((Integer) yearCombo.getSelectedItem(),
                                  (Integer) monthCombo.getSelectedItem(),
                                  (Integer) dayCombo.getSelectedItem())
                    : null;
            Priority p = (Priority) priorityCombo.getSelectedItem();
            String category = (String) categoryCombo.getSelectedItem();
            if (editing == null) {
                service.addTask(titleField.getText(), noteArea.getText(), p, category, due);
            } else {
                service.updateTask(new Task(editing.getId(), titleField.getText(),
                        noteArea.getText(), p, category, due,
                        editing.isCompleted(), editing.getCreatedAt()));
            }
            dispose();   // 保存成功才关闭对话框
        } catch (TaskException ex) {
            // 业务异常（标题为空等）：友好提示，对话框保持打开
            JOptionPane.showMessageDialog(this, ex.getMessage(),
                    "保存失败", JOptionPane.WARNING_MESSAGE);
        }
    }

    /** 优先级下拉框渲染器：给每个选项画上对应颜色的圆点。 */
    private static class PriorityRenderer extends DefaultListCellRenderer {
        private static final long serialVersionUID = 1L;

        @Override
        public Component getListCellRendererComponent(javax.swing.JList<?> list,
                Object value, int index, boolean isSelected, boolean cellHasFocus) {
            Component c = super.getListCellRendererComponent(list, value, index,
                    isSelected, cellHasFocus);
            if (value instanceof Priority) {
                Priority p = (Priority) value;
                setText("● " + p.getLabel() + "优先级");
                setForeground(isSelected ? Color.WHITE : p.getColor());
            }
            return c;
        }
    }
}
