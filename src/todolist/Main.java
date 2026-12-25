package todolist;

import java.awt.Toolkit;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.prefs.Preferences;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import todolist.exception.TaskStorageException;
import todolist.reminder.ReminderMonitor;
import todolist.reminder.ReminderStateStore;
import todolist.service.TaskService;
import todolist.storage.InMemoryTaskRepository;
import todolist.storage.BackupEntry;
import todolist.storage.BackupService;
import todolist.storage.FocusHistoryStore;
import todolist.storage.JsonTaskRepository;
import todolist.ui.MainFrame;
import todolist.ui.Theme;

/**
 * 程序入口。
 * <p>启动流程：初始化界面主题 -> 创建文件存储仓库 -> 创建业务服务 ->
 * 在事件调度线程（EDT）上显示主窗口。若数据文件加载失败，
 * 自动降级为内存存储，保证程序总是可以启动。</p>
 */
public class Main {

    public static void main(String[] args) {
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                try {
                    Theme.setDark(Preferences.userNodeForPackage(Theme.class)
                            .getBoolean("darkMode", false));
                } catch (Exception ignored) {
                    Theme.setDark(false);
                }
                initTheme();
                final TaskService service = createService();
                // 程序退出前等待后台保存线程把最后几次修改写入磁盘，防止丢失
                Runtime.getRuntime().addShutdownHook(new Thread(new Runnable() {
                    @Override
                    public void run() {
                        service.shutdown();
                    }
                }));
                new MainFrame(service, createReminderMonitor(),
                        createFocusHistoryStore()).setVisible(true);
            }
        });
    }

    /** 设置跨平台界面属性：关闭粗体伪渲染、统一中文字体。 */
    private static void initTheme() {
        System.setProperty("awt.useSystemAAFontSettings", "on");
        System.setProperty("swing.aatext", "true");
        if (Toolkit.getDefaultToolkit().getDesktopProperty("awt.font.desktophints") != null) {
            UIManager.put("awt.font.desktophints",
                    Toolkit.getDefaultToolkit().getDesktopProperty("awt.font.desktophints"));
        }
        // 调用 Theme 的静态方法即可触发其静态初始化块
        // （字体解析与 UIManager 配置都在静态块里完成）
        Theme.font(java.awt.Font.PLAIN, 13);
    }

    /**
     * 创建业务服务：优先使用 JSON 文件持久化；失败时降级为内存存储，
     * 并通过错误对话框告知用户原因（异常处理 + 容错设计）。
     */
    private static TaskService createService() {
        Path dataFile = Paths.get(System.getProperty("user.home"),
                ".easytodo", "tasks.json");
        final JsonTaskRepository repository = new JsonTaskRepository(dataFile);
        try {
            return new TaskService(repository);
        } catch (TaskStorageException e) {
            TaskService recovered = recoverFromBackup(repository, e);
            if (recovered != null) {
                return recovered;
            }
            javax.swing.JOptionPane.showMessageDialog(null,
                    "数据文件加载失败，本次将以内存模式运行：修改不会写入磁盘，"
                            + "重启后会丢失。\n原因：" + e.getMessage(),
                    "存储警告", javax.swing.JOptionPane.WARNING_MESSAGE);
            try {
                return new TaskService(new InMemoryTaskRepository());
            } catch (TaskStorageException impossible) {
                // 内存仓库不会抛出该异常，这里仅为编译通过
                throw new IllegalStateException(impossible);
            }
        }
    }

    private static ReminderMonitor createReminderMonitor() {
        Path stateFile = Paths.get(System.getProperty("user.home"),
                ".easytodo", "reminder-state.json");
        return new ReminderMonitor(ReminderStateStore.open(stateFile));
    }

    private static FocusHistoryStore createFocusHistoryStore() {
        Path stateFile = Paths.get(System.getProperty("user.home"),
                ".easytodo", "focus-history.json");
        return FocusHistoryStore.open(stateFile);
    }

    /** 启动恢复与 Swing 弹窗之间的测试缝隙；界面上仍由默认实现展示确认/结果。 */
    interface RecoveryPrompt {
        boolean confirmRestore(BackupEntry backup, String originalError);

        void showRestored(int count);

        void showRestoreFailed(String message);

        void showLoadAfterRestoreFailed(String message);
    }

    private static final class SwingRecoveryPrompt implements RecoveryPrompt {
        @Override
        public boolean confirmRestore(BackupEntry backup, String originalError) {
            int answer = javax.swing.JOptionPane.showConfirmDialog(null,
                    "数据文件无法读取：\n" + originalError
                            + "\n\n发现可用的最近备份：\n" + backup.describe()
                            + "\n" + backup.getPath()
                            + "\n\n是否从该备份恢复？\n"
                            + "（恢复前会把当前文件另存为 pre-restore 快照。）",
                    "数据文件损坏", javax.swing.JOptionPane.YES_NO_OPTION,
                    javax.swing.JOptionPane.WARNING_MESSAGE);
            return answer == javax.swing.JOptionPane.YES_OPTION;
        }

        @Override
        public void showRestored(int count) {
            javax.swing.JOptionPane.showMessageDialog(null,
                    "已从备份恢复 " + count + " 项任务。", "恢复完成",
                    javax.swing.JOptionPane.INFORMATION_MESSAGE);
        }

        @Override
        public void showRestoreFailed(String message) {
            javax.swing.JOptionPane.showMessageDialog(null,
                    "从备份恢复失败：\n" + message
                            + "\n\n仍可进入不落盘的内存模式。",
                    "恢复失败", javax.swing.JOptionPane.WARNING_MESSAGE);
        }

        @Override
        public void showLoadAfterRestoreFailed(String message) {
            javax.swing.JOptionPane.showMessageDialog(null,
                    "备份内容已写入主数据文件，但随后重新载入仍然失败：\n"
                            + message
                            + "\n\n本次将使用不落盘的内存模式；刚恢复的数据文件不会被覆盖。",
                    "恢复后载入失败", javax.swing.JOptionPane.WARNING_MESSAGE);
        }
    }

    private static TaskService recoverFromBackup(JsonTaskRepository repository,
                                                  TaskStorageException original) {
        return recoverFromBackup(repository, original, new SwingRecoveryPrompt());
    }

    static TaskService recoverFromBackup(JsonTaskRepository repository,
                                          TaskStorageException original,
                                          RecoveryPrompt prompt) {
        BackupService backups = new BackupService(repository);
        BackupEntry latestValid;
        try {
            latestValid = backups.latestValidBackup();
        } catch (TaskStorageException listError) {
            return null;
        }
        if (latestValid == null) {
            return null;
        }
        if (!prompt.confirmRestore(latestValid, original.getMessage())) {
            return null;
        }
        try {
            int count = backups.restore(latestValid);
            try {
                TaskService restored = new TaskService(repository);
                prompt.showRestored(count);
                return restored;
            } catch (TaskStorageException afterRestore) {
                prompt.showLoadAfterRestoreFailed(afterRestore.getMessage());
                return newMemoryService();
            }
        } catch (TaskStorageException restoreError) {
            prompt.showRestoreFailed(restoreError.getMessage());
            return null;
        }
    }

    private static TaskService newMemoryService() {
        try {
            return new TaskService(new InMemoryTaskRepository());
        } catch (TaskStorageException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
