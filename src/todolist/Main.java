package todolist;

import java.awt.Toolkit;
import java.nio.file.Paths;
import java.util.prefs.Preferences;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import todolist.exception.TaskStorageException;
import todolist.service.TaskService;
import todolist.storage.InMemoryTaskRepository;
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
                new MainFrame(service).setVisible(true);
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
        try {
            JsonTaskRepository repo = new JsonTaskRepository(
                    Paths.get(System.getProperty("user.home"), ".easytodo", "tasks.json"));
            return new TaskService(repo);
        } catch (TaskStorageException e) {
            javax.swing.JOptionPane.showMessageDialog(null,
                    "数据文件加载失败，本次将以内存模式运行：修改不会写入磁盘，"
                            + "重启后会丢失。原数据文件没有被覆盖。\n原因：" + e.getMessage(),
                    "存储警告", javax.swing.JOptionPane.WARNING_MESSAGE);
            try {
                return new TaskService(new InMemoryTaskRepository());
            } catch (TaskStorageException impossible) {
                // 内存仓库不会抛出该异常，这里仅为编译通过
                throw new IllegalStateException(impossible);
            }
        }
    }
}
