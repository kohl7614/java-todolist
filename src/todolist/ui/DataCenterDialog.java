package todolist.ui;

import java.awt.BorderLayout;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Window;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.filechooser.FileNameExtensionFilter;

import todolist.exception.TaskStorageException;
import todolist.service.TaskService;
import todolist.storage.BackupEntry;
import todolist.storage.BackupService;

/**
 * 数据与备份中心：列备份、立即备份、恢复、JSON 导入导出。
 * 所有危险操作都二次确认；恢复/导入后通过 TaskService 重载界面。
 */
public class DataCenterDialog extends JDialog {

    private static final long serialVersionUID = 1L;

    private final Window owner;
    private final TaskService service;
    private final BackupService backups;
    private final DefaultListModel<BackupEntry> model =
            new DefaultListModel<BackupEntry>();
    private final JList<BackupEntry> list = new JList<BackupEntry>(model);
    private final JLabel summary = new JLabel("正在读取备份...");

    public DataCenterDialog(Window owner, TaskService service, BackupService backups) {
        super(owner, "数据与备份", ModalityType.APPLICATION_MODAL);
        if (backups == null) {
            throw new IllegalArgumentException("backups 不能为空");
        }
        this.owner = owner;
        this.service = service;
        this.backups = backups;
        setSize(820, 570);
        setMinimumSize(new Dimension(700, 480));
        setLocationRelativeTo(owner);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        getContentPane().setBackground(Theme.BG);
        getContentPane().setLayout(new BorderLayout(0, 10));
        getContentPane().add(buildHeader(), BorderLayout.NORTH);
        getContentPane().add(buildList(), BorderLayout.CENTER);
        getContentPane().add(buildFooter(), BorderLayout.SOUTH);
        refresh();
    }

    private JPanel buildHeader() {
        JPanel header = new JPanel(new BorderLayout(0, 6));
        header.setBackground(Theme.CARD);
        header.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.LINE),
                BorderFactory.createEmptyBorder(18, 22, 12, 22)));
        JLabel title = new JLabel("数据与备份");
        title.setFont(Theme.font(Font.BOLD, 20));
        title.setForeground(Theme.TEXT_MAIN);
        header.add(title, BorderLayout.NORTH);

        JLabel paths = new JLabel("<html><b>数据文件</b>　" + escapeHtml(
                String.valueOf(backups.getDataFile()))
                + "<br><b>备份目录</b>　" + escapeHtml(String.valueOf(backups.getBackupDir()))
                + "</html>");
        paths.setFont(Theme.font(Font.PLAIN, 12));
        paths.setForeground(Theme.TEXT_SUB);
        paths.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
        header.add(paths, BorderLayout.CENTER);

        summary.setFont(Theme.font(Font.PLAIN, 12));
        summary.setForeground(Theme.TEXT_SUB);
        header.add(summary, BorderLayout.SOUTH);
        return header;
    }

    private JPanel buildList() {
        list.setSelectionMode(javax.swing.ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new BackupRenderer());
        list.setFixedCellHeight(54);
        list.setBackground(Theme.CARD);
        list.setForeground(Theme.TEXT_MAIN);
        list.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        JScrollPane scroll = new JScrollPane(list);
        scroll.setBorder(BorderFactory.createLineBorder(Theme.LINE, 1, true));
        scroll.getViewport().setBackground(Theme.CARD);
        JPanel wrap = new JPanel(new BorderLayout());
        wrap.setBackground(Theme.BG);
        wrap.setBorder(BorderFactory.createEmptyBorder(0, 22, 0, 22));
        wrap.add(scroll, BorderLayout.CENTER);
        return wrap;
    }

    private JPanel buildFooter() {
        JPanel footer = new JPanel(new BorderLayout(0, 6));
        footer.setBackground(Theme.BG);
        footer.setBorder(BorderFactory.createEmptyBorder(0, 22, 16, 22));
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.CENTER, 6, 0));
        buttons.setOpaque(false);
        buttons.add(button("立即备份", new Runnable() {
            @Override
            public void run() {
                createManualBackup();
            }
        }));
        buttons.add(button("恢复所选", new Runnable() {
            @Override
            public void run() {
                restoreSelected();
            }
        }));
        buttons.add(button("导入数据…", new Runnable() {
            @Override
            public void run() {
                importData();
            }
        }));
        buttons.add(button("导出数据…", new Runnable() {
            @Override
            public void run() {
                exportData();
            }
        }));
        buttons.add(button("打开备份目录", new Runnable() {
            @Override
            public void run() {
                openBackupDirectory();
            }
        }));
        buttons.add(button("刷新", new Runnable() {
            @Override
            public void run() {
                refresh();
            }
        }));
        buttons.add(button("关闭", new Runnable() {
            @Override
            public void run() {
                dispose();
            }
        }));
        footer.add(buttons, BorderLayout.CENTER);
        JLabel note = new JLabel("恢复或导入会替换全部当前任务，并先自动保存当前快照；恢复后撤销历史会清空。",
                JLabel.CENTER);
        note.setFont(Theme.font(Font.PLAIN, 12));
        note.setForeground(Theme.TEXT_SUB);
        footer.add(note, BorderLayout.SOUTH);
        return footer;
    }

    private JButton button(String text, final Runnable action) {
        final JButton button = new JButton(text);
        button.setFont(Theme.font(Font.PLAIN, 12));
        button.setForeground(Theme.TEXT_MAIN);
        button.setBackground(Theme.FIELD_BG);
        button.setFocusPainted(false);
        button.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
        button.addActionListener(new java.awt.event.ActionListener() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                action.run();
            }
        });
        return button;
    }

    private void refresh() {
        BackupEntry previouslySelected = list.getSelectedValue();
        String selectedPath = previouslySelected == null ? null
                : previouslySelected.getPath().toString();
        List<BackupEntry> entries;
        try {
            entries = backups.listBackups();
        } catch (TaskStorageException e) {
            model.clear();
            summary.setForeground(Theme.OVERDUE);
            summary.setText("读取备份目录失败：" + e.getMessage());
            return;
        }
        int valid = 0;
        int selectedIndex = -1;
        model.clear();
        for (int i = 0; i < entries.size(); i++) {
            BackupEntry entry = entries.get(i);
            model.addElement(entry);
            if (entry.isValid()) {
                valid++;
            }
            if (selectedPath != null && selectedPath.equals(entry.getPath().toString())) {
                selectedIndex = i;
            }
        }
        summary.setForeground(Theme.TEXT_SUB);
        summary.setText("共 " + entries.size() + " 个备份，其中 " + valid
                + " 个有效。恢复或导入前会自动保存当前快照。");
        if (!model.isEmpty()) {
            list.setSelectedIndex(selectedIndex >= 0 ? selectedIndex : 0);
        } else {
            list.clearSelection();
        }
    }

    private void createManualBackup() {
        try {
            service.flushPendingSaves();
            Path path = backups.createManualBackup();
            refresh();
            showInfo("已创建手动备份：\n" + path);
        } catch (TaskStorageException e) {
            refresh();
            showError(e);
        }
    }

    private void restoreSelected() {
        BackupEntry entry = list.getSelectedValue();
        if (entry == null) {
            showInfo("请先在列表中选择一个备份。");
            return;
        }
        if (!entry.isValid()) {
            JOptionPane.showMessageDialog(this,
                    "这个备份无效，不能恢复：\n" + entry.getError(),
                    "无效备份", JOptionPane.WARNING_MESSAGE);
            return;
        }
        int answer = JOptionPane.showConfirmDialog(this,
                "将用下面的备份替换当前全部任务：\n\n" + entry.describe()
                        + "\n文件：" + entry.getPath()
                        + "\n\n恢复前会自动保存当前快照，恢复后撤销历史会清空。继续吗？",
                "从备份恢复", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (answer != JOptionPane.YES_OPTION) {
            return;
        }
        try {
            int count = service.restoreFromBackup(entry);
            refresh();
            showInfo("已恢复 " + count + " 项任务。");
        } catch (TaskStorageException e) {
            refresh();
            showError(e);
        }
    }

    private void importData() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("选择要导入的 JSON 数据");
        chooser.setFileFilter(new FileNameExtensionFilter("JSON 数据 (*.json)", "json"));
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        final File source = chooser.getSelectedFile();
        int answer = JOptionPane.showConfirmDialog(this,
                "将用这个文件全量替换当前任务：\n" + source.getAbsolutePath()
                        + "\n\n导入前会自动保存当前快照，且不会修改原文件。继续吗？",
                "导入数据", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (answer != JOptionPane.YES_OPTION) {
            return;
        }
        try {
            int count = service.importFromFile(source.toPath());
            refresh();
            showInfo("已导入 " + count + " 项任务。");
        } catch (TaskStorageException e) {
            refresh();
            showError(e);
        }
    }

    private void exportData() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("导出当前数据");
        chooser.setFileFilter(new FileNameExtensionFilter("JSON 数据 (*.json)", "json"));
        chooser.setSelectedFile(new File(System.getProperty("user.home"),
                "easytodo-backup-" + LocalDate.now() + ".json"));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File destination = chooser.getSelectedFile();
        if (!destination.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".json")) {
            destination = new File(destination.getParentFile(),
                    destination.getName() + ".json");
        }
        if (destination.exists()) {
            int overwrite = JOptionPane.showConfirmDialog(this,
                    "文件已存在，要覆盖吗？\n" + destination.getAbsolutePath(),
                    "确认覆盖", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
            if (overwrite != JOptionPane.YES_OPTION) {
                return;
            }
        }
        try {
            service.flushPendingSaves();
            backups.exportData(destination.toPath());
            showInfo("已导出到：\n" + destination.getAbsolutePath());
        } catch (TaskStorageException e) {
            showError(e);
        }
    }

    private void openBackupDirectory() {
        Path dir = backups.getBackupDir();
        try {
            Files.createDirectories(dir);
            if (Desktop.isDesktopSupported()
                    && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                Desktop.getDesktop().open(dir.toFile());
            } else {
                showInfo("备份目录：\n" + dir);
            }
        } catch (Exception e) {
            showInfo("无法打开备份目录，请手动前往：\n" + dir);
        }
    }

    private void showInfo(String message) {
        JOptionPane.showMessageDialog(this, message, "数据与备份",
                JOptionPane.INFORMATION_MESSAGE);
    }

    private void showError(TaskStorageException e) {
        JOptionPane.showMessageDialog(this, e.getMessage(), "数据与备份失败",
                JOptionPane.WARNING_MESSAGE);
    }

    private static String escapeHtml(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private final class BackupRenderer extends DefaultListCellRenderer {
        private static final long serialVersionUID = 1L;

        @Override
        public java.awt.Component getListCellRendererComponent(JList<?> list, Object value,
                                                               int index, boolean isSelected,
                                                               boolean cellHasFocus) {
            JLabel label = (JLabel) super.getListCellRendererComponent(list, value, index,
                    isSelected, cellHasFocus);
            label.setBorder(BorderFactory.createEmptyBorder(5, 8, 5, 8));
            label.setOpaque(true);
            label.setBackground(isSelected ? Theme.tint(Theme.PRIMARY) : Theme.CARD);
            if (value instanceof BackupEntry) {
                BackupEntry entry = (BackupEntry) value;
                label.setForeground(entry.isValid() ? Theme.TEXT_MAIN : Theme.OVERDUE);
                label.setText("<html>" + escapeHtml(entry.describe())
                        + "<br><small>" + escapeHtml(entry.getFileName()) + "</small></html>");
                label.setToolTipText(entry.getPath().toString()
                        + (entry.isValid() ? "" : "\n" + entry.getError()));
            }
            return label;
        }
    }
}
