package todolist.tools;

import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;
import javax.swing.JDialog;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;

import todolist.model.Priority;
import todolist.model.Task;
import todolist.service.TaskService;
import todolist.storage.JsonTaskRepository;
import todolist.ui.MainFrame;
import todolist.ui.PillButton;
import todolist.ui.TaskCardPanel;
import todolist.ui.TaskEditorDialog;

/**
 * 演示录制工具：按「时间轴指令脚本」驱动真实运行的程序完成一整套演示动作，
 * 同时以 24fps 逐帧捕获主窗口画面输出为 JPEG 帧序列（交给 ffmpeg 合成 mp4）。
 * <p>所有点击都通过 dispatchEvent 派发真实的鼠标/键盘事件到组件上，
 * 程序的响应（对话框弹出、任务入列、勾选闪现、列表刷新）与人工操作完全一致，
 * 因此录制结果是一段真实运行的程序演示，而非幻灯片。</p>
 *
 * <p>指令脚本为 UTF-8 文本文件，每行一条：{@code 时间秒 指令 [参数]}，例如：
 * <pre>  1.0 HOVER 0
 *  6.5 CLICKADD
 *  7.8 DIALOCTYPE 准备期末考试复习
 * 10.9 DIALOGPRIORITY HIGH
 * 11.8 DIALOGSAVE
 * 14.0 NAV todo
 * 17.0 CHECK 0
 * ...</pre>
 * 可用指令：HOVER 序号｜CLICKADD｜DIALOCTYPE 文本｜DIALOGPRIORITY 优先级｜
 * DIALOGSAVE｜DIALOGCANCEL｜NAV all/todo/stats｜CHECK 序号｜SEARCH 关键词｜
 * SEARCHCLEAR｜RESTART。</p>
 *
 * 用法：java -cp bin todolist.tools.DemoRecorder 帧输出目录 指令脚本 数据JSON文件 总时长秒
 */
public class DemoRecorder {

    private static final int FPS = 24;

    private TaskService service;
    private MainFrame frame;
    private TaskEditorDialog dialog;      // 当前打开的编辑对话框
    private Path dataFile;                // 演示数据文件（RESTART 重新加载用）
    private PillButton addBtnRef;         // 「新建任务」按钮引用

    public static void main(String[] args) throws Exception {
        if (args.length < 4) {
            System.err.println("用法: DemoRecorder 帧输出目录 指令脚本 数据JSON文件 总时长秒");
            System.exit(2);
        }
        new DemoRecorder().run(args[0], Paths.get(args[1]), Paths.get(args[2]),
                Double.parseDouble(args[3]));
    }

    private void run(String framesDir, Path scheduleFile, Path dataFile,
                     double totalSeconds) throws Exception {
        File dir = new File(framesDir);
        dir.mkdirs();
        for (File f : dir.listFiles()) {
            f.delete();   // 清理旧帧
        }
        this.dataFile = dataFile;

        // ---------- 准备演示数据（真实 JSON 仓库，重启演示可恢复） ----------
        seedIfAbsent(dataFile);
        service = new TaskService(new JsonTaskRepository(dataFile));

        // ---------- 启动主窗口 ----------
        SwingUtilities.invokeAndWait(new Runnable() {
            public void run() {
                frame = new MainFrame(service);
                frame.setVisible(true);
            }
        });
        Thread.sleep(900);

        // ---------- 捕获线程：24fps 逐帧写出（记录每帧真实时间戳，供字幕精确对齐） ----------
        final File outDir = dir;
        final File timeLog = new File(outDir.getParentFile(), "frames.log");
        final java.io.PrintWriter timeWriter;
        try {
            timeWriter = new java.io.PrintWriter(
                    new java.io.BufferedWriter(new java.io.FileWriter(timeLog)));
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
        final double scale = 1.0;   // 1x 采样：捕获更快、丢帧更少、画面更流畅
        Thread capturer = new Thread(new Runnable() {
            public void run() {
                int index = 0;
                long frameInterval = 1000L / FPS;
                long captureStart = System.currentTimeMillis();
                java.awt.image.BufferedImage lastFrame = null;   // 窗口重建间隙冻结上一帧
                while (!Thread.currentThread().isInterrupted()) {
                    long t0 = System.currentTimeMillis();
                    try {
                        final BufferedImage[] box = new BufferedImage[1];
                        SwingUtilities.invokeAndWait(new Runnable() {
                            public void run() {
                                Component c = frame.getContentPane();
                                if (c == null || !frame.isDisplayable() || !frame.isVisible()) {
                                    return;   // 重启间隙：沿用上一帧
                                }
                                int w = (int) Math.round(c.getWidth() * scale);
                                int h = (int) Math.round(c.getHeight() * scale);
                                BufferedImage bi = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
                                Graphics2D g2 = bi.createGraphics();
                                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                                        RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                                        RenderingHints.VALUE_ANTIALIAS_ON);
                                g2.scale(scale, scale);
                                c.printAll(g2);
                                g2.dispose();
                                // 模态对话框是独立窗口，主窗口截图截不到它；
                                // 若对话框已打开，把它的画面按屏幕坐标合成到主窗口上，
                                // 观感与真实屏幕录制一致。
                                final TaskEditorDialog dlg = dialog;
                                if (dlg != null && dlg.isDisplayable() && dlg.isVisible()) {
                                    try {
                                        Component dc = dlg.getContentPane();
                                        java.awt.Point p1 = c.getLocationOnScreen();
                                        java.awt.Point p2 = dc.getLocationOnScreen();
                                        int dw = (int) Math.round(dc.getWidth() * scale);
                                        int dh = (int) Math.round(dc.getHeight() * scale);
                                        BufferedImage di = new BufferedImage(dw, dh,
                                                BufferedImage.TYPE_INT_RGB);
                                        Graphics2D dg = di.createGraphics();
                                        dg.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                                                RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                                        dg.scale(scale, scale);
                                        dc.printAll(dg);
                                        dg.dispose();
                                        Graphics2D g3 = bi.createGraphics();
                                        g3.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                                                RenderingHints.VALUE_ANTIALIAS_ON);
                                        int dx = (int) Math.round((p2.x - p1.x) * scale);
                                        int dy = (int) Math.round((p2.y - p1.y) * scale);
                                        g3.drawImage(di, dx, dy, null);
                                        g3.setColor(new java.awt.Color(0x9AA1B2));
                                        g3.drawRect(dx - 1, dy - 1, dw + 1, dh + 1);
                                        g3.dispose();
                                    } catch (java.awt.IllegalComponentStateException e) {
                                        // 对话框正在关闭：本帧跳过合成
                                    }
                                }
                                box[0] = bi;
                            }
                        });
                        if (box[0] != null) {
                            lastFrame = box[0];
                        }
                        if (lastFrame != null) {
                            index++;
                            File f = new File(outDir, String.format("frame_%05d.jpg", index));
                            ImageIO.write(lastFrame, "jpg", f);
                            timeWriter.printf("%d %.3f%n", index,
                                    (System.currentTimeMillis() - captureStart) / 1000.0);
                            timeWriter.flush();
                        }
                    } catch (Exception e) {
                        // EDT 忙导致超时：跳过本拍，避免帧号断档
                    }
                    long spent = System.currentTimeMillis() - t0;
                    try {
                        Thread.sleep(Math.max(frameInterval - spent, 5));
                    } catch (InterruptedException e) {
                        timeWriter.close();
                        return;
                    }
                }
            }
        }, "capture");
        capturer.setDaemon(true);
        capturer.start();

        // ---------- 指令调度线程：按时间轴在 EDT 上执行演示动作 ----------
        List<String> lines = Files.readAllLines(scheduleFile, StandardCharsets.UTF_8);
        List<double[]> times = new ArrayList<double[]>();
        List<String> cmds = new ArrayList<String>();
        for (String line : lines) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            String[] parts = line.split("\\s+", 2);
            times.add(new double[] { Double.parseDouble(parts[0]) });
            cmds.add(parts.length > 1 ? parts[1] : "");
        }
        long start = System.currentTimeMillis();
        // 看门狗：超过总时长 20 秒仍未结束则强制退出，避免录制进程卡死
        Thread watchdog = new Thread(new Runnable() {
            public void run() {
                try {
                    Thread.sleep((long) ((totalSeconds + 20) * 1000));
                    System.err.println("看门狗触发：录制超时，强制退出");
                    Runtime.getRuntime().halt(3);
                } catch (InterruptedException ignored) {
                }
            }
        }, "watchdog");
        watchdog.setDaemon(true);
        watchdog.start();
        for (int i = 0; i < cmds.size(); i++) {
            long due = start + (long) (times.get(i)[0] * 1000);
            long now = System.currentTimeMillis();
            if (due > now) {
                Thread.sleep(due - now);
            }
            execute(cmds.get(i));
        }
        // 等满总时长再结束捕获
        long end = start + (long) (totalSeconds * 1000);
        if (System.currentTimeMillis() < end) {
            Thread.sleep(end - System.currentTimeMillis());
        }
        capturer.interrupt();
        Thread.sleep(200);
        int count = new File(framesDir).listFiles().length;
        System.out.println("录制完成：共 " + count + " 帧（" + FPS + "fps，"
                + String.format("%.1f", count / (double) FPS) + " 秒）");
        System.exit(0);
    }

    // ==================== 指令实现 ====================

    private void execute(final String cmd) throws Exception {
        String[] p = cmd.split("\\s+");
        final String op = p[0];
        final String arg = p.length > 1 ? p[1] : "";
        switch (op) {
            case "HOVER":
                SwingUtilities.invokeAndWait(new Runnable() {
                    public void run() {
                        TaskCardPanel card = findNth(frame.getContentPane(), TaskCardPanel.class, Integer.parseInt(arg));
                        if (card != null) {
                            card.dispatchEvent(new MouseEvent(card, MouseEvent.MOUSE_ENTERED,
                                    System.currentTimeMillis(), 0, 40, 40, 0, false));
                            card.dispatchEvent(new MouseEvent(card, MouseEvent.MOUSE_MOVED,
                                    System.currentTimeMillis(), 0, 40, 40, 0, false));
                        }
                    }
                });
                break;
            case "CLICKADD":
                // 注意：模态对话框的 setVisible(true) 会阻塞调用它的线程，
                // 因此点击动作放在独立的守护线程上执行（与用户点击行为一致），
                // 调度线程等待对话框出现后继续后续指令。
                SwingUtilities.invokeAndWait(new Runnable() {
                    public void run() {
                        addBtnRef = findButton(frame, "＋ 新建任务");
                    }
                });
                if (addBtnRef != null) {
                    Thread shower = new Thread(new Runnable() {
                        public void run() {
                            click(addBtnRef);   // 对话框出现后该线程阻塞直至对话框关闭
                        }
                    }, "dialog-shower");
                    shower.setDaemon(true);
                    shower.start();
                }
                Thread.sleep(900);   // 等对话框完成创建
                SwingUtilities.invokeAndWait(new Runnable() {
                    public void run() {
                        dialog = findOpenDialog();
                        System.out.println("对话框已打开: " + (dialog != null));
                    }
                });
                break;
            case "DIALOCTYPE":
                typeIntoTitleField(arg);
                break;
            case "DIALOGPRIORITY":
                SwingUtilities.invokeAndWait(new Runnable() {
                    public void run() {
                        if (dialog != null) {
                            dialog.selectPriorityForAutomation(Priority.valueOf(arg));
                        }
                    }
                });
                break;
            case "DIALOGSAVE":
                SwingUtilities.invokeAndWait(new Runnable() {
                    public void run() {
                        PillButton btn = dialog != null ? findButton(dialog, "保 存") : null;
                        if (btn != null) {
                            click(btn);
                            dialog = null;
                        }
                    }
                });
                break;
            case "DIALOGCANCEL":
                SwingUtilities.invokeAndWait(new Runnable() {
                    public void run() {
                        PillButton btn = dialog != null ? findButton(dialog, "取 消") : null;
                        if (btn != null) {
                            click(btn);
                            dialog = null;
                        }
                    }
                });
                break;
            case "NAV":
                SwingUtilities.invokeAndWait(new Runnable() {
                    public void run() {
                        if ("all".equals(arg)) {
                            frame.switchToAllForScreenshot();
                        } else if ("todo".equals(arg)) {
                            frame.switchToTodoViewForScreenshot();
                        } else if ("stats".equals(arg)) {
                            frame.switchToStatsForScreenshot();
                        }
                    }
                });
                break;
            case "CHECK":
                SwingUtilities.invokeAndWait(new Runnable() {
                    public void run() {
                        TaskCardPanel card = findNth(frame.getContentPane(), TaskCardPanel.class, Integer.parseInt(arg));
                        if (card != null) {
                            // 派发按下事件：勾选框会先闪现反馈，再由其内部计时器切换状态
                            card.dispatchEvent(new MouseEvent(card, MouseEvent.MOUSE_PRESSED,
                                    System.currentTimeMillis(), InputEvent.BUTTON1_DOWN_MASK,
                                    33, 37, 1, false));
                        }
                    }
                });
                break;
            case "SEARCH":
                SwingUtilities.invokeAndWait(new Runnable() {
                    public void run() {
                        frame.searchForScreenshot(arg);
                    }
                });
                break;
            case "SEARCHCLEAR":
                SwingUtilities.invokeAndWait(new Runnable() {
                    public void run() {
                        frame.resetSearchForScreenshot();
                    }
                });
                break;
            case "RESTART":
                // 关闭窗口 -> 重新从 JSON 文件加载 -> 重建主窗口（演示持久化恢复）
                SwingUtilities.invokeAndWait(new Runnable() {
                    public void run() {
                        frame.setVisible(false);
                        frame.dispose();
                    }
                });
                Thread.sleep(1500);   // 间隔（合成时沿用上一帧，观感为短暂停顿）
                service = new TaskService(new JsonTaskRepository(dataFile));
                SwingUtilities.invokeAndWait(new Runnable() {
                    public void run() {
                        frame = new MainFrame(service);
                        frame.setVisible(true);
                    }
                });
                Thread.sleep(700);
                break;
            default:
                System.err.println("未知指令: " + cmd);
        }
    }

    /** 模拟真实逐字输入：聚焦标题输入框后逐个派发 KEY_TYPED 事件。 */
    private void typeIntoTitleField(final String text) throws Exception {
        for (int i = 0; i < text.length(); i++) {
            final char ch = text.charAt(i);
            SwingUtilities.invokeAndWait(new Runnable() {
                public void run() {
                    JTextField field = dialog != null ? dialog.getTitleFieldForAutomation() : null;
                    if (field != null) {
                        field.requestFocusInWindow();
                        field.dispatchEvent(new KeyEvent(field, KeyEvent.KEY_TYPED,
                                System.currentTimeMillis(), 0, KeyEvent.VK_UNDEFINED, ch));
                    }
                }
            });
            Thread.sleep(130);   // 打字节奏，约每秒 7 个字
        }
    }

    /** 在组件上模拟一次完整的鼠标点击（按下 + 释放）。 */
    private void click(Component c) {
        Rectangle r = c.getBounds();
        int x = Math.max(r.width / 2, 1), y = Math.max(r.height / 2, 1);
        long now = System.currentTimeMillis();
        c.dispatchEvent(new MouseEvent(c, MouseEvent.MOUSE_PRESSED, now,
                InputEvent.BUTTON1_DOWN_MASK, x, y, 1, false));
        c.dispatchEvent(new MouseEvent(c, MouseEvent.MOUSE_RELEASED, now + 60,
                0, x, y, 1, false));
        c.dispatchEvent(new MouseEvent(c, MouseEvent.MOUSE_CLICKED, now + 61,
                0, x, y, 1, false));
    }

    // ==================== 组件查找 ====================

    /** 深度优先查找第 nth 个（0 基）指定类型的组件。 */
    static <T extends Component> T findNth(Container root, Class<T> type, int n) {
        int[] count = { 0 };
        return findNthRec(root, type, n, count);
    }

    @SuppressWarnings("unchecked")
    private static <T extends Component> T findNthRec(Container c, Class<T> type, int n, int[] count) {
        for (Component comp : c.getComponents()) {
            if (type.isInstance(comp)) {
                if (count[0] == n) {
                    return (T) comp;
                }
                count[0]++;
            }
            if (comp instanceof Container) {
                T r = findNthRec((Container) comp, type, n, count);
                if (r != null) {
                    return r;
                }
            }
        }
        return null;
    }

    /** 在所有活动窗口中查找已打开的任务编辑对话框。 */
    static TaskEditorDialog findOpenDialog() {
        for (java.awt.Window w : java.awt.Window.getWindows()) {
            if (w instanceof TaskEditorDialog && w.isDisplayable() && w.isVisible()) {
                return (TaskEditorDialog) w;
            }
        }
        return null;
    }

    /** 在组件树里找到文本匹配的胶囊按钮并返回。 */
    static PillButton findButton(Container root, String text) {
        for (Component comp : root.getComponents()) {
            if (comp instanceof PillButton) {
                PillButton b = (PillButton) comp;
                if (safeText(b).equals(text)) {
                    return b;
                }
            }
            if (comp instanceof Container) {
                PillButton r = findButton((Container) comp, text);
                if (r != null) {
                    return r;
                }
            }
        }
        return null;
    }

    private static String safeText(PillButton b) {
        try {
            java.lang.reflect.Field f = PillButton.class.getDeclaredField("text");
            f.setAccessible(true);
            return (String) f.get(b);
        } catch (Exception e) {
            return "";
        }
    }

    // ==================== 演示数据 ====================

    /** 若数据文件不存在，生成一组覆盖各种状态的演示任务。 */
    private void seedIfAbsent(Path dataFile) throws Exception {
        if (Files.exists(dataFile)) {
            return;
        }
        if (dataFile.getParent() != null) {
            Files.createDirectories(dataFile.getParent());
        }
        List<Task> seed = new ArrayList<Task>();
        LocalDate today = LocalDate.now();
        LocalDateTime now = LocalDateTime.now();
        int t = 0;
        seed.add(new Task(++t, "完成《Java语言程序设计》课程设计报告",
                "补充 UML 类图与运行截图", Priority.HIGH, "学习", today.plusDays(3), false, now.minusDays(2)));
        seed.add(new Task(++t, "撰写数据结构课程论文",
                "主题：图算法在路径规划中的应用", Priority.HIGH, "学习", today, false, now.minusDays(4)));
        seed.add(new Task(++t, "小组项目周会汇报", "准备 PPT", Priority.MEDIUM, "工作",
                today.minusDays(1), false, now.minusDays(3)));
        seed.add(new Task(++t, "预约体检", "关注口腔科与眼科", Priority.LOW, "生活",
                today.plusDays(10), false, now.minusDays(1)));
        seed.add(new Task(++t, "每天阅读 30 分钟", "本月书单：《代码整洁之道》", Priority.LOW, "生活",
                null, false, now.minusDays(6)));
        seed.add(new Task(++t, "完成 Java 第 10 章习题", "多线程与网络编程", Priority.MEDIUM, "学习",
                today.minusDays(2), true, now.minusDays(9)));
        seed.add(new Task(++t, "缴纳水电费", "", Priority.LOW, "生活", today.minusDays(3), true, now.minusDays(12)));
        new JsonTaskRepository(dataFile).save(seed);
    }
}
