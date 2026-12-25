package todolist.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;

import todolist.exception.TaskException;
import todolist.model.Priority;
import todolist.model.Recurrence;
import todolist.model.RecurrenceRule;
import todolist.model.Subtask;
import todolist.model.Task;
import todolist.model.TaskDetails;
import todolist.service.TaskService;

/**
 * 新建/编辑任务对话框，覆盖 v3 全部可编辑内容：截止时刻、标签、
 * 高级重复规则、提前提醒、预计耗时与子任务（每行一个，[x] 表示已完成）。
 */
public class TaskEditorDialog extends JDialog {

    private static final long serialVersionUID = 1L;
    private static final String[] CATEGORIES = {"工作", "学习", "生活", "其他"};
    private static final Pattern TIME_PATTERN = Pattern.compile("^(\\d{1,2}):(\\d{2})$");
    private static final DateTimeFormatter SHORT_TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final TaskService service;
    private final Task editing;

    private final JTextField titleField = new JTextField();
    private final JTextArea noteArea = new JTextArea(2, 20);
    private final JComboBox<Priority> priorityCombo = new JComboBox<Priority>(Priority.values());
    private final JComboBox<String> categoryCombo = new JComboBox<String>(CATEGORIES);
    private final JCheckBox dueCheck = new JCheckBox("设定截止日期");
    private final JComboBox<Integer> yearCombo = new JComboBox<Integer>();
    private final JComboBox<Integer> monthCombo = new JComboBox<Integer>();
    private final JComboBox<Integer> dayCombo = new JComboBox<Integer>();
    private final JTextField dueTimeField = new JTextField("23:59", 5);
    private final JTextField tagsField = new JTextField();
    private final JComboBox<Recurrence> recurrenceCombo =
            new JComboBox<Recurrence>(Recurrence.values());
    private final JTextField recurrenceIntervalField = new JTextField("1", 3);
    private final JCheckBox[] recurrenceWeekdayChecks = new JCheckBox[7];
    private final JLabel recurrenceUnitLabel = new JLabel("天");
    private final JTextField recurrenceUntilField = new JTextField();
    private final JTextField remindBeforeField = new JTextField();
    private final JTextField estimateField = new JTextField();
    private final JTextArea subtaskArea = new JTextArea(4, 20);

    public TaskEditorDialog(java.awt.Window owner, TaskService service, Task editing) {
        super(owner, editing == null ? "新建任务" : "编辑任务", ModalityType.APPLICATION_MODAL);
        this.service = service;
        this.editing = editing;

        initRecurrenceWeekdayChecks();
        setSize(620, 740);
        setLocationRelativeTo(owner);
        setResizable(false);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        getContentPane().setBackground(Theme.CARD);
        getContentPane().setLayout(new BorderLayout());
        getContentPane().add(buildHeader(), BorderLayout.NORTH);
        getContentPane().add(buildForm(), BorderLayout.CENTER);
        getContentPane().add(buildButtons(), BorderLayout.SOUTH);
        populateForm();
        getRootPane().setDefaultButton(null);
    }

    private JLabel buildHeader() {
        JLabel header = new JLabel(editing == null ? "✚ 新建任务" : "✎ 编辑任务");
        header.setFont(Theme.font(Font.BOLD, 18));
        header.setForeground(Theme.TEXT_MAIN);
        header.setBorder(BorderFactory.createEmptyBorder(16, 24, 6, 24));
        return header;
    }

    private JPanel buildForm() {
        JPanel form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.setBackground(Theme.CARD);
        form.setBorder(BorderFactory.createEmptyBorder(6, 24, 6, 24));

        addField(form, "标题 *", styleField(titleField, 34));
        addField(form, "备注", scrollFor(noteArea, 62));
        addField(form, "子任务（每行一项，已完成以 [x] 开头）", scrollFor(subtaskArea, 88));

        JPanel detailsRow = row();
        detailsRow.add(label("优先级"));
        styleCombo(priorityCombo);
        priorityCombo.setRenderer(new PriorityRenderer());
        detailsRow.add(priorityCombo);
        detailsRow.add(Box.createHorizontalStrut(16));
        detailsRow.add(label("分类"));
        styleCombo(categoryCombo);
        detailsRow.add(categoryCombo);
        addFullRow(form, detailsRow);

        JPanel dueRow = row();
        dueCheck.setFont(Theme.font(Font.PLAIN, 13));
        dueCheck.setOpaque(false);
        dueCheck.setForeground(Theme.TEXT_MAIN);
        dueRow.add(dueCheck);
        busyCombo(yearCombo);
        busyCombo(monthCombo);
        busyCombo(dayCombo);
        dueRow.add(yearCombo);
        dueRow.add(monthCombo);
        dueRow.add(dayCombo);
        dueRow.add(label("时间"));
        styleField(dueTimeField, 28);
        dueTimeField.setPreferredSize(new Dimension(60, 28));
        dueRow.add(dueTimeField);
        dueRow.add(label("HH:mm"));
        addFullRow(form, dueRow);

        addField(form, "标签（空格或逗号分隔）", styleField(tagsField, 34));

        JPanel advancedRow = row();
        advancedRow.add(label("重复"));
        styleCombo(recurrenceCombo);
        advancedRow.add(recurrenceCombo);
        advancedRow.add(Box.createHorizontalStrut(16));
        advancedRow.add(label("预计耗时"));
        styleField(estimateField, 30);
        estimateField.setPreferredSize(new Dimension(56, 30));
        advancedRow.add(estimateField);
        advancedRow.add(label("分钟"));
        addFullRow(form, advancedRow);

        JPanel recurrenceRow = row();
        recurrenceRow.add(label("重复间隔"));
        styleField(recurrenceIntervalField, 30);
        recurrenceIntervalField.setPreferredSize(new Dimension(46, 30));
        recurrenceRow.add(recurrenceIntervalField);
        recurrenceUnitLabel.setFont(Theme.font(Font.PLAIN, 13));
        recurrenceUnitLabel.setForeground(Theme.TEXT_SUB);
        recurrenceRow.add(recurrenceUnitLabel);
        recurrenceRow.add(Box.createHorizontalStrut(10));
        JLabel weekdayLabel = label("每周选");
        weekdayLabel.setToolTipText("每周重复时可选多个星期；不勾选则沿用当前截止日的星期");
        recurrenceRow.add(weekdayLabel);
        for (JCheckBox check : recurrenceWeekdayChecks) {
            recurrenceRow.add(check);
        }
        addFullRow(form, recurrenceRow);

        JPanel recurrenceEndRow = row();
        recurrenceEndRow.add(label("重复截止"));
        styleField(recurrenceUntilField, 30);
        recurrenceUntilField.setPreferredSize(new Dimension(102, 30));
        recurrenceUntilField.setToolTipText("重复的最后一个日期，可留空；当天仍可生成后继");
        recurrenceEndRow.add(recurrenceUntilField);
        recurrenceEndRow.add(label("yyyy-MM-dd，可空"));
        recurrenceEndRow.add(Box.createHorizontalStrut(10));
        recurrenceEndRow.add(label("提前提醒"));
        styleField(remindBeforeField, 30);
        remindBeforeField.setPreferredSize(new Dimension(48, 30));
        remindBeforeField.setToolTipText("截止前多少分钟提醒，0-10080；0 表示到期时提醒");
        recurrenceEndRow.add(remindBeforeField);
        recurrenceEndRow.add(label("分钟（0=到期时）"));
        addFullRow(form, recurrenceEndRow);

        JPanel hint = row();
        JLabel hintLabel = new JLabel("一句话示例：明天下午3点 复习高数 #学习 高优先级");
        hintLabel.setFont(Theme.font(Font.PLAIN, 12));
        hintLabel.setForeground(Theme.TEXT_SUB);
        hint.add(hintLabel);
        addFullRow(form, hint);
        return form;
    }

    private JPanel buildButtons() {
        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 12));
        bottom.setBackground(Theme.CARD);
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
        return bottom;
    }

    private void initRecurrenceWeekdayChecks() {
        for (int i = 0; i < recurrenceWeekdayChecks.length; i++) {
            String label = RecurrenceRule.weekdayLabel(i + 1);
            JCheckBox check = new JCheckBox(label.substring(1));
            check.setFont(Theme.font(Font.PLAIN, 12));
            check.setOpaque(false);
            check.setForeground(Theme.TEXT_MAIN);
            check.setToolTipText(label);
            check.getAccessibleContext().setAccessibleName(label);
            recurrenceWeekdayChecks[i] = check;
        }
        recurrenceIntervalField.setToolTipText("重复间隔 1-365，默认 1");
    }

    private void populateForm() {
        LocalDate baseDate = LocalDate.now();
        int currentYear = baseDate.getYear();
        int minYear = baseDate.getYear();
        if (editing != null && editing.getDueAt() != null) {
            baseDate = editing.getDueAt().toLocalDate();
            minYear = Math.min(minYear, baseDate.getYear());
        }
        for (int y = minYear; y <= Math.max(currentYear + 5, baseDate.getYear()); y++) {
            yearCombo.addItem(Integer.valueOf(y));
        }
        for (int m = 1; m <= 12; m++) {
            monthCombo.addItem(Integer.valueOf(m));
        }
        for (int d = 1; d <= 31; d++) {
            dayCombo.addItem(Integer.valueOf(d));
        }
        yearCombo.setSelectedItem(Integer.valueOf(baseDate.getYear()));
        monthCombo.setSelectedItem(Integer.valueOf(baseDate.getMonthValue()));
        syncDays();
        dayCombo.setSelectedItem(Integer.valueOf(baseDate.getDayOfMonth()));

        if (editing != null) {
            titleField.setText(editing.getTitle());
            noteArea.setText(editing.getNote());
            priorityCombo.setSelectedItem(editing.getPriority());
            categoryCombo.setSelectedItem(editing.getCategory());
            tagsField.setText(join(editing.getTags(), " "));
            recurrenceCombo.setSelectedItem(editing.getRecurrence());
            recurrenceIntervalField.setText(
                    String.valueOf(editing.getRecurrenceInterval()));
            for (int i = 0; i < recurrenceWeekdayChecks.length; i++) {
                recurrenceWeekdayChecks[i].setSelected(
                        editing.getRecurrenceWeekdays().contains(Integer.valueOf(i + 1)));
            }
            if (editing.getRecurrenceUntil() != null) {
                recurrenceUntilField.setText(editing.getRecurrenceUntil().toString());
            }
            if (editing.getRemindBeforeMinutes() > 0) {
                remindBeforeField.setText(
                        String.valueOf(editing.getRemindBeforeMinutes()));
            }
            if (editing.getDueAt() != null) {
                dueTimeField.setText(editing.getDueAt().toLocalTime().format(SHORT_TIME));
            }
            if (editing.getEstimatedMinutes() > 0) {
                estimateField.setText(String.valueOf(editing.getEstimatedMinutes()));
            }
            subtaskArea.setText(formatSubtaskLines(editing.getSubtasks()));
            subtaskArea.setCaretPosition(0);
        }
        dueCheck.setSelected(editing == null || editing.getDueAt() != null);
        syncDueEnabled();
        syncRecurrenceControls();

        yearCombo.addItemListener(new java.awt.event.ItemListener() {
            @Override
            public void itemStateChanged(java.awt.event.ItemEvent e) {
                syncDays();
            }
        });
        monthCombo.addItemListener(new java.awt.event.ItemListener() {
            @Override
            public void itemStateChanged(java.awt.event.ItemEvent e) {
                syncDays();
            }
        });
        dueCheck.addItemListener(new java.awt.event.ItemListener() {
            @Override
            public void itemStateChanged(java.awt.event.ItemEvent e) {
                syncDueEnabled();
            }
        });
        recurrenceCombo.addItemListener(new java.awt.event.ItemListener() {
            @Override
            public void itemStateChanged(java.awt.event.ItemEvent e) {
                syncRecurrenceControls();
            }
        });
    }

    private void syncDays() {
        Integer year = (Integer) yearCombo.getSelectedItem();
        Integer month = (Integer) monthCombo.getSelectedItem();
        if (year == null || month == null) {
            return;
        }
        int maxDay = YearMonth.of(year.intValue(), month.intValue()).lengthOfMonth();
        Integer old = (Integer) dayCombo.getSelectedItem();
        dayCombo.removeAllItems();
        for (int d = 1; d <= maxDay; d++) {
            dayCombo.addItem(Integer.valueOf(d));
        }
        if (old != null) {
            dayCombo.setSelectedItem(Integer.valueOf(Math.min(old.intValue(), maxDay)));
        }
    }

    private void syncDueEnabled() {
        boolean on = dueCheck.isSelected();
        yearCombo.setEnabled(on);
        monthCombo.setEnabled(on);
        dayCombo.setEnabled(on);
        dueTimeField.setEnabled(on);
        syncRecurrenceControls();
    }

    private void syncRecurrenceControls() {
        Recurrence recurrence = (Recurrence) recurrenceCombo.getSelectedItem();
        boolean repeating = recurrence != null && recurrence != Recurrence.NONE;
        boolean weekly = recurrence == Recurrence.WEEKLY;
        recurrenceIntervalField.setEnabled(repeating);
        recurrenceUntilField.setEnabled(repeating);
        recurrenceUnitLabel.setText(recurrenceUnit(recurrence));
        for (JCheckBox check : recurrenceWeekdayChecks) {
            check.setEnabled(weekly);
        }
        remindBeforeField.setEnabled(dueCheck.isSelected());
    }

    private static String recurrenceUnit(Recurrence recurrence) {
        if (recurrence == null) {
            return "—";
        }
        switch (recurrence) {
            case DAILY:
                return "天";
            case WEEKLY:
                return "周";
            case MONTHLY:
                return "个月";
            case YEARLY:
                return "年";
            default:
                return "—";
        }
    }

    private void addField(JPanel form, String label, JComponent component) {
        JLabel l = label(label);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        l.setBorder(BorderFactory.createEmptyBorder(5, 0, 2, 0));
        form.add(l);
        component.setAlignmentX(Component.LEFT_ALIGNMENT);
        addFullRow(form, component);
    }

    private void addFullRow(JPanel form, JComponent component) {
        form.add(component);
        form.add(Box.createVerticalStrut(4));
    }

    private JTextField styleField(JTextField field, int height) {
        field.setFont(Theme.font(Font.PLAIN, 14));
        field.setBackground(Theme.FIELD_BG);
        field.setForeground(Theme.TEXT_MAIN);
        field.setCaretColor(Theme.TEXT_MAIN);
        field.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Theme.LINE, 1, true),
                BorderFactory.createEmptyBorder(5, 8, 5, 8)));
        field.setMaximumSize(new Dimension(Integer.MAX_VALUE, height));
        field.setPreferredSize(new Dimension(200, height));
        return field;
    }

    private JScrollPane scrollFor(JTextArea area, int height) {
        area.setFont(Theme.font(Font.PLAIN, 13));
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setBackground(Theme.FIELD_BG);
        area.setForeground(Theme.TEXT_MAIN);
        area.setCaretColor(Theme.TEXT_MAIN);
        area.setBorder(BorderFactory.createEmptyBorder(5, 8, 5, 8));
        JScrollPane scroll = new JScrollPane(area);
        scroll.setBorder(BorderFactory.createLineBorder(Theme.LINE, 1, true));
        scroll.getViewport().setBackground(Theme.FIELD_BG);
        scroll.setMaximumSize(new Dimension(Integer.MAX_VALUE, height));
        scroll.setPreferredSize(new Dimension(200, height));
        return scroll;
    }

    private void styleCombo(JComboBox<?> combo) {
        combo.setFont(Theme.font(Font.PLAIN, 13));
        combo.setBackground(Theme.FIELD_BG);
        combo.setForeground(Theme.TEXT_MAIN);
    }

    private void busyCombo(JComboBox<Integer> combo) {
        combo.setFont(Theme.font(Font.PLAIN, 13));
        combo.setBackground(Theme.FIELD_BG);
        combo.setForeground(Theme.TEXT_MAIN);
        combo.setPreferredSize(new Dimension(62, 28));
    }

    private JPanel row() {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        row.setBackground(Theme.CARD);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        return row;
    }

    private JLabel label(String text) {
        JLabel label = new JLabel(text);
        label.setFont(Theme.font(Font.PLAIN, 13));
        label.setForeground(Theme.TEXT_SUB);
        return label;
    }

    private void save() {
        try {
            LocalDateTime dueAt = null;
            if (dueCheck.isSelected()) {
                LocalDate date = LocalDate.of(((Integer) yearCombo.getSelectedItem()).intValue(),
                        ((Integer) monthCombo.getSelectedItem()).intValue(),
                        ((Integer) dayCombo.getSelectedItem()).intValue());
                dueAt = LocalDateTime.of(date, parseDueTime(dueTimeField.getText()));
            }
            Priority priority = (Priority) priorityCombo.getSelectedItem();
            String category = (String) categoryCombo.getSelectedItem();
            List<String> tags = splitTags(tagsField.getText());
            List<Subtask> subtasks = parseSubtaskLines(subtaskArea.getText());
            int estimate = parseEstimateMinutes(estimateField.getText());
            Recurrence recurrence = (Recurrence) recurrenceCombo.getSelectedItem();
            RecurrenceRule rule = RecurrenceRule.simple(recurrence);
            if (recurrence != Recurrence.NONE) {
                int interval = parseRecurrenceInterval(recurrenceIntervalField.getText());
                List<Integer> weekdays = new ArrayList<Integer>();
                if (recurrence == Recurrence.WEEKLY) {
                    for (int i = 0; i < recurrenceWeekdayChecks.length; i++) {
                        if (recurrenceWeekdayChecks[i].isSelected()) {
                            weekdays.add(Integer.valueOf(i + 1));
                        }
                    }
                }
                LocalDate until = parseRecurrenceUntil(recurrenceUntilField.getText());
                rule = RecurrenceRule.of(recurrence, interval, weekdays, until);
            }
            int remindBefore = parseRemindBeforeMinutes(remindBeforeField.getText());
            TaskDetails details = new TaskDetails(titleField.getText(), noteArea.getText(),
                    priority, category, dueAt, subtasks, tags, rule, estimate, remindBefore);
            if (editing == null) {
                service.addTask(details);
            } else {
                service.editTask(editing.getId(), details);
            }
            dispose();
        } catch (TaskException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "保存失败",
                    JOptionPane.WARNING_MESSAGE);
        } catch (IllegalArgumentException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "保存失败",
                    JOptionPane.WARNING_MESSAGE);
        }
    }

    static LocalTime parseDueTime(String text) {
        if (text == null || text.trim().isEmpty()) {
            return LocalTime.of(23, 59);
        }
        Matcher matcher = TIME_PATTERN.matcher(text.trim());
        if (!matcher.matches()) {
            throw new IllegalArgumentException("时间格式应为 HH:mm，例如 15:30。");
        }
        int hour = Integer.parseInt(matcher.group(1));
        int minute = Integer.parseInt(matcher.group(2));
        if (hour > 23 || minute > 59) {
            throw new IllegalArgumentException("时间必须在 00:00 到 23:59 之间。");
        }
        return LocalTime.of(hour, minute);
    }

    static List<Subtask> parseSubtaskLines(String text) {
        List<Subtask> result = new ArrayList<Subtask>();
        if (text == null) {
            return result;
        }
        String[] lines = text.split("\\r?\\n");
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty()) {
                continue;
            }
            boolean done = false;
            if (line.toLowerCase(Locale.ROOT).startsWith("[x]")) {
                done = true;
                line = line.substring(3).trim();
            } else if (line.startsWith("[ ]")) {
                line = line.substring(3).trim();
            }
            if (!line.isEmpty()) {
                result.add(new Subtask(line, done));
            }
        }
        return result;
    }

    static String formatSubtaskLines(List<Subtask> subtasks) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < subtasks.size(); i++) {
            Subtask subtask = subtasks.get(i);
            if (i > 0) {
                sb.append('\n');
            }
            if (subtask.isCompleted()) {
                sb.append("[x] ");
            }
            sb.append(subtask.getTitle());
        }
        return sb.toString();
    }

    static int parseEstimateMinutes(String text) {
        if (text == null || text.trim().isEmpty()) {
            return 0;
        }
        int value;
        try {
            value = Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("预计耗时必须填写整数分钟，可留空。");
        }
        if (value < 0 || value > 1440) {
            throw new IllegalArgumentException("预计耗时必须在 0 到 1440 分钟之间。");
        }
        return value;
    }

    static int parseRecurrenceInterval(String text) {
        if (text == null || text.trim().isEmpty()) {
            return 1;
        }
        int value;
        try {
            value = Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("重复间隔必须填写整数，范围 1 到 365。");
        }
        if (value < 1 || value > 365) {
            throw new IllegalArgumentException("重复间隔必须在 1 到 365 之间。");
        }
        return value;
    }

    static LocalDate parseRecurrenceUntil(String text) {
        if (text == null || text.trim().isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(text.trim());
        } catch (RuntimeException e) {
            throw new IllegalArgumentException(
                    "重复截止日期格式应为 yyyy-MM-dd，例如 2026-12-31，可留空。");
        }
    }

    static int parseRemindBeforeMinutes(String text) {
        if (text == null || text.trim().isEmpty()) {
            return 0;
        }
        int value;
        try {
            value = Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("提前提醒必须填写整数分钟，可留空。");
        }
        if (value < 0 || value > 10080) {
            throw new IllegalArgumentException("提前提醒必须在 0 到 10080 分钟之间。");
        }
        return value;
    }

    private static List<String> splitTags(String text) {
        List<String> result = new ArrayList<String>();
        if (text == null) {
            return result;
        }
        for (String token : text.split("[\\s,，]+")) {
            if (!token.trim().isEmpty()) {
                result.add(token.trim());
            }
        }
        return result;
    }

    private static String join(List<String> items, String separator) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) {
                sb.append(separator);
            }
            sb.append(items.get(i));
        }
        return sb.toString();
    }

    // ==================== 自动化辅助方法 ====================

    public JTextField getTitleFieldForAutomation() {
        return titleField;
    }

    public void selectPriorityForAutomation(Priority priority) {
        if (priority != null) {
            priorityCombo.setSelectedItem(priority);
        }
    }

    /** 截图/演示辅助：填入一个高级重复 + 提前提醒样例。 */
    public void showAdvancedRecurrenceForScreenshot(String title, Recurrence recurrence,
                                                     int interval, List<Integer> weekdays,
                                                     String until, int remindBeforeMinutes) {
        titleField.setText(title);
        recurrenceCombo.setSelectedItem(recurrence);
        recurrenceIntervalField.setText(String.valueOf(interval));
        for (int i = 0; i < recurrenceWeekdayChecks.length; i++) {
            recurrenceWeekdayChecks[i].setSelected(weekdays != null
                    && weekdays.contains(Integer.valueOf(i + 1)));
        }
        recurrenceUntilField.setText(until == null ? "" : until);
        remindBeforeField.setText(String.valueOf(remindBeforeMinutes));
        syncRecurrenceControls();
    }

    private static class PriorityRenderer extends DefaultListCellRenderer {
        private static final long serialVersionUID = 1L;

        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                      boolean isSelected, boolean cellHasFocus) {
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
