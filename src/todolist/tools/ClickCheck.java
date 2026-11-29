package todolist.tools;

import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import javax.swing.SwingUtilities;

import todolist.model.Priority;
import todolist.model.Task;
import todolist.service.TaskService;
import todolist.storage.InMemoryTaskRepository;
import todolist.ui.MainFrame;
import todolist.ui.TaskCardPanel;

/**
 * 自动化点击回归测试（开发辅助工具，不属于系统功能）。
 * <p>通过 dispatchEvent 模拟用户在任务卡片勾选框上按下鼠标，端到端验证
 * 交互链路：按下后立即闪现「已勾选」效果（预览反馈）→ 短暂延迟后真正切换
 * 数据 → 任务列表自动重建 → 已完成任务从「待办」视图中消失。
 * 全程无需真实鼠标与录屏，可重复运行。</p>
 *
 * 用法：java -cp bin todolist.tools.ClickCheck
 */
public class ClickCheck {

    static int passed = 0, failed = 0;

    static MainFrame frame;
    static TaskService service;

    static void check(String name, boolean ok) {
        if (ok) {
            passed++;
            System.out.println("[PASS] " + name);
        } else {
            failed++;
            System.out.println("[FAIL] " + name);
        }
    }

    public static void main(String[] args) throws Exception {
        // 构造只有 1 条待办任务的数据，显示主窗口（默认「全部任务」视图）
        List<Task> seed = new ArrayList<Task>();
        seed.add(new Task(1, "点击链路测试任务", "", Priority.MEDIUM, "学习",
                LocalDate.now().plusDays(1), false, LocalDateTime.now()));
        service = new TaskService(new InMemoryTaskRepository().seed(seed));
        edt(new Runnable() {
            public void run() {
                frame = new MainFrame(service);
                frame.setVisible(true);
            }
        });
        Thread.sleep(700);

        // 1. 初始状态：卡片存在，任务未完成
        TaskCardPanel cardA = findCardOnEdt();
        check("初始：列表中有任务卡片", cardA != null);
        check("初始：任务未完成", !isCompletedOnEdt());
        if (cardA == null) {
            System.out.println("未找到卡片，终止测试。结果: 0 通过, 1 失败");
            System.exit(1);
        }

        // 2. 在勾选框中心 (33,37) 模拟鼠标按下
        final TaskCardPanel card = cardA;
        press(card, 33, 37);

        // 3. 按下后约 90ms：勾选框应闪现「已勾选」（蓝色实心圆），数据尚未切换
        Thread.sleep(90);
        check("闪现期间：任务数据尚未切换（延迟生效）", !isCompletedOnEdt());
        Color flash = pixelOf(card, 28, 33);
        boolean blue = flash != null && Math.abs(flash.getRed() - 0x4E) < 60
                && Math.abs(flash.getGreen() - 0x7C) < 60
                && Math.abs(flash.getBlue() - 0xF6) < 60
                && flash.getBlue() > flash.getRed() + 60;
        check("闪现期间：勾选框已变为主题蓝 (实际=" + flash + ")", blue);

        // 4. 再等 500ms：计时器到期，数据真正切换 + 列表自动重建
        Thread.sleep(500);
        check("延迟后：任务已切换为完成", isCompletedOnEdt());
        TaskCardPanel cardB = findCardOnEdt();
        check("延迟后：列表已自动重建（旧卡片被替换）", cardB != null && cardB != cardA);

        // 5. 再次按下：切回未完成，验证开关对称
        press(cardB, 33, 37);
        Thread.sleep(500);
        check("再次点击：任务切回未完成", !isCompletedOnEdt());
        TaskCardPanel cardC = findCardOnEdt();
        check("再次点击：列表再次重建", cardC != null && cardC != cardB);

        // 6. 完成任务后切换到「待办」视图：卡片应立即消失
        press(cardC, 33, 37);
        Thread.sleep(500);
        check("第三次点击：任务完成", isCompletedOnEdt());
        edt(new Runnable() {
            public void run() {
                frame.switchToTodoViewForScreenshot();
            }
        });
        Thread.sleep(400);
        int remain = countCardsOnEdt();
        check("待办视图：已完成任务已消失 (剩余卡片=" + remain + ")", remain == 0);

        edt(new Runnable() {
            public void run() {
                frame.dispose();
            }
        });
        System.out.println();
        System.out.println("结果: " + passed + " 通过, " + failed + " 失败");
        System.exit(failed == 0 ? 0 : 1);
    }

    // ==================== 辅助方法 ====================

    /** 在 EDT 上派发一次「鼠标按下」事件。 */
    static void press(final TaskCardPanel target, final int x, final int y) throws Exception {
        edt(new Runnable() {
            public void run() {
                target.dispatchEvent(new MouseEvent(target, MouseEvent.MOUSE_PRESSED,
                        System.currentTimeMillis(), InputEvent.BUTTON1_DOWN_MASK,
                        x, y, 1, false));
            }
        });
    }

    /** 用 printAll 同步绘制组件并取样指定位置的颜色。 */
    static Color pixelOf(final TaskCardPanel card, final int x, final int y) throws Exception {
        final Color[] box = new Color[1];
        edt(new Runnable() {
            public void run() {
                BufferedImage bi = new BufferedImage(Math.max(card.getWidth(), 1),
                        Math.max(card.getHeight(), 1), BufferedImage.TYPE_INT_RGB);
                Graphics2D g = bi.createGraphics();
                card.printAll(g);
                g.dispose();
                box[0] = new Color(bi.getRGB(x, y));
            }
        });
        return box[0];
    }

    static boolean isCompletedOnEdt() throws Exception {
        final boolean[] b = new boolean[1];
        edt(new Runnable() {
            public void run() {
                b[0] = service.getAllTasks().get(0).isCompleted();
            }
        });
        return b[0];
    }

    static TaskCardPanel findCardOnEdt() throws Exception {
        final TaskCardPanel[] box = new TaskCardPanel[1];
        edt(new Runnable() {
            public void run() {
                box[0] = findCard(frame);
            }
        });
        return box[0];
    }

    static int countCardsOnEdt() throws Exception {
        final int[] n = new int[1];
        edt(new Runnable() {
            public void run() {
                n[0] = countCards(frame);
            }
        });
        return n[0];
    }

    static void edt(Runnable r) throws Exception {
        SwingUtilities.invokeAndWait(r);
    }

    /** 深度优先查找窗口中的第一张任务卡片。 */
    static TaskCardPanel findCard(Container c) {
        for (Component comp : c.getComponents()) {
            if (comp instanceof TaskCardPanel) {
                return (TaskCardPanel) comp;
            }
            if (comp instanceof Container) {
                TaskCardPanel r = findCard((Container) comp);
                if (r != null) {
                    return r;
                }
            }
        }
        return null;
    }

    /** 统计窗口中任务卡片的数量。 */
    static int countCards(Container c) {
        int n = 0;
        for (Component comp : c.getComponents()) {
            if (comp instanceof TaskCardPanel) {
                n++;
            }
            if (comp instanceof Container) {
                n += countCards((Container) comp);
            }
        }
        return n;
    }
}
