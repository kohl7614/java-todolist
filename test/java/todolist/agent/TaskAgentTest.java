package todolist.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import todolist.exception.TaskValidationException;
import todolist.model.Priority;
import todolist.model.Recurrence;
import todolist.model.Task;
import todolist.service.TaskChangeListener;
import todolist.service.TaskChangeSet;
import todolist.service.TaskService;
import todolist.storage.InMemoryTaskRepository;

class TaskAgentTest {

    private static final ZoneId ZONE = ZoneId.systemDefault();
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 25, 10, 0);

    private TaskService service;

    @AfterEach
    void tearDown() {
        if (service != null) {
            service.shutdown();
        }
    }

    @Test
    void proposeIsReadOnlyAndOverdueDeferralIsOneUndo() throws Exception {
        service = serviceWith(
                task(1, "逾期一", NOW.minusHours(2), Priority.HIGH, false),
                task(2, "逾期二", NOW.minusDays(2), Priority.MEDIUM, false),
                task(3, "未到期", NOW.plusDays(2), Priority.MEDIUM, false),
                task(4, "已完成", NOW.minusDays(1), Priority.HIGH, true));
        final List<TaskChangeSet> events = new ArrayList<TaskChangeSet>();
        service.addChangeListener(new TaskChangeListener() {
            @Override
            public void onTasksChanged(TaskChangeSet changes) {
                events.add(changes);
            }
        });
        List<Task> before = new ArrayList<Task>(service.getAllTasks());
        String beforeUndo = service.undoDescription();
        TaskAgent agent = new TaskAgent(service);

        TaskAgent.Plan plan = agent.propose("把逾期任务推迟到明天");

        assertTrue(plan.isExecutable());
        assertEquals(TaskAgent.Action.SET_DUE, plan.getAction());
        assertEquals(new HashSet<Integer>(Arrays.asList(1, 2)),
                new HashSet<Integer>(plan.getTargetIds()));
        assertEquals(LocalDate.of(2026, 12, 26).atTime(23, 59), plan.getDueAt());
        assertTrue(plan.getMessage().contains("逾期"));
        assertTrue(plan.getMessage().contains("逾期一"));
        assertEquals(before, service.getAllTasks());
        assertEquals(beforeUndo, service.undoDescription());
        assertEquals(0, events.size(), "propose must not write tasks");

        int changed = agent.execute(plan);

        assertEquals(2, changed);
        assertEquals(plan.getDueAt(), service.getTaskById(1).getDueAt());
        assertEquals(plan.getDueAt(), service.getTaskById(2).getDueAt());
        assertEquals(NOW.plusDays(2), service.getTaskById(3).getDueAt());
        assertEquals(NOW.minusDays(1), service.getTaskById(4).getDueAt());
        assertEquals(1, events.size());
        assertEquals("批量设置截止时间 2 项", service.undoDescription());

        assertTrue(service.undo());
        assertEquals(NOW.minusHours(2), service.getTaskById(1).getDueAt());
        assertEquals(NOW.minusDays(2), service.getTaskById(2).getDueAt());
    }

    @Test
    void tagSelectorDrivesPriorityAndAddTagPlans() throws Exception {
        service = serviceWith(
                task(1, "论文一", NOW.plusDays(2), Priority.LOW, false, "论文"),
                task(2, "论文二", NOW.plusDays(2), Priority.MEDIUM, false, "论文"),
                task(3, "其他", NOW.plusDays(2), Priority.LOW, false, "学习"));
        TaskAgent agent = new TaskAgent(service);

        TaskAgent.Plan priorityPlan = agent.propose("把 #论文 的任务设为高优先级");

        assertTrue(priorityPlan.isExecutable());
        assertEquals(TaskAgent.Action.SET_PRIORITY, priorityPlan.getAction());
        assertEquals(Priority.HIGH, priorityPlan.getPriority());
        assertEquals(new HashSet<Integer>(Arrays.asList(1, 2)),
                new HashSet<Integer>(priorityPlan.getTargetIds()));
        assertEquals(2, agent.execute(priorityPlan));
        assertEquals(Priority.HIGH, service.getTaskById(1).getPriority());
        assertEquals(Priority.HIGH, service.getTaskById(2).getPriority());
        assertEquals(Priority.LOW, service.getTaskById(3).getPriority());
        assertEquals("批量设置优先级 2 项", service.undoDescription());

        TaskAgent.Plan addTagPlan = agent.propose("给 #论文 的任务加标签 #IMPORTANT");

        assertTrue(addTagPlan.isExecutable());
        assertEquals(TaskAgent.Action.ADD_TAG, addTagPlan.getAction());
        assertEquals("important", addTagPlan.getTag());
        assertEquals(2, agent.execute(addTagPlan));
        assertTrue(service.getTaskById(1).getTags().contains("important"));
        assertTrue(service.getTaskById(2).getTags().contains("important"));
        assertFalse(service.getTaskById(3).getTags().contains("important"));
        assertEquals("批量添加标签 2 项", service.undoDescription());
        assertTrue(service.undo());
        assertFalse(service.getTaskById(1).getTags().contains("important"));
        assertTrue(service.undo());
        assertEquals(Priority.LOW, service.getTaskById(1).getPriority());
    }

    @Test
    void todaySelectorCompletesOnlyIncompleteSelectedTasks() throws Exception {
        service = serviceWith(
                task(1, "昨天到期", NOW.minusDays(1), Priority.MEDIUM, false),
                task(2, "今天到期", LocalDate.of(2026, 12, 25).atTime(23, 59),
                        Priority.MEDIUM, false),
                task(3, "明天到期", NOW.plusDays(1), Priority.MEDIUM, false),
                task(4, "已完成", NOW.minusDays(1), Priority.MEDIUM, true));
        TaskAgent agent = new TaskAgent(service);

        TaskAgent.Plan plan = agent.propose("完成今天到期的任务");

        assertTrue(plan.isExecutable());
        assertEquals(TaskAgent.Action.COMPLETE, plan.getAction());
        assertEquals(new HashSet<Integer>(Arrays.asList(1, 2)),
                new HashSet<Integer>(plan.getTargetIds()));
        assertEquals(2, agent.execute(plan));
        assertTrue(service.getTaskById(1).isCompleted());
        assertTrue(service.getTaskById(2).isCompleted());
        assertFalse(service.getTaskById(3).isCompleted());
        assertEquals("批量完成 2 项", service.undoDescription());
    }

    @Test
    void deleteSelectorSoftDeletesCompletedTasksAsOneBatch() throws Exception {
        service = serviceWith(
                task(1, "已完成一", NOW.minusDays(1), Priority.HIGH, true),
                task(2, "已完成二", NOW.minusDays(2), Priority.LOW, true),
                task(3, "未完成", NOW.plusDays(1), Priority.MEDIUM, false));
        TaskAgent agent = new TaskAgent(service);

        TaskAgent.Plan plan = agent.propose("删除已完成的任务");

        assertTrue(plan.isExecutable());
        assertEquals(TaskAgent.Action.DELETE, plan.getAction());
        assertEquals(new HashSet<Integer>(Arrays.asList(1, 2)),
                new HashSet<Integer>(plan.getTargetIds()));
        assertEquals(2, agent.execute(plan));
        assertTrue(service.getTaskById(1).isDeleted());
        assertTrue(service.getTaskById(2).isDeleted());
        assertFalse(service.getTaskById(3).isDeleted());
        assertEquals(2, service.getDeletedTasks().size());
        assertEquals("批量移入回收站 2 项", service.undoDescription());
    }

    @Test
    void invalidOrNoMatchRequestsAreNotExecutableAndNeverWrite() throws Exception {
        service = serviceWith(
                task(1, "以后再做", NOW.plusDays(3), Priority.MEDIUM, false));
        TaskAgent agent = new TaskAgent(service);
        List<Task> before = new ArrayList<Task>(service.getAllTasks());
        final List<TaskChangeSet> events = new ArrayList<TaskChangeSet>();
        service.addChangeListener(new TaskChangeListener() {
            @Override
            public void onTasksChanged(TaskChangeSet changes) {
                events.add(changes);
            }
        });

        TaskAgent.Plan noMatch = agent.propose("把逾期任务推迟到明天");
        assertFalse(noMatch.isExecutable());
        assertTrue(noMatch.getMessage().contains("没有"));
        assertThrows(TaskValidationException.class, new org.junit.jupiter.api.function.Executable() {
            @Override
            public void execute() throws Throwable {
                agent.execute(noMatch);
            }
        });

        TaskAgent.Plan missingTime = agent.propose("把逾期任务推迟");
        assertFalse(missingTime.isExecutable());
        TaskAgent.Plan unknown = agent.propose("帮我处理一下这个");
        assertFalse(unknown.isExecutable());
        assertTrue(unknown.getMessage().contains("例如"));
        TaskAgent.Plan missingTag = agent.propose("给逾期任务加标签");
        assertFalse(missingTag.isExecutable());
        TaskAgent.Plan missingPriority = agent.propose("把逾期任务设为优先级");
        assertFalse(missingPriority.isExecutable());

        assertEquals(before, service.getAllTasks());
        assertEquals(0, events.size());
    }

    @Test
    void advicePlanUsesFocusPlannerAndIsReadOnly() throws Exception {
        service = serviceWith(
                task(1, "最优先任务", NOW.minusDays(1), Priority.HIGH, false),
                task(2, "后面的任务", NOW.plusDays(2), Priority.LOW, false));
        TaskAgent agent = new TaskAgent(service);
        List<Task> before = new ArrayList<Task>(service.getAllTasks());

        TaskAgent.Plan advice = agent.propose("今天先做什么？");

        assertFalse(advice.isExecutable());
        assertEquals(TaskAgent.Action.SUGGEST, advice.getAction());
        assertTrue(advice.getMessage().contains("最优先任务"));
        assertTrue(advice.getTargetIds().isEmpty());
        assertEquals(before, service.getAllTasks());
    }

    @Test
    void unfinishedSelectorIsNotTreatedAsCompletedSelector() throws Exception {
        service = serviceWith(
                task(1, "未完成一", NOW.plusDays(2), Priority.LOW, false),
                task(2, "未完成二", NOW.plusDays(2), Priority.LOW, false),
                task(3, "已完成", NOW.minusDays(1), Priority.LOW, true));
        TaskAgent agent = new TaskAgent(service);

        TaskAgent.Plan plan = agent.propose("把未完成的任务设为高优先级");

        assertTrue(plan.isExecutable());
        assertEquals(TaskAgent.Action.SET_PRIORITY, plan.getAction());
        assertEquals(new HashSet<Integer>(Arrays.asList(1, 2)),
                new HashSet<Integer>(plan.getTargetIds()));
        assertFalse(plan.getTargetIds().contains(3));
        assertTrue(plan.getMessage().contains("未完成"));
        assertTrue(plan.getMessage().contains("2 项"));
    }

    @Test
    void selectorWordsAndTagNamesDoNotTriggerActions() throws Exception {
        service = serviceWith(
                task(1, "带删除标签", NOW.plusDays(1), Priority.LOW, false, "删除"),
                task(2, "高优先任务", NOW.plusDays(1), Priority.HIGH, false));
        TaskAgent agent = new TaskAgent(service);

        TaskAgent.Plan view = agent.propose("查看未完成");
        assertFalse(view.isExecutable());
        assertEquals(TaskAgent.Action.NONE, view.getAction());

        TaskAgent.Plan byTag = agent.propose("把 #删除 的任务设为高优先级");
        assertTrue(byTag.isExecutable());
        assertEquals(TaskAgent.Action.SET_PRIORITY, byTag.getAction());
        assertEquals(Collections.singletonList(1), byTag.getTargetIds());

        TaskAgent.Plan prioritySelector = agent.propose("把高优先级的任务推迟到明天");
        assertFalse(prioritySelector.isExecutable());
        assertTrue(prioritySelector.getMessage().contains("选择条件"));
    }

    @Test
    void dueTimeComesFromActionClauseAndDefaultSelectionSurvives() throws Exception {
        service = serviceWith(
                task(1, "今天到期", LocalDate.of(2026, 12, 25).atTime(18, 0),
                        Priority.MEDIUM, false),
                task(2, "昨天到期", NOW.minusDays(1), Priority.MEDIUM, false),
                task(3, "以后到期", NOW.plusDays(2), Priority.MEDIUM, false));
        TaskAgent agent = new TaskAgent(service);

        TaskAgent.Plan todayPlan = agent.propose("把今天到期的任务推迟到明天");
        assertTrue(todayPlan.isExecutable());
        assertEquals(new HashSet<Integer>(Arrays.asList(1, 2)),
                new HashSet<Integer>(todayPlan.getTargetIds()));
        assertEquals(LocalDate.of(2026, 12, 26).atTime(23, 59),
                todayPlan.getDueAt());

        TaskAgent.Plan defaultSelection = agent.propose("把任务推迟到今天");
        assertTrue(defaultSelection.isExecutable());
        assertEquals(new HashSet<Integer>(Arrays.asList(1, 2, 3)),
                new HashSet<Integer>(defaultSelection.getTargetIds()));
        assertEquals(LocalDate.of(2026, 12, 25).atTime(23, 59),
                defaultSelection.getDueAt());
    }

    @Test
    void unsupportedQualifiersFailClosedInsteadOfWideningTheSelection() throws Exception {
        service = serviceWith(
                task(1, "高优先任务", NOW.plusDays(1), Priority.HIGH, false),
                task(2, "论文任务", NOW.plusDays(1), Priority.LOW, false, "论文"));
        TaskAgent agent = new TaskAgent(service);
        final List<TaskChangeSet> events = new ArrayList<TaskChangeSet>();
        service.addChangeListener(new TaskChangeListener() {
            @Override
            public void onTasksChanged(TaskChangeSet changes) {
                events.add(changes);
            }
        });
        List<Task> before = new ArrayList<Task>(service.getAllTasks());

        TaskAgent.Plan priorityQualifier = agent.propose("删除高优先级的任务");
        assertFalse(priorityQualifier.isExecutable());
        TaskAgent.Plan dateQualifier = agent.propose("把明天到期的任务推迟到后天");
        assertFalse(dateQualifier.isExecutable());
        TaskAgent.Plan malformedTag = agent.propose("给 # 论文 的任务加标签 #重要");
        assertFalse(malformedTag.isExecutable());
        assertTrue(malformedTag.getMessage().contains("选择条件"));

        assertEquals(before, service.getAllTasks());
        assertEquals(0, events.size());
    }

    @Test
    void priorityCanBeWrittenAfterThePriorityWord() throws Exception {
        service = serviceWith(
                task(1, "低", NOW.plusDays(1), Priority.LOW, false),
                task(2, "中", NOW.plusDays(1), Priority.MEDIUM, false));
        TaskAgent agent = new TaskAgent(service);

        TaskAgent.Plan plan = agent.propose("把优先级设为高");

        assertTrue(plan.isExecutable());
        assertEquals(TaskAgent.Action.SET_PRIORITY, plan.getAction());
        assertEquals(Priority.HIGH, plan.getPriority());
        assertEquals(new HashSet<Integer>(Arrays.asList(1, 2)),
                new HashSet<Integer>(plan.getTargetIds()));
    }

    @Test
    void completionSynonymsAreNeverTreatedAsTheCompleteAction() throws Exception {
        service = serviceWith(
                task(1, "尚未完成的任务", NOW.plusDays(1), Priority.MEDIUM, false));
        TaskAgent agent = new TaskAgent(service);

        assertEquals(TaskAgent.Action.NONE,
                agent.propose("查看没有完成任务").getAction());
        assertEquals(TaskAgent.Action.NONE,
                agent.propose("查看没完成任务").getAction());
        assertEquals(TaskAgent.Action.NONE,
                agent.propose("显示还没完成任务").getAction());
    }

    @Test
    void argumentOnlyCommandsKeepTheDefaultUnfinishedSelection() throws Exception {
        service = serviceWith(
                task(1, "甲", NOW.plusDays(2), Priority.LOW, false),
                task(2, "乙", NOW.plusDays(3), Priority.LOW, false),
                task(3, "已经完成", NOW.minusDays(1), Priority.LOW, true));
        TaskAgent agent = new TaskAgent(service);
        final Set<Integer> unfinished = new HashSet<Integer>(Arrays.asList(1, 2));
        final LocalDateTime tomorrow = LocalDate.of(2026, 12, 26).atTime(23, 59);

        for (String command : Arrays.asList("推迟到明天", "改到明天",
                "把截止时间改到明天", "截止时间改到明天", "把截止时间设为明天")) {
            TaskAgent.Plan plan = agent.propose(command);
            assertTrue(plan.isExecutable(), command + " => " + plan.getMessage());
            assertEquals(TaskAgent.Action.SET_DUE, plan.getAction(), command);
            assertEquals(unfinished, new HashSet<Integer>(plan.getTargetIds()), command);
            assertEquals(tomorrow, plan.getDueAt(), command);
        }

        TaskAgent.Plan priority = agent.propose("设为高优先级");
        assertTrue(priority.isExecutable(), priority.getMessage());
        assertEquals(TaskAgent.Action.SET_PRIORITY, priority.getAction());
        assertEquals(unfinished, new HashSet<Integer>(priority.getTargetIds()));
        assertEquals(Priority.HIGH, priority.getPriority());
    }

    @Test
    void verbFirstSentenceCanUseBulletStyleSelectionThenTimeArgument() throws Exception {
        service = serviceWith(
                task(1, "今天到期", LocalDate.of(2026, 12, 25).atTime(18, 0),
                        Priority.LOW, false),
                task(2, "以后到期", NOW.plusDays(2), Priority.LOW, false),
                task(3, "已经逾期", NOW.minusDays(1), Priority.LOW, false));
        TaskAgent agent = new TaskAgent(service);

        TaskAgent.Plan today = agent.propose("把今天到期的设为高优先级");
        assertTrue(today.isExecutable(), today.getMessage());
        assertEquals(new HashSet<Integer>(Arrays.asList(1, 3)),
                new HashSet<Integer>(today.getTargetIds()));
        assertEquals(TaskAgent.Action.SET_PRIORITY, today.getAction());

        TaskAgent.Plan overdue = agent.propose("推迟逾期任务到明天");
        assertTrue(overdue.isExecutable(), overdue.getMessage());
        assertEquals(TaskAgent.Action.SET_DUE, overdue.getAction());
        assertEquals(Collections.singletonList(3), overdue.getTargetIds());
        assertEquals(LocalDate.of(2026, 12, 26).atTime(23, 59), overdue.getDueAt());
    }

    @Test
    void commonQualifierWrappersAreAccepted() throws Exception {
        service = serviceWith(
                task(1, "论文任务", NOW.plusDays(1), Priority.LOW, false, "论文"),
                task(2, "学习任务", NOW.plusDays(1), Priority.LOW, false));
        TaskAgent agent = new TaskAgent(service);

        TaskAgent.Plan withTag = agent.propose("把带 #论文 标签的任务设为高优先级");
        assertTrue(withTag.isExecutable(), withTag.getMessage());
        assertEquals(Collections.singletonList(1), withTag.getTargetIds());

        TaskAgent.Plan withCategory = agent.propose("把 @学习 类的任务设为高优先级");
        assertTrue(withCategory.isExecutable(), withCategory.getMessage());
        assertTrue(withCategory.getTargetIds().contains(1));

        TaskAgent.Plan withCategoryWord = agent.propose("把 @学习 分类的任务设为高优先级");
        assertTrue(withCategoryWord.isExecutable(), withCategoryWord.getMessage());
        assertEquals(2, withCategoryWord.getTargetIds().size());

        TaskAgent.Plan addTag = agent.propose("给 #论文 标签的任务加标签 #重要");
        assertTrue(addTag.isExecutable(), addTag.getMessage());
        assertEquals(Collections.singletonList(1), addTag.getTargetIds());

        TaskAgent.Plan setter = agent.propose("把任务设置成高优先级");
        assertTrue(setter.isExecutable(), setter.getMessage());
    }

    @Test
    void selectorWordMaskingKeepsOriginalIndexesAndDoesNotInflateThePlan() throws Exception {
        service = serviceWith(
                task(1, "未完成", NOW.plusDays(1), Priority.LOW, false),
                task(2, "已完成", NOW.minusDays(1), Priority.LOW, true));
        TaskAgent agent = new TaskAgent(service);

        TaskAgent.Plan due = agent.propose("把未完成的任务的截止时间改到明天");
        assertTrue(due.isExecutable(), due.getMessage());
        assertEquals(Collections.singletonList(1), due.getTargetIds());
        assertEquals(LocalDate.of(2026, 12, 26).atTime(23, 59), due.getDueAt());

        TaskAgent.Plan priority = agent.propose("把已完成的任务的优先级设为高");
        assertTrue(priority.isExecutable(), priority.getMessage());
        assertEquals(Collections.singletonList(2), priority.getTargetIds());
        assertEquals(Priority.HIGH, priority.getPriority());

        TaskAgent.Plan shortForm = agent.propose("把未完成的截止时间改到明天");
        assertTrue(shortForm.isExecutable(), shortForm.getMessage());
        assertEquals(Collections.singletonList(1), shortForm.getTargetIds());
    }

    @Test
    void verbFirstTodaySelectorUsesTheTargetSuffixDate() throws Exception {
        service = serviceWith(
                task(1, "今天到期", LocalDate.of(2026, 12, 25).atTime(18, 0),
                        Priority.MEDIUM, false),
                task(2, "已逾期", NOW.minusDays(1), Priority.MEDIUM, false),
                task(3, "以后到期", NOW.plusDays(3), Priority.MEDIUM, false));
        TaskAgent agent = new TaskAgent(service);
        final Set<Integer> todayCandidates =
                new HashSet<Integer>(Arrays.asList(1, 2));
        final LocalDateTime tomorrow = LocalDate.of(2026, 12, 26).atTime(23, 59);

        for (String command : Arrays.asList(
                "推迟今天到期的到明天",
                "推迟今天到期到明天",
                "推迟今天到明天",
                "延期今天到期的到明天",
                "推迟今天到期的任务到明天",
                "推迟今天到期任务到明天")) {
            TaskAgent.Plan plan = agent.propose(command);
            assertTrue(plan.isExecutable(), command + " => " + plan.getMessage());
            assertEquals(TaskAgent.Action.SET_DUE, plan.getAction(), command);
            assertEquals(todayCandidates, new HashSet<Integer>(plan.getTargetIds()), command);
            assertEquals(tomorrow, plan.getDueAt(), command);
        }
        TaskAgent.Plan afternoon = agent.propose("推迟今天到期的到明天下午3点");
        assertTrue(afternoon.isExecutable(), afternoon.getMessage());
        assertEquals(todayCandidates, new HashSet<Integer>(afternoon.getTargetIds()));
        assertEquals(LocalDate.of(2026, 12, 26).atTime(15, 0), afternoon.getDueAt());
    }

    @Test
    void verbFirstGenericObjectFallsBackToDefaultUnfinishedSelection() throws Exception {
        service = serviceWith(
                task(1, "甲", NOW.plusDays(1), Priority.MEDIUM, false),
                task(2, "乙", NOW.plusDays(2), Priority.MEDIUM, false),
                task(3, "已完成", NOW.minusDays(1), Priority.MEDIUM, true));
        TaskAgent agent = new TaskAgent(service);
        final Set<Integer> unfinished =
                new HashSet<Integer>(Arrays.asList(1, 2));

        for (String command : Arrays.asList(
                "推迟任务到明天", "推迟这些任务到明天", "推迟这个任务到明天")) {
            TaskAgent.Plan plan = agent.propose(command);
            assertTrue(plan.isExecutable(), command + " => " + plan.getMessage());
            assertEquals(TaskAgent.Action.SET_DUE, plan.getAction(), command);
            assertEquals(unfinished, new HashSet<Integer>(plan.getTargetIds()), command);
            assertEquals(LocalDate.of(2026, 12, 26).atTime(23, 59), plan.getDueAt());
        }
    }

    @Test
    void priorityAndTagActionsRejectTrailingSelectorConditions() throws Exception {
        service = serviceWith(
                task(1, "论文任务", NOW.plusDays(1), Priority.LOW, false, "论文"),
                task(2, "普通任务", NOW.plusDays(1), Priority.LOW, false));
        TaskAgent agent = new TaskAgent(service);

        for (String command : Arrays.asList(
                "把优先级设为高 #论文",
                "把优先级设为高，只对 #论文 的任务",
                "把任务设为高优先级，仅限逾期",
                "给任务加标签 #重要，只给 #论文")) {
            TaskAgent.Plan plan = agent.propose(command);
            assertFalse(plan.isExecutable(), command + " => " + plan.getMessage());
            assertTrue(plan.getMessage().contains("选择条件"), command);
        }
    }

    @Test
    void dueActionRejectsTrailingScopeAndUnsupportedTemporalQualifiers() throws Exception {
        service = serviceWith(
                task(1, "论文任务", LocalDate.of(2026, 12, 25).atTime(18, 0),
                        Priority.MEDIUM, false, "论文"),
                task(2, "普通任务", NOW.plusDays(2), Priority.MEDIUM, false),
                task(3, "已完成", NOW.minusDays(1), Priority.MEDIUM, true));
        TaskAgent agent = new TaskAgent(service);

        for (String command : Arrays.asList(
                "推迟到明天，只对 #论文",
                "推迟到明天，只对逾期",
                "推迟到明天，只给已完成任务",
                "推迟到明天，仅限今天到期",
                "推迟到明天 #论文",
                "推迟今天到期的到明天，只对 #论文",
                "推迟下周的到明天",
                "推迟下个月的到明天",
                "推迟到明天，只给学习类",
                "推迟到明天中优先级")) {
            TaskAgent.Plan plan = agent.propose(command);
            assertFalse(plan.isExecutable(), command + " => " + plan.getMessage());
        }
    }

    @Test
    void categoryScopeAfterPriorityArgumentIsRejected() throws Exception {
        Task study = task(1, "学习任务", NOW.plusDays(1), Priority.LOW, false);
        Task work = task(2, "工作任务", NOW.plusDays(1), Priority.LOW, false)
                .toBuilder().category("工作").build();
        service = new TaskService(new InMemoryTaskRepository().seed(
                Arrays.asList(study, work)), fixedClock());
        TaskAgent agent = new TaskAgent(service);

        for (String command : Arrays.asList(
                "把任务设为高优先级，只给学习类",
                "把优先级设为高，只给学习类",
                "把任务设为高优先级，只给工作分类")) {
            TaskAgent.Plan plan = agent.propose(command);
            assertFalse(plan.isExecutable(), command + " => " + plan.getMessage());
            assertTrue(plan.getMessage().contains("选择条件"), command);
        }
    }

    private static Clock fixedClock() {
        return Clock.fixed(NOW.atZone(ZONE).toInstant(), ZONE);
    }

    private TaskService serviceWith(Task... tasks) throws Exception {
        service = new TaskService(new InMemoryTaskRepository().seed(Arrays.asList(tasks)),
                Clock.fixed(NOW.atZone(ZONE).toInstant(), ZONE));
        return service;
    }

    private static Task task(int id, String title, LocalDateTime dueAt,
                             Priority priority, boolean completed, String... tags) {
        Task.Builder builder = new Task.Builder(id).title(title)
                .dueAt(dueAt).priority(priority).category("学习")
                .tags(Arrays.asList(tags)).recurrence(Recurrence.NONE)
                .createdAt(NOW.minusDays(3));
        if (completed) {
            builder.completed(true).completedAt(NOW.minusDays(1));
        }
        return builder.build();
    }
}
