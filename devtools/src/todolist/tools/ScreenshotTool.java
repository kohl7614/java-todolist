package todolist.tools;

import java.awt.Graphics2D;
import java.awt.Component;
import java.awt.Container;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.DayOfWeek;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.imageio.ImageIO;
import javax.swing.JDialog;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;

import todolist.model.Priority;
import todolist.model.Recurrence;
import todolist.model.Subtask;
import todolist.model.Task;
import todolist.model.FocusSession;
import todolist.agent.DeepSeekConfig;
import todolist.agent.TaskBreakdown;
import todolist.service.TaskService;
import todolist.storage.BackupService;
import todolist.storage.FocusHistoryStore;
import todolist.storage.InMemoryTaskRepository;
import todolist.storage.JsonTaskRepository;
import todolist.ui.DataCenterDialog;
import todolist.ui.MainFrame;
import todolist.ui.FocusDialog;
import todolist.ui.StatsPanel;
import todolist.ui.TaskEditorDialog;
import todolist.ui.TaskPlannerDialog;
import todolist.ui.WeeklyReviewDialog;

/**
 * 开发辅助工具：程序化生成「运行界面截图」。
 * <p>构造一组有代表性的样例任务（含逾期、今日到期、不同优先级与分类、
 * 已完成等），驱动界面切换到各个视图后，把组件绘制到 2 倍分辨率的
 * BufferedImage 中输出为 PNG。截图过程中窗口会短暂闪现，属正常现象。</p>
 * <p>注意线程模型：所有界面操作通过 invokeAndWait 投递到事件调度线程，
 * 等待与截图则发生在主线程——这样界面布局事件能在等待期间正常处理。</p>
 *
 * 用法：java -cp bin todolist.tools.ScreenshotTool [输出目录]
 */
public class ScreenshotTool {

    /** 在事件调度线程上执行界面操作并等待完成。 */
    private static void edt(Runnable r) throws Exception {
        SwingUtilities.invokeAndWait(r);
    }

    public static void main(String[] args) throws Exception {
        final String outDir = args.length > 0 ? args[0] : "docs/screenshots";
        new File(outDir).mkdirs();

        // ---------- 构造样例数据（不落盘，使用内存仓库）并显示主窗口 ----------
        final TaskService[] serviceBox = new TaskService[1];
        final MainFrame[] frameBox = new MainFrame[1];
        edt(new Runnable() {
            @Override
            public void run() {
                try {
                    TaskService service = new TaskService(
                            new InMemoryTaskRepository().seed(sampleTasks()));
                    MainFrame frame = new MainFrame(service);
                    frame.setVisible(true);
                    serviceBox[0] = service;
                    frameBox[0] = frame;
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }
        });
        MainFrame frame = frameBox[0];
        TaskService service = serviceBox[0];
        Thread.sleep(900);   // 主线程等待：让 EDT 完成首次布局与绘制

        // ---------- 1. 主界面：全部任务 ----------
        capture(frame, outDir + "/01_主界面_全部任务.png");

        // ---------- 2. 待办视图（验证状态筛选） ----------
        edt(new Runnable() {
            @Override
            public void run() {
                frame.switchToTodoViewForScreenshot();
            }
        });
        Thread.sleep(400);
        capture(frame, outDir + "/02_主界面_待办筛选.png");

        // ---------- 3. 搜索演示（待办视图下搜索“论文”） ----------
        edt(new Runnable() {
            @Override
            public void run() {
                frame.searchForScreenshot("论文");
            }
        });
        Thread.sleep(400);
        capture(frame, outDir + "/03_主界面_搜索结果.png");

        // ---------- 4. 新建任务对话框 ----------
        edt(new Runnable() {
            @Override
            public void run() {
                frame.resetSearchForScreenshot();
                frame.switchToAllForScreenshot();
            }
        });
        Thread.sleep(300);
        final JDialog[] dialogBox = new JDialog[1];
        edt(new Runnable() {
            @Override
            public void run() {
                // 截图场景下临时改为非模态，避免阻塞事件调度线程；正常使用时仍为模态
                JDialog dialog = new TaskEditorDialog(frame, service, null);
                dialog.setModal(false);
                dialog.setVisible(true);
                dialogBox[0] = dialog;
            }
        });
        Thread.sleep(500);
        capture(dialogBox[0], outDir + "/04_新建任务对话框.png");
        edt(new Runnable() {
            @Override
            public void run() {
                dialogBox[0].dispose();
            }
        });
        Thread.sleep(200);

        // ---------- 5. 统计面板 ----------
        edt(new Runnable() {
            @Override
            public void run() {
                frame.switchToStatsForScreenshot();
            }
        });
        Thread.sleep(600);
        capture(frame, outDir + "/05_统计分析面板.png");

        edt(new Runnable() {
            @Override
            public void run() {
                JScrollPane statsScroll = findStatsScroll(frame.getContentPane());
                if (statsScroll != null && statsScroll.getVerticalScrollBar() != null) {
                    statsScroll.getVerticalScrollBar().setValue(
                            statsScroll.getVerticalScrollBar().getMaximum());
                }
            }
        });
        Thread.sleep(350);
        capture(frame, outDir + "/05b_统计趋势图.png");

        edt(new Runnable() {
            @Override
            public void run() {
                frame.switchToTodayForScreenshot();
            }
        });
        Thread.sleep(400);
        capture(frame, outDir + "/06_今日聚焦.png");

        edt(new Runnable() {
            @Override
            public void run() {
                frame.switchToQuadrantsForScreenshot();
            }
        });
        Thread.sleep(400);
        capture(frame, outDir + "/07_四象限.png");

        edt(new Runnable() {
            @Override
            public void run() {
                frame.switchToTrashForScreenshot();
            }
        });
        Thread.sleep(400);
        capture(frame, outDir + "/08_回收站.png");

        final FocusDialog[] focusBox = new FocusDialog[1];
        edt(new Runnable() {
            @Override
            public void run() {
                focusBox[0] = new FocusDialog(frame, service);
                focusBox[0].setVisible(true);
            }
        });
        Thread.sleep(450);
        capture(focusBox[0], outDir + "/09_专注计时.png");
        edt(new Runnable() {
            @Override
            public void run() {
                focusBox[0].dispose();
            }
        });
        Thread.sleep(200);

        final File dataCenterDir = Files.createTempDirectory("easytodo-datacenter-").toFile();
        final JsonTaskRepository jsonRepository =
                new JsonTaskRepository(new File(dataCenterDir, "tasks.json").toPath());
        jsonRepository.save(sampleTasks());
        jsonRepository.save(sampleTasks());
        jsonRepository.createSnapshot("manual-tasks");
        final TaskService jsonService = new TaskService(jsonRepository);
        final DataCenterDialog[] dataDialogBox = new DataCenterDialog[1];
        edt(new Runnable() {
            @Override
            public void run() {
                dataDialogBox[0] = new DataCenterDialog(frame, jsonService,
                        new BackupService(jsonRepository));
                dataDialogBox[0].setModal(false);
                dataDialogBox[0].setVisible(true);
            }
        });
        Thread.sleep(500);
        capture(dataDialogBox[0], outDir + "/10_数据与备份.png");
        edt(new Runnable() {
            @Override
            public void run() {
                dataDialogBox[0].dispose();
                jsonService.shutdown();
            }
        });
        Thread.sleep(150);

        final TaskEditorDialog[] advancedBox = new TaskEditorDialog[1];
        edt(new Runnable() {
            @Override
            public void run() {
                TaskEditorDialog dialog = new TaskEditorDialog(frame, service, null);
                dialog.setModal(false);
                dialog.showAdvancedRecurrenceForScreenshot("力量训练", Recurrence.WEEKLY,
                        2, Arrays.asList(1, 3, 5), "2027-01-31", 30);
                dialog.setVisible(true);
                advancedBox[0] = dialog;
            }
        });
        Thread.sleep(500);
        capture(advancedBox[0], outDir + "/14_高级重复与提醒.png");
        edt(new Runnable() {
            @Override
            public void run() {
                advancedBox[0].dispose();
            }
        });
        Thread.sleep(150);

        final FocusHistoryStore reviewHistory = FocusHistoryStore.inMemory();
        LocalDateTime weekMorning = LocalDate.now()
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).atTime(9, 0);
        reviewHistory.append(new FocusSession(8, "完成 Java 第 10 章习题",
                1500, 1500, weekMorning, weekMorning.plusMinutes(25)));
        reviewHistory.append(new FocusSession(10, "回复导师邮件",
                1200, 1200, weekMorning.plusDays(2).plusHours(2),
                weekMorning.plusDays(2).plusHours(2).plusMinutes(20)));
        reviewHistory.append(new FocusSession(0, "自由专注",
                2400, 2400, weekMorning.plusDays(4), weekMorning.plusDays(4).plusMinutes(40)));
        final WeeklyReviewDialog[] reviewBox = new WeeklyReviewDialog[1];
        edt(new Runnable() {
            @Override
            public void run() {
                reviewBox[0] = new WeeklyReviewDialog(frame, service, reviewHistory);
                reviewBox[0].setVisible(true);
            }
        });
        Thread.sleep(500);
        capture(reviewBox[0], outDir + "/15_周复盘.png");
        edt(new Runnable() {
            @Override
            public void run() {
                reviewBox[0].dispose();
            }
        });
        Thread.sleep(150);

        final TaskPlannerDialog[] plannerBox = new TaskPlannerDialog[1];
        edt(new Runnable() {
            @Override
            public void run() {
                plannerBox[0] = new TaskPlannerDialog(frame, service,
                        new DeepSeekConfig("demo-key"));
                plannerBox[0].setModal(false);
                plannerBox[0].setVisible(true);
            }
        });
        Thread.sleep(500);
        capture(plannerBox[0], outDir + "/13_任务管家.png");
        Thread.sleep(150);

        final TaskBreakdown demoPlan = sampleBreakdown();
        edt(new Runnable() {
            @Override
            public void run() {
                plannerBox[0].showBreakdownForScreenshot(demoPlan);
            }
        });
        Thread.sleep(400);
        capture(plannerBox[0], outDir + "/16_任务规划.png");
        edt(new Runnable() {
            @Override
            public void run() {
                plannerBox[0].showThinkingForScreenshot(demoPlan.getGoal());
            }
        });
        Thread.sleep(400);
        capture(plannerBox[0], outDir + "/17_任务规划_流式思考.png");
        edt(new Runnable() {
            @Override
            public void run() {
                plannerBox[0].showStreamingForScreenshot(demoPlan.getGoal(),
                        demoPlan.getSummary(), demoPlan.getSteps().subList(0, 2));
            }
        });
        Thread.sleep(400);
        capture(plannerBox[0], outDir + "/18_任务规划_流式生成.png");
        edt(new Runnable() {
            @Override
            public void run() {
                plannerBox[0].dispose();
            }
        });
        Thread.sleep(150);

        edt(new Runnable() {
            @Override
            public void run() {
                frame.switchToTodoViewForScreenshot();
            }
        });
        Thread.sleep(350);
        edt(new Runnable() {
            @Override
            public void run() {
                frame.filterByTagForScreenshot("论文");
            }
        });
        Thread.sleep(350);
        capture(frame, outDir + "/11_标签筛选.png");
        edt(new Runnable() {
            @Override
            public void run() {
                frame.filterByTagForScreenshot(null);
                frame.enterBatchModeForScreenshot();
            }
        });
        Thread.sleep(350);
        capture(frame, outDir + "/12_批量操作.png");
        edt(new Runnable() {
            @Override
            public void run() {
                frame.exitBatchModeForScreenshot();
            }
        });
        Thread.sleep(100);

        edt(new Runnable() {
            @Override
            public void run() {
                frame.dispose();
            }
        });
        deleteRecursively(dataCenterDir);
        System.out.println("全部截图生成完毕。");
        System.exit(0);
    }

    /** 把窗口内容以 2 倍分辨率绘制并保存为 PNG（只截内容区，不含系统标题栏）。 */
    private static void capture(final java.awt.Window window, final String path) throws Exception {
        SwingUtilities.invokeAndWait(new Runnable() {
            @Override
            public void run() {
                try {
                    java.awt.Container content = window instanceof javax.swing.RootPaneContainer
                            ? ((javax.swing.RootPaneContainer) window).getContentPane() : window;
                    int w = Math.max(content.getWidth(), 1);
                    int h = Math.max(content.getHeight(), 1);
                    int scale = 2;   // 2 倍分辨率，保证报告里截图清晰
                    BufferedImage image = new BufferedImage(w * scale, h * scale,
                            BufferedImage.TYPE_INT_RGB);
                    Graphics2D g2 = image.createGraphics();
                    g2.setColor(java.awt.Color.WHITE);
                    g2.fillRect(0, 0, image.getWidth(), image.getHeight());
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                            RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                            RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    g2.scale(scale, scale);
                    content.printAll(g2);
                    g2.dispose();
                    ImageIO.write(image, "png", new File(path));
                    System.out.println("已生成截图: " + path + " (" + (w * scale) + "x" + (h * scale) + ")");
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }
        });
    }

    private static JScrollPane findStatsScroll(Container root) {
        for (Component component : root.getComponents()) {
            if (component instanceof JScrollPane
                    && ((JScrollPane) component).getViewport().getView() instanceof StatsPanel) {
                return (JScrollPane) component;
            }
            if (component instanceof Container) {
                JScrollPane found = findStatsScroll((Container) component);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static void deleteRecursively(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursively(child);
            }
        }
        file.delete();
    }

    /** 构造一份用于 16_任务规划 截图的演示拆解（不经网络）。 */
    private static TaskBreakdown sampleBreakdown() {
        LocalDate day1 = LocalDate.now().plusDays(1);
        LocalDate day2 = LocalDate.now().plusDays(2);
        List<TaskBreakdown.Step> steps = new ArrayList<TaskBreakdown.Step>();
        steps.add(new TaskBreakdown.Step("确认评分要求并列出提纲",
                "核对报告格式、页数与评分标准，写出章节级提纲", 45,
                day1.atTime(9, 45), Priority.HIGH, "学习"));
        steps.add(new TaskBreakdown.Step("撰写系统设计与核心代码说明",
                "整理架构、关键类和 v2.7 增量功能，配 2–3 张图", 90,
                day1.atTime(11, 30), Priority.HIGH, "学习"));
        steps.add(new TaskBreakdown.Step("补全测试证据与运行截图",
                "跑 mvn clean verify，选择关键截图并写图注", 60,
                day2.atTime(20, 0), Priority.MEDIUM, "学习"));
        steps.add(new TaskBreakdown.Step("通读检查并提交报告",
                "检查目录、页码、引用和姓名学号，导出最终文件", 30,
                day2.atTime(21, 0), Priority.MEDIUM, "学习"));
        return new TaskBreakdown("两周内完成 Java 课程设计报告\n本周日截止，每天晚上最多 2 小时",
                "先确认要求与提纲，分两次完成主体，最后检查提交。", steps);
    }

    /** 构造一组覆盖各种状态的样例任务。 */
    private static List<Task> sampleTasks() {
        List<Task> list = new ArrayList<Task>();
        LocalDate today = LocalDate.now();
        LocalDateTime now = LocalDateTime.now();
        int t = 0;
        Task reportTask = new Task(++t, "完成《Java语言程序设计》课程设计报告",
                "补充 UML 类图与运行截图，检查代码注释", Priority.HIGH, "学习",
                today.plusDays(3), false, now.minusDays(2));
        list.add(reportTask.toBuilder()
                .tags(Arrays.asList("java", "课设"))
                .subtasks(Arrays.asList(new Subtask("补全类图", true),
                        new Subtask("检查测试", false)))
                .estimatedMinutes(60).build());
        list.add(new Task(++t, "撰写数据结构课程论文",
                "主题：图算法在实际路径规划中的应用", Priority.HIGH, "学习",
                today, false, now.minusDays(4)).toBuilder()
                .tags(Arrays.asList("论文")).estimatedMinutes(90).build());
        Task meetingTask = new Task(++t, "小组项目周会汇报", "准备 PPT，梳理本周进度",
                Priority.MEDIUM, "工作", today.minusDays(1), false, now.minusDays(3));
        list.add(meetingTask.toBuilder().tags(Arrays.asList("会议"))
                .estimatedMinutes(20).build());
        list.add(new Task(++t, "预约体检", "关注口腔科与眼科",
                Priority.LOW, "生活", today.plusDays(10), false, now.minusDays(1)));
        list.add(new Task(++t, "购买火车票回家", "优先选择上午出发的高铁",
                Priority.HIGH, "生活", today.plusDays(20), false, now.minusHours(10)));
        list.add(new Task(++t, "整理实验数据", "清洗传感器采集的原始数据",
                Priority.MEDIUM, "学习", today.minusDays(5), false, now.minusDays(8)));
        Task readingTask = new Task(++t, "每天阅读 30 分钟", "本月书单：《代码整洁之道》",
                Priority.LOW, "生活", null, false, now.minusDays(6));
        list.add(readingTask.toBuilder().dueAt(today.atTime(21, 0))
                .recurrence(Recurrence.DAILY).tags(Arrays.asList("阅读"))
                .estimatedMinutes(30).build());
        list.add(new Task(++t, "完成 Java 第 10 章习题",
                "重点：多线程与网络编程", Priority.MEDIUM, "学习",
                today.minusDays(2), true, now.minusDays(9)).toBuilder()
                .completedAt(now.minusHours(2)).estimatedMinutes(30).build());
        list.add(new Task(++t, "缴纳水电费", "", Priority.LOW, "生活",
                today.minusDays(3), true, now.minusDays(12)).toBuilder()
                .completedAt(now.minusDays(1)).estimatedMinutes(15).build());
        list.add(new Task(++t, "回复导师邮件", "确认开题报告修改意见",
                Priority.HIGH, "工作", today.minusDays(4), true, now.minusDays(7))
                .toBuilder().completedAt(now.minusDays(3)).estimatedMinutes(20).build());
        list.add(new Task(++t, "已删除的示例任务", "可在回收站中恢复或彻底删除",
                Priority.LOW, "其他", null, false, now.minusDays(2))
                .withDeleted(true, now.minusMinutes(30)));
        return list;
    }
}
