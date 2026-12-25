package todolist.agent;

import java.io.ByteArrayOutputStream;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import todolist.exception.TaskValidationException;
import todolist.model.Priority;
import todolist.model.TaskDetails;
import todolist.model.TaskValidator;
import todolist.storage.JsonUtil;

/**
 * 思考型任务规划：把目标交给用户配置的 OpenAI 兼容模型，得到候选拆解，
 * 再在本地严格校验步骤、估时与时间块。网络请求不直接写任务。
 */
public final class LlmTaskPlanner {

    /** 可注入的 HTTP 传输（测试用 fake，不联网）。 */
    public interface Transport {
        String post(String endpoint, String apiKey, String requestBody) throws IOException;
    }

    /** 可注入的 SSE 流式传输（测试用 fake，不联网）。 */
    public interface StreamTransport {
        void post(String endpoint, String apiKey, String requestBody, StreamHandler handler)
                throws IOException, LlmException;

        /** 可选：关闭当前连接/中断读取。默认实现用于不联网的测试 transport。 */
        default void cancel() {
        }
    }

    /** 一条 SSE data payload（不含 data: 前缀和 [DONE]）。 */
    public interface StreamHandler {
        void onData(String data) throws LlmException;
    }

    /** 流式解析出的用户可见事件。reasoning 不会作为正文展示。 */
    public interface StreamListener {
        void onReasoningDelta(String delta);
        void onSummary(String summary);
        void onStep(TaskBreakdown.Step step);
    }

    private static final int MIN_STEPS = 2;
    private static final int MAX_STEPS = 12;
    private static final int MIN_MINUTES = 10;
    private static final int MAX_MINUTES = 480;
    private static final int MAX_GOAL_LENGTH = 300;
    private static final int MAX_CONSTRAINTS_LENGTH = 300;
    private static final int MAX_STREAM_INPUT_LENGTH = 600;
    /** 600 字输入 + 400 字 detail + 固定前缀后仍须有余量。 */
    private static final int MAX_NOTE_LENGTH = 1200;
    private static final int MAX_HORIZON_DAYS = 60;
    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final String[] WEEKDAYS = {
            "星期一", "星期二", "星期三", "星期四", "星期五", "星期六", "星期日"
    };

    private final LlmSettings settings;
    private final Transport transport;
    private final StreamTransport streamTransport;

    public LlmTaskPlanner(LlmSettings settings) {
        this(settings, new HttpTransport(), new HttpSseTransport());
    }

    public LlmTaskPlanner(LlmSettings settings, Transport transport) {
        this(settings, transport, new HttpSseTransport());
    }

    public LlmTaskPlanner(LlmSettings settings, StreamTransport streamTransport) {
        this(settings, new HttpTransport(), streamTransport);
    }

    public LlmTaskPlanner(LlmSettings settings, Transport transport,
                          StreamTransport streamTransport) {
        this.settings = settings;
        this.transport = transport;
        this.streamTransport = streamTransport;
    }

    public TaskBreakdown plan(String rawGoal, String rawConstraints, LocalDateTime now)
            throws LlmException {
        if (settings == null || !settings.isConfigured()) {
            throw new LlmException("DeepSeek API 尚未配置：请设置环境变量 "
                    + DeepSeekConfig.API_KEY_ENV + " 后重试。");
        }
        String goal = rawGoal == null ? "" : rawGoal.trim();
        String constraints = rawConstraints == null ? "" : rawConstraints.trim();
        if (goal.isEmpty()) {
            throw new LlmException("请先输入一个要拆解的目标。");
        }
        if (goal.length() > MAX_GOAL_LENGTH) {
            throw new LlmException("目标过长，请控制在 300 字以内。");
        }
        if (constraints.length() > MAX_CONSTRAINTS_LENGTH) {
            throw new LlmException("补充要求过长，请控制在 300 字以内。");
        }
        LocalDateTime when = now == null ? LocalDateTime.now() : now;
        Map<String, Object> request = new LinkedHashMap<String, Object>();
        request.put("model", settings.getModel());
        request.put("temperature", Double.valueOf(0.2));
        request.put("stream", Boolean.FALSE);
        List<Object> messages = new ArrayList<Object>();
        messages.add(message("system", systemPrompt(when)));
        messages.add(message("user", "目标：\n" + goal
                + "\n\n补充要求（没有则为空）：\n"
                + (constraints.isEmpty() ? "（无）" : constraints)));
        request.put("messages", messages);

        String raw;
        try {
            raw = transport.post(settings.getEndpoint(), settings.getApiKey(),
                    JsonUtil.write(request));
        } catch (IOException e) {
            throw new LlmException("思考模型请求失败："
                    + (e.getMessage() == null ? "网络错误" : e.getMessage()), e);
        } catch (RuntimeException e) {
            throw new LlmException("思考模型请求失败：" + e.getMessage(), e);
        }
        return parsePlan(LlmCommandClient.extractContent(raw), goal, when);
    }

    /**
     * v2.7 主路径：通过 DeepSeek 的 SSE 流式响应增量读取 NDJSON（每行一个
     * summary/step 对象）。模型一输出完整步骤就通过 listener 通知界面，但只有
     * 流结束后整份计划通过本地校验才返回 TaskBreakdown；不会写任何任务。
     */
    public TaskBreakdown streamPlan(String rawInput, LocalDateTime now, StreamListener listener)
            throws LlmException {
        if (settings == null || !settings.isConfigured()) {
            throw new LlmException("DeepSeek API 尚未配置：请设置环境变量 "
                    + DeepSeekConfig.API_KEY_ENV + " 后重试。");
        }
        String input = rawInput == null ? "" : rawInput.trim();
        if (input.isEmpty()) {
            throw new LlmException("请先输入一个要拆解的目标。");
        }
        if (input.length() > MAX_STREAM_INPUT_LENGTH) {
            throw new LlmException("目标过长，请控制在 600 字以内。");
        }
        LocalDateTime when = now == null ? LocalDateTime.now() : now;
        final StreamListener callbacks = listener == null ? new StreamListener() {
            @Override
            public void onReasoningDelta(String delta) {
            }

            @Override
            public void onSummary(String summary) {
            }

            @Override
            public void onStep(TaskBreakdown.Step step) {
            }
        } : listener;
        Map<String, Object> request = new LinkedHashMap<String, Object>();
        request.put("model", settings.getModel());
        request.put("stream", Boolean.TRUE);
        Map<String, Object> thinking = new LinkedHashMap<String, Object>();
        thinking.put("type", "enabled");
        request.put("thinking", thinking);
        request.put("reasoning_effort", "high");
        List<Object> messages = new ArrayList<Object>();
        messages.add(message("system", streamingSystemPrompt(when)));
        messages.add(message("user", input));
        request.put("messages", messages);

        final StreamingBreakdownParser parser =
                new StreamingBreakdownParser(input, when, callbacks);
        final String[] finishReason = new String[1];
        try {
            streamTransport.post(settings.getEndpoint(), settings.getApiKey(),
                    JsonUtil.write(request), new StreamHandler() {
                        @Override
                        public void onData(String data) throws LlmException {
                            consumeStreamData(data, parser, callbacks, finishReason);
                        }
                    });
        } catch (IOException e) {
            throw new LlmException("DeepSeek 流式请求失败："
                    + (e.getMessage() == null ? "网络错误" : e.getMessage()), e);
        } catch (RuntimeException e) {
            throw new LlmException("DeepSeek 流式请求失败：" + e.getMessage(), e);
        }
        if (finishReason[0] == null) {
            throw new LlmException("DeepSeek 流式响应意外中断，未收到完成标记。");
        }
        if (!"stop".equals(finishReason[0])) {
            throw new LlmException("DeepSeek 未完成输出（finish_reason="
                    + finishReason[0] + "），请重新生成。");
        }
        return parser.finish();
    }

    /** 供界面在关闭窗口时中断正在读取的 SSE 连接，避免后台继续消耗模型 token。 */
    public void cancelStreaming() {
        if (streamTransport != null) {
            streamTransport.cancel();
        }
    }

    private static void consumeStreamData(String data, StreamingBreakdownParser parser,
                                          StreamListener listener, String[] finishReason)
            throws LlmException {
        if (data == null || data.trim().isEmpty() || "[DONE]".equals(data.trim())) {
            return;
        }
        Object parsed;
        try {
            parsed = JsonUtil.parse(data);
        } catch (RuntimeException e) {
            throw new LlmException("DeepSeek 流式响应不是合法 JSON。", e);
        }
        if (!(parsed instanceof Map)) {
            throw new LlmException("DeepSeek 流式响应格式不正确。");
        }
        Map<?, ?> root = (Map<?, ?>) parsed;
        if (root.get("error") != null) {
            throw new LlmException("DeepSeek 返回错误：" + root.get("error"));
        }
        Object choicesValue = root.get("choices");
        if (!(choicesValue instanceof List) || ((List<?>) choicesValue).isEmpty()) {
            return;
        }
        Object first = ((List<?>) choicesValue).get(0);
        if (!(first instanceof Map)) {
            return;
        }
        Map<?, ?> choice = (Map<?, ?>) first;
        Object finish = choice.get("finish_reason");
        if (finish instanceof String && !((String) finish).isEmpty()) {
            finishReason[0] = (String) finish;
        }
        Object deltaValue = choice.get("delta");
        if (!(deltaValue instanceof Map)) {
            return;
        }
        Map<?, ?> delta = (Map<?, ?>) deltaValue;
        Object reasoning = delta.get("reasoning_content");
        if (reasoning instanceof String && !((String) reasoning).isEmpty()) {
            listener.onReasoningDelta((String) reasoning);
        }
        Object content = delta.get("content");
        if (content instanceof String && !((String) content).isEmpty()) {
            parser.accept((String) content);
        }
    }

    static String streamingSystemPrompt(LocalDateTime now) {
        String weekday = WEEKDAYS[now.getDayOfWeek().getValue() - 1];
        String exampleDue = now.toLocalDate().plusDays(1).atTime(9, 30)
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"));
        return "你是 EasyToDo 的思考型任务规划 Agent。把用户给出的一个目标（可同时包含"
                + "截止时间、每天可投入时间等补充要求）拆解为可执行步骤，估算每步分钟数，"
                + "并安排到具体时间块。\n"
                + "当前本地日期时间：" + now.format(DATE_TIME) + "（" + weekday + "）。\n"
                + "只输出 NDJSON：每一行必须是一个完整、独立的 JSON 对象；不要输出数组、"
                + "Markdown 代码围栏、编号、解释或思维链。\n"
                + "第一行必须是：\n"
                + "{\"type\":\"summary\",\"text\":\"一句话规划思路\"}\n"
                + "之后每行一个步骤：\n"
                + "{\"type\":\"step\",\"title\":\"步骤标题\","
                + "\"detail\":\"具体动作和完成标准\",\"estimatedMinutes\":30,"
                + "\"dueAt\":\"" + exampleDue + "\",\"priority\":\"HIGH\","
                + "\"category\":\"学习\"}\n"
                + "硬性要求：\n"
                + "1. 2–10 步，按先后顺序排列；title 为动词开头的一件可执行事项，"
                + "不超过 30 字；detail 写清动作和完成标准，不超过 120 字。\n"
                + "2. estimatedMinutes 是 10–180 的整数；dueAt 是时间块的结束时刻，"
                + "格式 yyyy-MM-ddTHH:mm（本地时间）。每步的开始时刻 = dueAt 减 estimatedMinutes。\n"
                + "3. 所有时间块必须在当前时间之后；后一步的开始不得早于前一步的结束，"
                + "时间不得重叠；所有 dueAt 必须在未来 60 天内，尽量安排在 08:00–22:30。\n"
                + "4. 用户的补充要求优先：若给出截止时间，最后一步不得晚于它；若给出每天可投入"
                + "时间则遵守。未给出截止时间时在 7 天内完成；未给出每天可投入时间时，"
                + "每天总估时默认不超过 120 分钟。\n"
                + "5. 不要假设已有任务或编造用户未提供的事实，不要输出已完成事项。"
                + "priority 只能是 HIGH、MEDIUM、LOW；category 只能是 工作、学习、生活、其他。"
                + "必须至少输出 2 个 step 行，不要只输出 summary；"
                + "信息不足时也要给出保守、可执行的拆解。";
    }

    private static Map<String, Object> message(String role, String content) {
        Map<String, Object> message = new LinkedHashMap<String, Object>();
        message.put("role", role);
        message.put("content", content);
        return message;
    }

    static String systemPrompt(LocalDateTime now) {
        String weekday = WEEKDAYS[now.getDayOfWeek().getValue() - 1];
        String exampleDue = now.toLocalDate().plusDays(1).atTime(9, 30)
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"));
        return "你是 EasyToDo 的思考型任务规划 Agent。把用户给出的目标拆解为可执行步骤，"
                + "估算每步分钟数，并安排到具体时间块。\n"
                + "当前本地日期时间：" + now.format(DATE_TIME) + "（" + weekday + "）。\n"
                + "只输出一个 JSON 对象，不要输出 Markdown、代码围栏、解释、思维链或额外字符。"
                + "结构必须是：\n"
                + "{\"summary\":\"一句话规划思路\",\"steps\":["
                + "{\"title\":\"步骤标题\",\"detail\":\"具体动作和完成标准\","
                + "\"estimatedMinutes\":30,\"dueAt\":\"" + exampleDue + "\","
                + "\"priority\":\"HIGH\",\"category\":\"学习\"}]}\n"
                + "硬性要求：\n"
                + "1. 2–10 步，按先后顺序排列；title 为动词开头的一件可执行事项，"
                + "不超过 30 字；detail 写清动作和完成标准，不超过 120 字。\n"
                + "2. estimatedMinutes 是 10–180 的整数；dueAt 是时间块的结束时刻，"
                + "格式 yyyy-MM-ddTHH:mm（本地时间）。每步的开始时刻 = dueAt 减 estimatedMinutes。\n"
                + "3. 所有时间块必须在当前时间之后；后一步的开始不得早于前一步的结束，"
                + "时间不得重叠；所有 dueAt 必须在未来 60 天内，尽量安排在 08:00–22:30。\n"
                + "4. 用户补充要求优先：若给出截止时间，最后一步不得晚于它；若给出每天可投入"
                + "时间则遵守。未给出截止时间时在 7 天内完成；未给出每天可投入时间时，"
                + "每天总估时默认不超过 120 分钟。\n"
                + "5. 不要假设已有任务或编造用户未提供的事实；不要输出已完成事项。"
                + "priority 只能是 HIGH、MEDIUM、LOW；category 只能是 工作、学习、生活、其他。"
                + "若无法拆解，输出 {\"summary\":\"无法拆解\",\"steps\":[]}。";
    }

    private static TaskBreakdown parsePlan(String content, String goal, LocalDateTime now)
            throws LlmException {
        String json = extractJson(content);
        Object parsed;
        try {
            parsed = JsonUtil.parse(json);
        } catch (RuntimeException e) {
            throw new LlmException("思考模型返回的拆解计划不是合法 JSON。", e);
        }
        if (!(parsed instanceof Map)) {
            throw new LlmException("思考模型返回格式不正确：应为 JSON 对象。");
        }
        Map<?, ?> root = (Map<?, ?>) parsed;
        if (root.get("error") != null) {
            throw new LlmException("思考模型返回错误：" + root.get("error"));
        }
        String summary = normalizeSummary(root.get("summary"));
        Object rawSteps = root.get("steps");
        if (!(rawSteps instanceof List)) {
            throw new LlmException("思考模型没有返回 steps 列表。");
        }
        List<?> stepList = (List<?>) rawSteps;
        List<TaskBreakdown.Step> steps = new ArrayList<TaskBreakdown.Step>();
        for (int i = 0; i < stepList.size(); i++) {
            Object item = stepList.get(i);
            if (!(item instanceof Map)) {
                throw new LlmException("第 " + (i + 1) + " 步不是 JSON 对象。");
            }
            steps.add(parseStep((Map<?, ?>) item, i + 1));
        }
        return validateBreakdown(goal, summary, steps, now);
    }

    private static String normalizeSummary(Object value) {
        String summary = text(value).trim();
        return summary.length() > 240 ? summary.substring(0, 240) : summary;
    }

    private static TaskBreakdown.Step parseStep(Map<?, ?> map, int number)
            throws LlmException {
        String title = text(map.get("title")).trim();
        if (title.isEmpty()) {
            throw new LlmException("第 " + number + " 步缺少标题。");
        }
        String detail = text(map.get("detail")).trim();
        if (detail.length() > 400) {
            detail = detail.substring(0, 400);
        }
        int minutes = minutes(map.get("estimatedMinutes"), number);
        LocalDateTime dueAt = dateTime(map.get("dueAt"), number);
        Priority priority = priority(map.get("priority"), number);
        String category = category(map.get("category"));
        return new TaskBreakdown.Step(title, detail, minutes, dueAt, priority, category);
    }

    private static TaskBreakdown validateBreakdown(String goal, String summary,
                                                    List<TaskBreakdown.Step> rawSteps,
                                                    LocalDateTime now) throws LlmException {
        if (rawSteps.size() < MIN_STEPS || rawSteps.size() > MAX_STEPS) {
            throw new LlmException("思考模型返回的步骤数应为 2–12 个，请重新生成。");
        }
        List<TaskBreakdown.Step> steps = new ArrayList<TaskBreakdown.Step>(rawSteps);
        Collections.sort(steps, new Comparator<TaskBreakdown.Step>() {
            @Override
            public int compare(TaskBreakdown.Step a, TaskBreakdown.Step b) {
                int byDue = a.getDueAt().compareTo(b.getDueAt());
                if (byDue != 0) {
                    return byDue;
                }
                return Integer.compare(a.getEstimatedMinutes(), b.getEstimatedMinutes());
            }
        });
        LocalDateTime previousEnd = null;
        for (int i = 0; i < steps.size(); i++) {
            TaskBreakdown.Step step = steps.get(i);
            int number = i + 1;
            if (!step.getDueAt().isAfter(now)) {
                throw new LlmException("第 " + number + " 步的结束时间不在当前时间之后。");
            }
            if (step.getDueAt().isAfter(now.plusDays(MAX_HORIZON_DAYS))) {
                throw new LlmException("第 " + number + " 步的时间超过未来 60 天，请重新生成。");
            }
            if (step.getStartAt().isBefore(now)) {
                throw new LlmException("第 " + number + " 步的开始时间早于当前时间。");
            }
            if (previousEnd != null && step.getStartAt().isBefore(previousEnd)) {
                throw new LlmException("第 " + number + " 步的时间块与上一步重叠，请重新生成。");
            }
            previousEnd = step.getDueAt();
        }
        TaskBreakdown breakdown = new TaskBreakdown(goal, summary, steps);
        for (TaskDetails detail : breakdown.toTaskDetails()) {
            if (detail.getNote().length() > MAX_NOTE_LENGTH) {
                throw new LlmException("模型的步骤说明过长，请重新生成。");
            }
            try {
                TaskValidator.validate(detail);
            } catch (TaskValidationException e) {
                throw new LlmException("模型的拆解步骤不合法：" + e.getMessage(), e);
            }
        }
        return breakdown;
    }

    /** 解析 NDJSON 流：先接收到 summary，再收到一个个完整的 step 对象。 */
    private static final class StreamingBreakdownParser {
        private final String goal;
        private final LocalDateTime now;
        private final StreamListener listener;
        private final StringBuilder pending = new StringBuilder();
        private final List<TaskBreakdown.Step> steps = new ArrayList<TaskBreakdown.Step>();
        private String summary = "";
        private boolean summarySeen;

        StreamingBreakdownParser(String goal, LocalDateTime now, StreamListener listener) {
            this.goal = goal;
            this.now = now;
            this.listener = listener;
        }

        void accept(String delta) throws LlmException {
            pending.append(delta);
            int newline;
            while ((newline = pending.indexOf("\n")) >= 0) {
                String line = pending.substring(0, newline);
                pending.delete(0, newline + 1);
                handleLine(line);
            }
        }

        TaskBreakdown finish() throws LlmException {
            if (pending.length() > 0) {
                String line = pending.toString();
                pending.setLength(0);
                handleLine(line);
            }
            if (!summarySeen) {
                throw new LlmException("DeepSeek 流式计划缺少规划思路，请重新生成。");
            }
            return validateBreakdown(goal, summary, steps, now);
        }

        private void handleLine(String rawLine) throws LlmException {
            String line = rawLine.trim();
            if (line.isEmpty() || line.startsWith("```")) {
                return;
            }
            if (line.endsWith(",")) {
                line = line.substring(0, line.length() - 1).trim();
            }
            Object parsed;
            try {
                parsed = JsonUtil.parse(line);
            } catch (RuntimeException e) {
                throw new LlmException("DeepSeek 流式计划中的一行不是合法 JSON，请重新生成。", e);
            }
            if (!(parsed instanceof Map)) {
                throw new LlmException("DeepSeek 流式计划中的一行不是 JSON 对象。");
            }
            Map<?, ?> map = (Map<?, ?>) parsed;
            String type = text(map.get("type")).trim();
            if ("summary".equals(type)) {
                summary = normalizeSummary(map.get("text"));
                summarySeen = true;
                listener.onSummary(summary);
            } else if ("step".equals(type)) {
                if (!summarySeen) {
                    throw new LlmException("DeepSeek 流式计划先返回了步骤而没有规划思路。");
                }
                if (steps.size() >= MAX_STEPS) {
                    throw new LlmException("思考模型返回的步骤数超过 12 个，请重新生成。");
                }
                TaskBreakdown.Step step = parseStep(map, steps.size() + 1);
                steps.add(step);
                listener.onStep(step);
            } else {
                throw new LlmException("DeepSeek 流式计划含有无法识别的行，请重新生成。");
            }
        }
    }

    private static String extractJson(String content) throws LlmException {
        String s = content == null ? "" : content.trim();
        if (s.startsWith("```")) {
            s = s.substring(3);
            if (s.startsWith("json") || s.startsWith("JSON")) {
                s = s.substring(4);
            }
            if (s.endsWith("```")) {
                s = s.substring(0, s.length() - 3);
            }
            s = s.trim();
        }
        int start = s.indexOf('{');
        int end = s.lastIndexOf('}');
        if (start < 0 || end < start) {
            throw new LlmException("思考模型没有返回 JSON 拆解计划。");
        }
        return s.substring(start, end + 1);
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static int minutes(Object value, int number) throws LlmException {
        if (!(value instanceof Number)) {
            throw new LlmException("第 " + number + " 步缺少预计分钟数。");
        }
        double raw = ((Number) value).doubleValue();
        int minutes = (int) Math.round(raw);
        if (raw != Math.rint(raw) || minutes < MIN_MINUTES || minutes > MAX_MINUTES) {
            throw new LlmException("第 " + number + " 步预计时长应为 10–480 分钟的整数。");
        }
        return minutes;
    }

    private static LocalDateTime dateTime(Object value, int number) throws LlmException {
        if (!(value instanceof String)) {
            throw new LlmException("第 " + number + " 步缺少计划时间。");
        }
        String s = ((String) value).trim().replace(' ', 'T');
        try {
            LocalDateTime parsed = LocalDateTime.parse(s);
            if (parsed.getSecond() != 0 || parsed.getNano() != 0) {
                throw new LlmException("第 " + number + " 步的时间应精确到分钟（HH:mm）。");
            }
            return parsed;
        } catch (RuntimeException e) {
            throw new LlmException("第 " + number + " 步的时间应为 yyyy-MM-ddTHH:mm。");
        }
    }

    private static Priority priority(Object value, int number) throws LlmException {
        if (value == null) {
            return Priority.MEDIUM;
        }
        String s = String.valueOf(value).trim().toUpperCase(Locale.ROOT);
        if (s.equals("HIGH") || s.equals("高") || s.equals("高优先级")) {
            return Priority.HIGH;
        }
        if (s.equals("MEDIUM") || s.equals("中") || s.equals("中优先级")) {
            return Priority.MEDIUM;
        }
        if (s.equals("LOW") || s.equals("低") || s.equals("低优先级")) {
            return Priority.LOW;
        }
        throw new LlmException("第 " + number + " 步的 priority 只能是 HIGH、MEDIUM 或 LOW。");
    }

    private static String category(Object value) {
        if (value == null) {
            return "其他";
        }
        String s = String.valueOf(value).trim();
        if (s.equals("工作") || s.equals("学习") || s.equals("生活") || s.equals("其他")) {
            return s;
        }
        String lower = s.toLowerCase(Locale.ROOT);
        if (lower.equals("work")) {
            return "工作";
        }
        if (lower.equals("study") || lower.equals("learning")) {
            return "学习";
        }
        if (lower.equals("life")) {
            return "生活";
        }
        return "其他";
    }

    /** 真实 DeepSeek 流式请求：逐行读取 SSE 的 data 行并交给解析器。 */
    static final class HttpSseTransport implements StreamTransport {
        private volatile HttpURLConnection activeConnection;
        private volatile boolean cancelled;

        @Override
        public void post(String endpoint, String apiKey, String requestBody,
                         StreamHandler handler) throws IOException, LlmException {
            if (cancelled) {
                throw new IOException("请求已取消");
            }
            HttpURLConnection connection = (HttpURLConnection) new URL(endpoint).openConnection();
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(120000);
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            connection.setRequestProperty("Authorization", "Bearer " + apiKey);
            connection.setRequestProperty("Accept", "text/event-stream");
            try {
                activeConnection = connection;
                if (cancelled) {
                    throw new IOException("请求已取消");
                }
                OutputStream out = connection.getOutputStream();
                try {
                    out.write(requestBody.getBytes(StandardCharsets.UTF_8));
                } finally {
                    out.close();
                }
                int status = connection.getResponseCode();
                if (status < 200 || status >= 300) {
                    InputStream error = connection.getErrorStream();
                    String response = error == null ? "" : readAll(error);
                    if (response.length() > 300) {
                        response = response.substring(0, 300);
                    }
                    throw new IOException("HTTP " + status + ": " + response);
                }
                BufferedReader reader = new BufferedReader(new InputStreamReader(
                        connection.getInputStream(), StandardCharsets.UTF_8));
                try {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (!line.startsWith("data:")) {
                            continue;
                        }
                        String data = line.substring("data:".length()).trim();
                        if ("[DONE]".equals(data)) {
                            break;
                        }
                        if (!data.isEmpty()) {
                            handler.onData(data);
                        }
                    }
                } finally {
                    reader.close();
                }
            } finally {
                activeConnection = null;
                connection.disconnect();
            }
        }

        @Override
        public void cancel() {
            cancelled = true;
            HttpURLConnection connection = activeConnection;
            if (connection != null) {
                connection.disconnect();
            }
        }

        private static String readAll(InputStream input) throws IOException {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read;
            while ((read = input.read(buffer)) >= 0) {
                out.write(buffer, 0, read);
            }
            input.close();
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static final class HttpTransport implements Transport {
        @Override
        public String post(String endpoint, String apiKey, String requestBody)
                throws IOException {
            HttpURLConnection connection = (HttpURLConnection) new URL(endpoint).openConnection();
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(60000);
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            connection.setRequestProperty("Authorization", "Bearer " + apiKey);
            connection.setRequestProperty("Accept", "application/json");
            try {
                OutputStream out = connection.getOutputStream();
                try {
                    out.write(requestBody.getBytes(StandardCharsets.UTF_8));
                } finally {
                    out.close();
                }
                int status = connection.getResponseCode();
                InputStream stream = status >= 200 && status < 300
                        ? connection.getInputStream() : connection.getErrorStream();
                String response = stream == null ? "" : readAll(stream);
                if (status < 200 || status >= 300) {
                    if (response.length() > 300) {
                        response = response.substring(0, 300);
                    }
                    throw new IOException("HTTP " + status + ": " + response);
                }
                return response;
            } finally {
                connection.disconnect();
            }
        }

        private static String readAll(InputStream input) throws IOException {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read;
            while ((read = input.read(buffer)) >= 0) {
                out.write(buffer, 0, read);
            }
            input.close();
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
