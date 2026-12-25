package todolist.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.time.LocalDateTime;
import java.util.concurrent.atomic.AtomicInteger;

import javax.accessibility.AccessibleRole;
import javax.swing.JComponent;
import javax.swing.KeyStroke;
import javax.swing.JTextField;

import org.junit.jupiter.api.Test;

import todolist.model.Priority;
import todolist.model.Task;

class AccessibilityTest {

    @Test
    void pillButtonExposesButtonSemanticsAndActivatesByKeyboard() {
        PillButton button = new PillButton("保存");
        AtomicInteger clicks = new AtomicInteger();
        button.onClick(new Runnable() {
            @Override
            public void run() {
                clicks.incrementAndGet();
            }
        });

        assertTrue(button.isFocusable());
        assertEquals(AccessibleRole.PUSH_BUTTON,
                button.getAccessibleContext().getAccessibleRole());
        assertEquals("保存", button.getAccessibleContext().getAccessibleName());
        Object actionKey = button.getInputMap(JComponent.WHEN_FOCUSED).get(
                KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0));
        assertNotNull(actionKey);
        button.getActionMap().get(actionKey).actionPerformed(new ActionEvent(button, 0, ""));
        assertEquals(1, clicks.get());

        button.setText("已保存");
        assertEquals("已保存", button.getAccessibleContext().getAccessibleName());
        button.setToolTipText("保存当前修改");
        assertEquals("保存当前修改",
                button.getAccessibleContext().getAccessibleDescription());
    }

    @Test
    void roundTextFieldExposesItsPlaceholderAsAccessibleName() {
        RoundTextField field = new RoundTextField("搜索任务");
        JTextField input = (JTextField) field.getComponent(0);
        assertEquals("搜索任务", input.getAccessibleContext().getAccessibleName());
    }

    @Test
    void taskCardIsFocusableHasAccessibleStateAndKeyboardActions() throws Exception {
        Task task = new Task.Builder(4).title("复习高数").priority(Priority.HIGH)
                .note("第三章错题").tags(java.util.Arrays.asList("数学"))
                .dueAt(LocalDateTime.now().plusDays(2)).build();
        final AtomicInteger toggles = new AtomicInteger();
        final AtomicInteger edits = new AtomicInteger();
        final AtomicInteger deletes = new AtomicInteger();
        final AtomicInteger selects = new AtomicInteger();
        TaskCardPanel card = new TaskCardPanel(task, new TaskCardPanel.Callback() {
            @Override
            public void onToggle(Task task) {
                toggles.incrementAndGet();
            }

            @Override
            public void onEdit(Task task) {
                edits.incrementAndGet();
            }

            @Override
            public void onDelete(Task task) {
                deletes.incrementAndGet();
            }

            @Override
            public void onSelect(Task task) {
                selects.incrementAndGet();
            }
        });

        assertTrue(card.isFocusable());
        String name = card.getAccessibleContext().getAccessibleName();
        assertTrue(name.contains("复习高数"), name);
        assertTrue(name.contains("未完成"), name);
        assertTrue(name.contains("高优先级"), name);
        String description = card.getAccessibleContext().getAccessibleDescription();
        assertTrue(description.contains("第三章错题"), description);
        assertTrue(description.contains("数学"), description);
        trigger(card, "taskEnter");
        trigger(card, "taskDelete");
        assertEquals(1, edits.get());
        assertEquals(1, deletes.get());

        card.configureSelection(true, false);
        assertTrue(card.getAccessibleContext().getAccessibleName().contains("未选中"));
        trigger(card, "taskSpace");
        trigger(card, "taskEnter");
        assertEquals(2, selects.get());
        assertEquals(1, edits.get(), "批量模式 Enter 应选择而不是编辑");
        trigger(card, "taskDelete");
        assertEquals(1, deletes.get(), "批量模式不使用卡片 Delete 快捷删除");

        card.configureSelection(false, false);
        trigger(card, "taskSpace");
        Thread.sleep(500);
        assertEquals(1, toggles.get());
    }

    private static void trigger(JComponent component, String actionName) {
        component.getActionMap().get(actionName).actionPerformed(
                new ActionEvent(component, 0, actionName));
    }
}
