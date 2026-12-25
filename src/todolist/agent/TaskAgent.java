package todolist.agent;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import todolist.exception.TaskValidationException;
import todolist.model.Priority;
import todolist.model.Task;
import todolist.model.TaskDetails;
import todolist.model.TaskValidator;
import todolist.service.FocusPlanner;
import todolist.service.FocusScore;
import todolist.service.TaskService;
import todolist.smart.NaturalLanguageParser;
import todolist.smart.ParsedInput;

/**
 * 离线规则任务管家：把有限语法的一句中文整理指令变成可确认的计划，再通过
 * v2.2 的批量 API 执行。计划阶段绝不修改任务，不调用网络、模型或外部进程。
 */
public final class TaskAgent {

    public enum Action {
        SET_DUE, SET_PRIORITY, ADD_TAG, COMPLETE, DELETE, SUGGEST, NONE
    }

    /** 给界面展示、给测试断言的不可变计划。 */
    public static final class Plan {
        private final Action action;
        private final String message;
        private final boolean executable;
        private final List<Integer> targetIds;
        private final LocalDateTime dueAt;
        private final Priority priority;
        private final String tag;

        private Plan(Action action, String message, boolean executable,
                     List<Integer> targetIds, LocalDateTime dueAt,
                     Priority priority, String tag) {
            this.action = action == null ? Action.NONE : action;
            this.message = message == null ? "" : message;
            this.executable = executable;
            this.targetIds = Collections.unmodifiableList(new ArrayList<Integer>(
                    targetIds == null ? Collections.<Integer>emptyList() : targetIds));
            this.dueAt = dueAt;
            this.priority = priority;
            this.tag = tag;
        }

        public Action getAction() {
            return action;
        }

        public String getMessage() {
            return message;
        }

        public boolean isExecutable() {
            return executable;
        }

        public List<Integer> getTargetIds() {
            return targetIds;
        }

        public LocalDateTime getDueAt() {
            return dueAt;
        }

        public Priority getPriority() {
            return priority;
        }

        public String getTag() {
            return tag;
        }
    }

    private static final String[] DELETE_PHRASES = {
            "删除", "删掉", "移入回收站", "移到回收站", "移至回收站", "清理", "清空"
    };
    private static final String[] ADD_TAG_PHRASES = {
            "加标签", "添加标签", "加上标签", "贴上标签", "贴标签", "加个标签", "添标签"
    };
    private static final String[] DUE_PHRASES = {
            "推迟", "延期", "改到", "改期", "截止时间", "截止到", "设置截止", "延后"
    };
    private static final String[] PRIORITY_SETTERS = {
            "设为", "设成", "改成", "改为", "设置为", "调整为", "调整成",
            "定为", "调成", "调到", "调整到", "设置成", "设定为", "设定成", "调为"
    };
    private static final String[] ADVICE_WORDS = {"先做", "建议", "推荐"};
    private static final String[] SELECTOR_FILLERS = {
            "请帮我", "帮我", "帮忙", "麻烦", "请", "我", "把", "将", "给", "对",
            "标记为", "标为", "标记", "一下", "这些", "那些", "这个", "那个",
            "所有", "全部", "优先级", "任务", "待办事项", "事项", "的", "了", "都", "也",
            "里面", "其中", "这", "那", "中", "里", "带", "有", "标签", "分类", "类"
    };
    private static final Pattern TAG_TOKEN =
            Pattern.compile("#([\\p{L}\\p{N}_-]+)");
    private static final Pattern AT_CATEGORY =
            Pattern.compile("@([\\p{L}\\p{N}_-]+)");
    private static final Pattern WORD_CATEGORY =
            Pattern.compile("(工作|学习|生活|其他)(?:类|分类)");
    private static final Pattern OVERDUE_POSITIVE =
            Pattern.compile("(?<!未)(?<!没有)逾期");
    private static final Pattern COMPLETE_ACTION =
            Pattern.compile("(?<![未已])完成(?!的|过)");
    private static final DateTimeFormatter PLAN_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final TaskService service;
    private final NaturalLanguageParser parser;

    public TaskAgent(TaskService service) {
        if (service == null) {
            throw new IllegalArgumentException("service 不能为空");
        }
        this.service = service;
        this.parser = new NaturalLanguageParser(service.getClock());
    }

    /**
     * 只读生成计划：不写入任务、不记撤销，也不触发事件。
     */
    public Plan propose(String rawInput) {
        String input = rawInput == null ? "" : rawInput.trim();
        if (input.isEmpty()) {
            return textOnly("请先输入一句整理指令。\n" + examples());
        }
        List<ActionHit> hits = actionHits(input);
        if (hits.isEmpty()) {
            if (containsAny(input, ADVICE_WORDS)) {
                return advice();
            }
            return textOnly("这句话还没有被理解。一次只做一种操作，例如：\n"
                    + examples());
        }
        if (hits.size() > 1) {
            return textOnly("一次只能执行一种操作，请拆成两条指令，例如：\n"
                    + examples());
        }
        ActionHit hit = hits.get(0);
        Action action = hit.action;
        String before = input.substring(0, hit.start);
        String after = input.substring(hit.end);
        String addTagRaw = null;
        if (action == Action.ADD_TAG) {
            Matcher tagMatcher = TAG_TOKEN.matcher(after);
            if (tagMatcher.find()) {
                addTagRaw = tagMatcher.group(1);
            }
            if (addTagRaw == null) {
                return textOnly("要添加什么标签？请用 #标签 写清楚，例如："
                        + "给 #论文 的任务加标签 #重要");
            }
        }

        LocalDateTime dueAt = null;
        Priority priority = null;
        String tag = null;
        if (action == Action.SET_PRIORITY) {
            if (after.contains("高")) {
                priority = Priority.HIGH;
            } else if (after.contains("中")) {
                priority = Priority.MEDIUM;
            } else if (after.contains("低")) {
                priority = Priority.LOW;
            } else {
                return textOnly("请说明要设成高、中还是低优先级，例如："
                        + "把 #论文 的任务设为高优先级");
            }
        } else if (action == Action.ADD_TAG) {
            try {
                List<String> normalized = TaskValidator.normalizeTags(
                        Collections.singletonList(addTagRaw));
                if (normalized.isEmpty()) {
                    return textOnly("标签不能为空。");
                }
                tag = normalized.get(0);
            } catch (TaskValidationException e) {
                return textOnly("标签不合法：" + e.getMessage());
            }
        }

        Selection selection;
        try {
            if (action == Action.SET_DUE) {
                Selection beforeSelection = parseSelection(before);
                DueChoice dueChoice = findDueChoice(after);
                if (dueChoice == null) {
                    return textOnly("没有从指令里识别到截止时间。请写清楚，例如："
                            + "把逾期任务推迟到明天下午3点");
                }
                selection = beforeSelection.explicit
                        ? beforeSelection : dueChoice.selection;
                dueAt = dueChoice.dueAt;
            } else {
                selection = chooseSelection(action, before, after);
            }
        } catch (IllegalArgumentException invalid) {
            return textOnly(invalid.getMessage());
        }

        LocalDateTime now = LocalDateTime.now(service.getClock());
        List<Task> candidates = new ArrayList<Task>();
        for (Task task : service.getAllTasks()) {
            if (selection.accept(task, now)) {
                candidates.add(task);
            }
        }
        List<Task> targets = filterTargets(action, candidates, dueAt, priority, tag);
        if (targets.isEmpty()) {
            String message = "没有找到需要处理的" + selection.label() + "。"
                    + "（可能是没有匹配任务，或它们已经处于目标状态）";
            return new Plan(action, message, false, null, dueAt, priority, tag);
        }

        String summary = summarize(action, selection, targets.size(), dueAt, priority, tag);
        String msg = buildPlanMessage(summary, targets, action);
        return new Plan(action, msg, true, idsOf(targets), dueAt, priority, tag);
    }

    /**
     * 执行一个可执行计划。全部通过 TaskService 的批量 API 完成；一次执行只产生
     * 一个 TaskChangeSet 与一条撤销记录。
     */
    public int execute(Plan plan) throws TaskValidationException {
        if (plan == null || !plan.isExecutable()) {
            throw new TaskValidationException("当前没有可执行的计划，请先生成计划。");
        }
        switch (plan.getAction()) {
            case SET_DUE:
                return service.setDueAtForTasks(plan.getTargetIds(), plan.getDueAt());
            case SET_PRIORITY:
                return service.setPriorityForTasks(plan.getTargetIds(), plan.getPriority());
            case ADD_TAG:
                return service.addTagToTasks(plan.getTargetIds(), plan.getTag());
            case COMPLETE:
                return service.completeTasks(plan.getTargetIds());
            case DELETE:
                return service.deleteTasks(plan.getTargetIds());
            default:
                throw new TaskValidationException("这类计划是只读的，不能执行。");
        }
    }

    private Plan advice() {
        List<FocusScore> ranked = FocusPlanner.rank(service.getAllTasks(),
                LocalDateTime.now(service.getClock()));
        if (ranked.isEmpty()) {
            return new Plan(Action.SUGGEST,
                    "今天没有到期或逾期的任务。可以继续输入整理指令，例如："
                            + "把逾期任务推迟到明天", false, null, null, null, null);
        }
        StringBuilder message = new StringBuilder("建议先做：\n");
        int limit = Math.min(3, ranked.size());
        for (int i = 0; i < limit; i++) {
            FocusScore score = ranked.get(i);
            message.append(i + 1).append(". ").append(score.getTask().getTitle())
                    .append("（").append(score.getScore()).append(" 分");
            if (!score.getReason().isEmpty()) {
                message.append("：").append(score.getReason());
            }
            message.append("）\n");
        }
        message.append("\n这是只读建议，不会修改任务。也可以让我：把逾期任务推迟到明天");
        return new Plan(Action.SUGGEST, message.toString(), false, null, null, null, null);
    }

    private Plan textOnly(String message) {
        return new Plan(Action.NONE, message, false, null, null, null, null);
    }

    /**
     * 只在屏蔽掉 #标签/@分类 内容后的文本上找动作词，避免标签名中的“删除”等
     * 被误当动词；“未完成/已完成”和“完成的任务”不会被当作完成动作。
     */
    private static List<ActionHit> actionHits(String input) {
        String masked = maskSelectorWords(maskProtected(input));
        List<ActionHit> hits = new ArrayList<ActionHit>();
        addHit(hits, firstPhraseHit(masked, DELETE_PHRASES, Action.DELETE));
        addHit(hits, firstPhraseHit(masked, ADD_TAG_PHRASES, Action.ADD_TAG));
        if (masked.contains("优先级")) {
            addHit(hits, firstPhraseHit(masked, PRIORITY_SETTERS, Action.SET_PRIORITY));
        }
        addHit(hits, firstPhraseHit(masked, DUE_PHRASES, Action.SET_DUE));
        Matcher complete = COMPLETE_ACTION.matcher(masked);
        if (complete.find()) {
            hits.add(new ActionHit(Action.COMPLETE, complete.start(), complete.end()));
        }
        Collections.sort(hits, new Comparator<ActionHit>() {
            @Override
            public int compare(ActionHit a, ActionHit b) {
                return Integer.compare(a.start, b.start);
            }
        });
        return hits;
    }

    private static String maskSelectorWords(String input) {
        char[] chars = input.toCharArray();
        for (String word : new String[]{"没有完成", "未完成", "没完成",
                "已完成", "完成的", "完成过"}) {
            int from = 0;
            while (true) {
                int index = input.indexOf(word, from);
                if (index < 0) {
                    break;
                }
                blank(chars, index, index + word.length());
                from = index + word.length();
            }
        }
        return new String(chars);
    }

    /**
     * 选择条件不从动作参数里误取：优先级/加标签的选择条件只可能位于动作前；
     * 完成/删除先取动作前显式选择条件，否则取动作后的对象；截止时间先看动作前，
     * 再从“推迟逾期任务到明天”这类动作后对象中剥出真正的选择前缀。
     */
    private Selection chooseSelection(Action action, String before, String after) {
        Selection beforeSelection = parseSelection(before);
        if (action == Action.ADD_TAG || action == Action.SET_PRIORITY) {
            requireNoExtraAfterArgument(action, after);
            return beforeSelection;
        }
        if (beforeSelection.explicit) {
            return beforeSelection;
        }
        return parseSelection(after);
    }

    /**
     * 句子中动作后的参数已经结束（例如“设为高优先级”）：若参数后还夹着
     * 选择条件（“，只给 #论文”/“，仅限逾期”），宁可拒绝也不能忽略它。
     */
    private static void requireNoExtraAfterArgument(Action action, String after) {
        if (action == Action.SET_PRIORITY) {
            if (containsScopeSignal(after)) {
                throw invalidSelection(after);
            }
            return;
        }
        Matcher tagMatcher = TAG_TOKEN.matcher(after);
        if (!tagMatcher.find()) {
            return;
        }
        String rest = after.substring(0, tagMatcher.start()) + " "
                + after.substring(tagMatcher.end());
        String left = rest.replaceAll("[\\s，,。.、；;：:!?！？()（）]", "");
        if (!left.isEmpty() || containsScopeSignal(rest)) {
            throw invalidSelection(after);
        }
    }

    /**
     * 截止时间动作的“选择条件 + 时间参数”解析：
     * 从后往前找最短、可解析成时间的后缀；此前缀必须能被 parseSelection 完整解释。
     * 例如“今天到期的到明天” → 选择今天到期，时间明天；“任务到明天” → 默认未完成；
     * “改到明天” → 默认未完成。带未支持限定词（“明天到期的任务到后天”）失败关闭。
     */
    private DueChoice findDueChoice(String after) {
        for (int i = after.length() - 1; i >= 1; i--) {
            String suffix = after.substring(i);
            if (suffix.trim().isEmpty()) {
                continue;
            }
            if (!isPureDueSuffix(suffix)) {
                continue;
            }
            LocalDateTime due = parser.parse(suffix).toTaskDetails().getDueAt();
            String prefix = stripTrailingConnectors(after.substring(0, i));
            try {
                return new DueChoice(parseSelection(prefix), due);
            } catch (IllegalArgumentException ignored) {
                // 这个边界不是可完整解释的选择条件，继续更短的前缀
            }
        }
        if (hasObjectCue(after)) {
            throw invalidSelection(after);
        }
        if (!isPureDueSuffix(after)) {
            if (parser.parse(after).toTaskDetails().getDueAt() != null) {
                throw invalidSelection(after);
            }
            return null;
        }
        return new DueChoice(Selection.defaultUnfinished(),
                parser.parse(after).toTaskDetails().getDueAt());
    }

    /**
     * 时间后缀里不能顺带别的信息。NaturalLanguageParser 会把不认识的文字留在
     * title 里：只允许连接词/重复的截止动作词/常见时间词被剥掉后完全为空，
     * 防止“明天，只对 #论文”“下周的到明天”被解析为“明天”后静默丢条件。
     */
    private boolean isPureDueSuffix(String suffix) {
        ParsedInput parsed = parser.parse(suffix);
        if (parsed.getDueAt() == null || suffix.contains("优先")
                || !parsed.getTags().isEmpty()
                || parsed.getPriority() != Priority.MEDIUM
                || parsed.getRecurrence() != todolist.model.Recurrence.NONE
                || parsed.getEstimatedMinutes() != 0
                || !"其他".equals(parsed.getCategory())
                || AT_CATEGORY.matcher(suffix).find()) {
            return false;
        }
        String residue = parsed.getTitle();
        for (String phrase : DUE_PHRASES) {
            residue = residue.replace(phrase, " ");
        }
        String[] allowed = {"设置", "设定", "设为", "设成", "改为", "改成",
                "调整为", "调整成", "定为", "调成", "调到", "调整到",
                "时间", "截止", "到", "至", "为", "于", "在", "前"};
        for (String word : allowed) {
            residue = residue.replace(word, " ");
        }
        residue = residue.replaceAll("[\\s，,。.、；;：:!?！？()（）]", "");
        return residue.isEmpty();
    }

    private static String stripTrailingConnectors(String text) {
        String value = text.trim();
        while (value.endsWith("到") || value.endsWith("至") || value.endsWith("为")
                || value.endsWith("在") || value.endsWith("于")) {
            value = value.substring(0, value.length() - 1).trim();
        }
        return value;
    }

    private static boolean hasObjectCue(String text) {
        return text.contains("任务") || text.contains("待办") || text.contains("事项")
                || TAG_TOKEN.matcher(text).find() || AT_CATEGORY.matcher(text).find()
                || WORD_CATEGORY.matcher(text).find()
                || text.contains("逾期") || text.contains("已完成") || text.contains("未完成")
                || text.contains("所有") || text.contains("全部") || text.contains("优先级")
                || text.contains("今天") || text.contains("今日") || text.contains("到期");
    }

    private static boolean containsScopeSignal(String text) {
        return text.contains("任务") || text.contains("待办") || text.contains("事项")
                || TAG_TOKEN.matcher(text).find() || AT_CATEGORY.matcher(text).find()
                || WORD_CATEGORY.matcher(text).find()
                || text.contains("逾期") || text.contains("已完成") || text.contains("未完成")
                || text.contains("所有") || text.contains("全部")
                || text.contains("今天") || text.contains("今日") || text.contains("到期")
                || text.contains("工作") || text.contains("学习")
                || text.contains("生活") || text.contains("其他");
    }

    /**
     * 识别且校验选择条件。识别后必须把剩余文本中所有“任务/的/把/给”等填充词剥掉；
     * 还有残余（例如高优先级、明天到期、坏的 # 标签）就失败，绝不静默放宽到未完成任务。
     */
    private static Selection parseSelection(String text) {
        String residual = text;
        Matcher tagMatcher = TAG_TOKEN.matcher(residual);
        if (tagMatcher.find()) {
            Selection selection = Selection.of(Selection.Kind.TAG,
                    tagMatcher.group(1).toLowerCase(Locale.ROOT));
            residual = removeSpan(residual, tagMatcher.start(), tagMatcher.end());
            requireOnlyFillers(residual, text);
            return selection;
        }
        Matcher atCategory = AT_CATEGORY.matcher(residual);
        if (atCategory.find()) {
            Selection selection = Selection.of(Selection.Kind.CATEGORY,
                    atCategory.group(1));
            residual = removeSpan(residual, atCategory.start(), atCategory.end());
            requireOnlyFillers(residual, text);
            return selection;
        }
        Matcher wordCategory = WORD_CATEGORY.matcher(residual);
        if (wordCategory.find()) {
            Selection selection = Selection.of(Selection.Kind.CATEGORY,
                    wordCategory.group(1));
            residual = removeSpan(residual, wordCategory.start(), wordCategory.end());
            requireOnlyFillers(residual, text);
            return selection;
        }
        for (String unfinished : new String[]{"没有完成", "未完成", "没完成", "待办"}) {
            if (residual.contains(unfinished)) {
                residual = residual.replace(unfinished, " ");
                requireOnlyFillers(residual, text);
                return Selection.of(Selection.Kind.UNFINISHED, "");
            }
        }
        if (residual.contains("已完成") || residual.contains("完成的")
                || residual.contains("完成过")) {
            residual = residual.replace("已完成", " ")
                    .replace("完成的", " ").replace("完成过", " ");
            requireOnlyFillers(residual, text);
            return Selection.of(Selection.Kind.COMPLETED, "");
        }
        Matcher overdue = OVERDUE_POSITIVE.matcher(residual);
        if (overdue.find()) {
            residual = overdue.replaceAll(" ");
            requireOnlyFillers(residual, text);
            return Selection.of(Selection.Kind.OVERDUE, "");
        }
        if (residual.contains("今天到期") || residual.contains("今日到期")) {
            residual = residual.replace("今天到期", " ").replace("今日到期", " ");
            requireOnlyFillers(residual, text);
            return Selection.of(Selection.Kind.TODAY, "");
        }
        if (residual.contains("今天") || residual.contains("今日")) {
            residual = residual.replace("今天", " ").replace("今日", " ");
            requireOnlyFillers(residual, text);
            return Selection.of(Selection.Kind.TODAY, "");
        }
        if (residual.contains("所有") || residual.contains("全部")) {
            residual = residual.replace("所有", " ").replace("全部", " ");
            requireOnlyFillers(residual, text);
            return Selection.of(Selection.Kind.ALL, "");
        }
        requireOnlyFillers(residual, text);
        return Selection.defaultUnfinished();
    }

    private static void requireOnlyFillers(String residual, String original) {
        String rest = residual;
        for (String filler : SELECTOR_FILLERS) {
            rest = rest.replace(filler, " ");
        }
        rest = rest.replaceAll("[\\s，,。.、；;：:!?！？()（）]", "");
        if (!rest.isEmpty()) {
            throw invalidSelection(original);
        }
    }

    private static IllegalArgumentException invalidSelection(String original) {
        String shown = original == null ? "" : original.trim();
        if (shown.length() > 28) {
            shown = shown.substring(0, 25) + "...";
        }
        return new IllegalArgumentException(
                "还不能理解选择条件“" + shown
                        + "”。请用逾期、今天到期、待办、已完成、#标签、@分类或所有任务；"
                        + "也可以直接说“任务”（默认未完成）。");
    }

    private static String maskProtected(String input) {
        char[] chars = input.toCharArray();
        Matcher tags = TAG_TOKEN.matcher(input);
        while (tags.find()) {
            blank(chars, tags.start(), tags.end());
        }
        Matcher categories = AT_CATEGORY.matcher(input);
        while (categories.find()) {
            blank(chars, categories.start(), categories.end());
        }
        return new String(chars);
    }

    private static void blank(char[] chars, int start, int end) {
        for (int i = start; i < end; i++) {
            chars[i] = ' ';
        }
    }

    private static String removeSpan(String text, int start, int end) {
        return text.substring(0, start) + " " + text.substring(end);
    }

    private static ActionHit firstPhraseHit(String text, String[] phrases, Action action) {
        int bestStart = -1;
        int bestLength = 0;
        for (String phrase : phrases) {
            int index = text.indexOf(phrase);
            if (index >= 0 && (bestStart < 0 || index < bestStart
                    || (index == bestStart && phrase.length() > bestLength))) {
                bestStart = index;
                bestLength = phrase.length();
            }
        }
        return bestStart < 0 ? null : new ActionHit(action, bestStart, bestStart + bestLength);
    }

    private static void addHit(List<ActionHit> hits, ActionHit hit) {
        if (hit != null) {
            hits.add(hit);
        }
    }

    private static final class ActionHit {
        final Action action;
        final int start;
        final int end;

        ActionHit(Action action, int start, int end) {
            this.action = action;
            this.start = start;
            this.end = end;
        }
    }

    private static final class DueChoice {
        final Selection selection;
        final LocalDateTime dueAt;

        DueChoice(Selection selection, LocalDateTime dueAt) {
            this.selection = selection;
            this.dueAt = dueAt;
        }
    }

    private static List<Task> filterTargets(Action action, List<Task> candidates,
                                             LocalDateTime dueAt, Priority priority,
                                             String tag) {
        List<Task> targets = new ArrayList<Task>();
        for (Task task : candidates) {
            boolean include;
            switch (action) {
                case SET_DUE:
                    include = !Objects.equals(task.getDueAt(), dueAt);
                    break;
                case SET_PRIORITY:
                    include = task.getPriority() != priority;
                    break;
                case ADD_TAG:
                    include = !task.getTags().contains(tag);
                    break;
                case COMPLETE:
                    include = !task.isCompleted();
                    break;
                case DELETE:
                default:
                    include = true;
                    break;
            }
            if (include) {
                targets.add(task);
            }
        }
        return targets;
    }

    private static String summarize(Action action, Selection selection, int count,
                                     LocalDateTime dueAt, Priority priority, String tag) {
        switch (action) {
            case SET_DUE:
                return "把 " + count + " 项" + selection.label() + "改到 "
                        + dueAt.format(PLAN_TIME);
            case SET_PRIORITY:
                return "把 " + count + " 项" + selection.label() + "设为"
                        + priority.getLabel() + "优先级";
            case ADD_TAG:
                return "给 " + count + " 项" + selection.label() + "添加标签 #" + tag;
            case COMPLETE:
                return "完成 " + count + " 项" + selection.label();
            case DELETE:
                return "把 " + count + " 项" + selection.label() + "移入回收站";
            default:
                return "处理 " + count + " 项任务";
        }
    }

    private static String buildPlanMessage(String summary, List<Task> targets,
                                            Action action) {
        StringBuilder sb = new StringBuilder("计划：").append(summary);
        sb.append("\n\n将修改 ").append(targets.size()).append(" 项任务：");
        int limit = Math.min(5, targets.size());
        for (int i = 0; i < limit; i++) {
            sb.append("\n  · ").append(targets.get(i).getTitle());
        }
        if (targets.size() > limit) {
            sb.append("\n  …以及另外 ").append(targets.size() - limit).append(" 项");
        }
        if (action == Action.DELETE) {
            sb.append("\n\n删除是移入回收站，可在主窗口撤销或从回收站恢复。");
        } else {
            sb.append("\n\n确认执行后，若有修改会写入一条撤销记录，可在主窗口撤销。");
        }
        return sb.toString();
    }

    private static List<Integer> idsOf(List<Task> tasks) {
        List<Integer> ids = new ArrayList<Integer>();
        for (Task task : tasks) {
            ids.add(Integer.valueOf(task.getId()));
        }
        return ids;
    }

    private static boolean containsAny(String text, String[] phrases) {
        for (String phrase : phrases) {
            if (text.contains(phrase)) {
                return true;
            }
        }
        return false;
    }

    private static int firstIndexOfAny(String text, String[] phrases) {
        int found = -1;
        for (String phrase : phrases) {
            int index = text.indexOf(phrase);
            if (index >= 0 && (found < 0 || index < found)) {
                found = index;
            }
        }
        return found;
    }

    private String examples() {
        return "· 把逾期任务推迟到明天\n"
                + "· 完成今天到期的任务\n"
                + "· 给 #论文 的任务加标签 #重要\n"
                + "· 把 #论文 的任务设为高优先级\n"
                + "· 删除已完成的任务\n"
                + "· 今天先做什么？";
    }

    private static final class Selection {
        enum Kind { TAG, CATEGORY, OVERDUE, COMPLETED, UNFINISHED, TODAY, ALL }

        final Kind kind;
        final String value;
        final boolean explicit;

        private Selection(Kind kind, String value, boolean explicit) {
            this.kind = kind;
            this.value = value == null ? "" : value;
            this.explicit = explicit;
        }

        static Selection of(Kind kind, String value) {
            return new Selection(kind, value, true);
        }

        static Selection defaultUnfinished() {
            return new Selection(Kind.UNFINISHED, "", false);
        }

        boolean accept(Task task, LocalDateTime now) {
            switch (kind) {
                case TAG:
                    return task.getTags().contains(value);
                case CATEGORY:
                    return task.getCategory().equals(value);
                case OVERDUE:
                    return task.isOverdue(now);
                case COMPLETED:
                    return task.isCompleted();
                case UNFINISHED:
                    return !task.isCompleted();
                case TODAY:
                    return !task.isCompleted() && task.getDueAt() != null
                            && !task.getDueAt().toLocalDate().isAfter(now.toLocalDate());
                case ALL:
                default:
                    return true;
            }
        }

        String label() {
            switch (kind) {
                case TAG:
                    return "带 #" + value + " 标签的任务";
                case CATEGORY:
                    return "分类为 " + value + " 的任务";
                case OVERDUE:
                    return "逾期任务";
                case COMPLETED:
                    return "已完成任务";
                case TODAY:
                    return "今天到期的任务";
                case ALL:
                    return "所有任务";
                case UNFINISHED:
                default:
                    return "未完成任务";
            }
        }
    }
}
