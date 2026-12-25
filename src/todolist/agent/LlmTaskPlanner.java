package todolist.agent;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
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

    private static final int MIN_STEPS = 2;
    private static final int MAX_STEPS = 12;
    private static final int MIN_MINUTES = 10;
    private static final int MAX_MINUTES = 480;
    private static final int MAX_GOAL_LENGTH = 300;
    private static final int MAX_CONSTRAINTS_LENGTH = 300;
    private static final int MAX_NOTE_LENGTH = 500;
    private static final int MAX_HORIZON_DAYS = 60;
    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final String[] WEEKDAYS = {
            "星期一", "星期二", "星期三", "星期四", "星期五", "星期六", "星期日"
    };

    private final LlmSettings settings;
    private final Transport transport;

    public LlmTaskPlanner(LlmSettings settings) {
        this(settings, new HttpTransport());
    }

    public LlmTaskPlanner(LlmSettings settings, Transport transport) {
        this.settings = settings;
        this.transport = transport;
    }

    public TaskBreakdown plan(String rawGoal, String rawConstraints, LocalDateTime now)
            throws LlmException {
        if (settings == null || !settings.isConfigured()) {
            throw new LlmException("思考模型尚未配置。请先点击「模型设置…」并填写完整。");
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
        String summary = text(root.get("summary")).trim();
        if (summary.length() > 240) {
            summary = summary.substring(0, 240);
        }
        Object rawSteps = root.get("steps");
        if (!(rawSteps instanceof List)) {
            throw new LlmException("思考模型没有返回 steps 列表。");
        }
        List<?> stepList = (List<?>) rawSteps;
        if (stepList.size() < MIN_STEPS || stepList.size() > MAX_STEPS) {
            throw new LlmException("思考模型返回的步骤数应为 2–12 个，请重新生成。");
        }
        List<TaskBreakdown.Step> steps = new ArrayList<TaskBreakdown.Step>();
        for (int i = 0; i < stepList.size(); i++) {
            int number = i + 1;
            Object item = stepList.get(i);
            if (!(item instanceof Map)) {
                throw new LlmException("第 " + number + " 步不是 JSON 对象。");
            }
            Map<?, ?> map = (Map<?, ?>) item;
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
            steps.add(new TaskBreakdown.Step(title, detail, minutes, dueAt,
                    priority, category));
        }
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
