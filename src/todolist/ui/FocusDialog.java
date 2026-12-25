package todolist.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.Timer;

import java.time.LocalDateTime;

import todolist.model.FocusSession;
import todolist.model.Task;
import todolist.service.TaskService;
import todolist.storage.FocusHistoryStore;
import todolist.smart.FocusTimer;

/**
 * 专注计时弹窗：不阻塞主窗口，关闭即取消本次计时。
 */
public class FocusDialog extends JDialog {

    private static final long serialVersionUID = 1L;
    private static final int[] MINUTES = {5, 10, 15, 25, 30, 45, 60, 90};

    private final TaskService service;
    private final FocusHistoryStore historyStore;
    private final List<Task> focusTasks = new ArrayList<Task>();
    private final FocusTimer timer = new FocusTimer();
    private final JLabel timeLabel = new JLabel("25:00", JLabel.CENTER);
    private final JLabel stateLabel = new JLabel("准备开始", JLabel.CENTER);
    private final JComboBox<Integer> minutesCombo = new JComboBox<Integer>();
    private final JComboBox<String> taskCombo = new JComboBox<String>();
    private final PillButton mainButton = new PillButton("开始专注");
    private final PillButton resetButton = new PillButton("重置", false);
    private final Timer ticker;
    private int activeTaskId;
    private String activeTaskTitle = "";
    private LocalDateTime activeStartedAt;
    private int activePlannedSeconds;

    public FocusDialog(Window owner, TaskService service) {
        this(owner, service, FocusHistoryStore.inMemory());
    }

    public FocusDialog(Window owner, TaskService service, FocusHistoryStore historyStore) {
        super(owner, "专注计时", java.awt.Dialog.ModalityType.MODELESS);
        this.service = service;
        this.historyStore = historyStore == null
                ? FocusHistoryStore.inMemory() : historyStore;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(390, 330);
        setLocationRelativeTo(owner);
        setResizable(false);
        getContentPane().setBackground(Theme.CARD);
        getContentPane().setLayout(new BorderLayout(0, 8));

        JLabel title = new JLabel("把这段时间，只交给一件事", JLabel.CENTER);
        title.setFont(Theme.font(Font.BOLD, 16));
        title.setForeground(Theme.TEXT_MAIN);
        title.setBorder(BorderFactory.createEmptyBorder(18, 16, 4, 16));
        getContentPane().add(title, BorderLayout.NORTH);

        JPanel center = new JPanel();
        center.setLayout(new BoxLayout(center, BoxLayout.Y_AXIS));
        center.setBackground(Theme.CARD);
        center.setBorder(BorderFactory.createEmptyBorder(4, 30, 4, 30));

        timeLabel.setFont(Theme.font(Font.BOLD, 54));
        timeLabel.setForeground(Theme.PRIMARY);
        timeLabel.setAlignmentX(CENTER_ALIGNMENT);
        center.add(timeLabel);
        stateLabel.setFont(Theme.font(Font.PLAIN, 13));
        stateLabel.setForeground(Theme.TEXT_SUB);
        stateLabel.setAlignmentX(CENTER_ALIGNMENT);
        center.add(stateLabel);
        center.add(Box.createVerticalStrut(14));

        JPanel taskRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 0));
        taskRow.setOpaque(false);
        taskRow.add(styleLabel("专注对象"));
        List<Task> candidates = new ArrayList<Task>();
        for (Task task : service.getAllTasks()) {
            if (!task.isCompleted()) {
                candidates.add(task);
            }
        }
        for (Task task : candidates) {
            focusTasks.add(task);
            taskCombo.addItem(task.getTitle());
        }
        taskCombo.addItem("自由专注");
        styleCombo(taskCombo);
        taskCombo.setPreferredSize(new Dimension(220, 28));
        taskRow.add(taskCombo);
        center.add(taskRow);
        center.add(Box.createVerticalStrut(8));

        JPanel minuteRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 0));
        minuteRow.setOpaque(false);
        minuteRow.add(styleLabel("时长"));
        for (int minutes : MINUTES) {
            minutesCombo.addItem(Integer.valueOf(minutes));
        }
        minutesCombo.setSelectedItem(Integer.valueOf(25));
        styleCombo(minutesCombo);
        minutesCombo.setPreferredSize(new Dimension(86, 28));
        minuteRow.add(minutesCombo);
        minuteRow.add(styleLabel("分钟"));
        center.add(minuteRow);
        getContentPane().add(center, BorderLayout.CENTER);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 10));
        buttons.setBackground(Theme.CARD);
        buttons.setBorder(BorderFactory.createEmptyBorder(0, 0, 10, 0));
        mainButton.setPreferredSize(new Dimension(116, 36));
        mainButton.onClick(new Runnable() {
            @Override
            public void run() {
                toggleMainAction();
            }
        });
        resetButton.setPreferredSize(new Dimension(82, 36));
        resetButton.onClick(new Runnable() {
            @Override
            public void run() {
                timer.reset();
                updateDisplay(System.currentTimeMillis() / 1000L);
            }
        });
        buttons.add(mainButton);
        buttons.add(resetButton);
        getContentPane().add(buttons, BorderLayout.SOUTH);

        minutesCombo.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (timer.getState() == FocusTimer.State.IDLE) {
                    updateDisplay(System.currentTimeMillis() / 1000L);
                }
            }
        });
        ticker = new Timer(250, new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                updateDisplay(System.currentTimeMillis() / 1000L);
            }
        });
        ticker.start();
        updateDisplay(System.currentTimeMillis() / 1000L);
    }

    private void toggleMainAction() {
        long now = System.currentTimeMillis() / 1000L;
        FocusTimer.State state = timer.getState();
        if (state == FocusTimer.State.IDLE || state == FocusTimer.State.FINISHED) {
            int minutes = ((Integer) minutesCombo.getSelectedItem()).intValue();
            captureActiveTarget(minutes);
            timer.start(minutes * 60, now);
        } else if (state == FocusTimer.State.RUNNING) {
            timer.pause(now);
        } else if (state == FocusTimer.State.PAUSED) {
            timer.resume(now);
        }
        updateDisplay(now);
    }

    private void updateDisplay(long nowEpochSecond) {
        boolean justFinished = timer.tick(nowEpochSecond);
        long remaining = timer.remainingSeconds(nowEpochSecond);
        if (timer.getState() == FocusTimer.State.IDLE
                || timer.getState() == FocusTimer.State.FINISHED) {
            int selected = ((Integer) minutesCombo.getSelectedItem()).intValue();
            remaining = timer.getState() == FocusTimer.State.IDLE ? selected * 60L : 0;
        }
        long minutes = remaining / 60L;
        long seconds = remaining % 60L;
        timeLabel.setText(String.format("%02d:%02d", minutes, seconds));
        FocusTimer.State state = timer.getState();
        if (state == FocusTimer.State.IDLE) {
            stateLabel.setText("准备开始");
            mainButton.setText("开始专注");
        } else if (state == FocusTimer.State.RUNNING) {
            stateLabel.setText("专注中 · 暂时离开通知吧");
            mainButton.setText("暂停");
        } else if (state == FocusTimer.State.PAUSED) {
            stateLabel.setText("已暂停");
            mainButton.setText("继续");
        } else {
            stateLabel.setText("专注完成");
            mainButton.setText("再来一次");
        }
        boolean editable = state == FocusTimer.State.IDLE || state == FocusTimer.State.FINISHED;
        minutesCombo.setEnabled(editable);
        taskCombo.setEnabled(editable);
        if (justFinished) {
            recordCompletedSession();
            Toolkit.getDefaultToolkit().beep();
            JOptionPane.showMessageDialog(this,
                    "专注完成，休息一下吧。\n已记入专注历史："
                            + timer.getTotalSeconds() / 60 + " 分钟 · "
                            + activeTaskTitle,
                    "专注结束", JOptionPane.INFORMATION_MESSAGE);
        }
    }

    private void captureActiveTarget(int minutes) {
        int index = taskCombo.getSelectedIndex();
        if (index >= 0 && index < focusTasks.size()) {
            Task task = focusTasks.get(index);
            activeTaskId = task.getId();
            activeTaskTitle = task.getTitle();
        } else {
            activeTaskId = 0;
            activeTaskTitle = "自由专注";
        }
        activeStartedAt = LocalDateTime.now(service.getClock());
        activePlannedSeconds = minutes * 60;
    }

    private void recordCompletedSession() {
        int focusedSeconds = timer.getTotalSeconds();
        LocalDateTime completedAt = LocalDateTime.now(service.getClock());
        LocalDateTime startedAt = activeStartedAt == null
                ? completedAt.minusSeconds(focusedSeconds) : activeStartedAt;
        historyStore.append(new FocusSession(activeTaskId, activeTaskTitle,
                activePlannedSeconds, focusedSeconds, startedAt, completedAt));
    }

    @Override
    public void dispose() {
        if (ticker != null) {
            ticker.stop();
        }
        super.dispose();
    }

    private JLabel styleLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(Theme.font(Font.PLAIN, 13));
        label.setForeground(Theme.TEXT_SUB);
        return label;
    }

    private void styleCombo(JComboBox<?> combo) {
        combo.setFont(Theme.font(Font.PLAIN, 13));
        combo.setBackground(Theme.FIELD_BG);
        combo.setForeground(Theme.TEXT_MAIN);
    }
}
