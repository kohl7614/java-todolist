package todolist.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import todolist.model.Priority;
import todolist.model.TaskDetails;
import todolist.storage.JsonUtil;

class LlmTaskPlannerTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 25, 21, 0);

    @Test
    void sendsGoalConstraintsAndCurrentTimeThenParsesBreakdown() throws Exception {
        final AtomicReference<String> body = new AtomicReference<String>();
        final AtomicReference<String> endpoint = new AtomicReference<String>();
        final AtomicReference<String> apiKey = new AtomicReference<String>();
        LlmTaskPlanner planner = new LlmTaskPlanner(configured(),
                new LlmTaskPlanner.Transport() {
                    @Override
                    public String post(String url, String key, String requestBody) {
                        endpoint.set(url);
                        apiKey.set(key);
                        body.set(requestBody);
                        return response(validPlanJson());
                    }
                });

        TaskBreakdown breakdown = planner.plan("两周内完成 Java 课程设计报告",
                "本周日截止；每天晚上 2 小时", NOW);

        assertEquals("两周内完成 Java 课程设计报告", breakdown.getGoal());
        assertEquals("先明确要求，再在周六上午完成提纲。", breakdown.getSummary());
        assertEquals(2, breakdown.getSteps().size());
        assertEquals(90, breakdown.getTotalEstimatedMinutes());
        TaskBreakdown.Step first = breakdown.getSteps().get(0);
        assertEquals("收集报告要求", first.getTitle());
        assertEquals(30, first.getEstimatedMinutes());
        assertEquals(LocalDateTime.of(2026, 12, 26, 9, 0), first.getStartAt());
        assertEquals(LocalDateTime.of(2026, 12, 26, 9, 30), first.getDueAt());
        assertEquals(Priority.HIGH, first.getPriority());
        assertEquals("学习", first.getCategory());

        assertEquals("https://example.test/v1/chat/completions", endpoint.get());
        assertEquals("secret-key", apiKey.get());
        Map<?, ?> request = (Map<?, ?>) JsonUtil.parse(body.get());
        assertEquals("test-model", request.get("model"));
        assertEquals(Boolean.FALSE, request.get("stream"));
        List<?> messages = (List<?>) request.get("messages");
        assertEquals(2, messages.size());
        assertEquals("system", ((Map<?, ?>) messages.get(0)).get("role"));
        assertEquals("user", ((Map<?, ?>) messages.get(1)).get("role"));
        String system = String.valueOf(((Map<?, ?>) messages.get(0)).get("content"));
        String user = String.valueOf(((Map<?, ?>) messages.get(1)).get("content"));
        assertTrue(system.contains("2026-12-25 21:00"), system);
        assertTrue(system.contains("estimatedMinutes"), system);
        assertTrue(system.contains("dueAt"), system);
        assertTrue(user.contains("两周内完成 Java 课程设计报告"), user);
        assertTrue(user.contains("本周日截止；每天晚上 2 小时"), user);
    }

    @Test
    void acceptsJsonInsideMarkdownFenceAndMapsTasksWithTimeBlockAndTag() throws Exception {
        LlmTaskPlanner planner = plannerReturning("```json" + validPlanJson() + "```");

        TaskBreakdown breakdown = planner.plan("写报告", "", NOW);
        assertEquals(2, plannerReturning("```json\n" + validPlanJson() + "\n```")
                .plan("写报告", "", NOW).getSteps().size());
        List<TaskDetails> details = breakdown.toTaskDetails();

        assertEquals(2, details.size());
        TaskDetails first = details.get(0);
        assertEquals("收集报告要求", first.getTitle());
        assertEquals(LocalDateTime.of(2026, 12, 26, 9, 30), first.getDueAt());
        assertEquals(30, first.getEstimatedMinutes());
        assertEquals(Priority.HIGH, first.getPriority());
        assertEquals("学习", first.getCategory());
        assertEquals(java.util.Collections.singletonList(TaskBreakdown.TAG), first.getTags());
        assertTrue(first.getNote().contains("写报告"));
        assertTrue(first.getNote().contains("2026-12-26 09:00–09:30"));
        assertTrue(first.getNote().contains("确认评分标准和页数限制"));
    }

    @Test
    void rejectsMalformedOrUnsafePlans() throws Exception {
        assertThrows(LlmException.class,
                () -> plannerReturning("not json").plan("写报告", "", NOW));
        assertThrows(LlmException.class,
                () -> plannerReturning("{\"summary\":\"x\",\"steps\":[]}")
                        .plan("写报告", "", NOW));
        assertThrows(LlmException.class,
                () -> plannerReturning(validPlanJson().replace(
                        "2026-12-26T11:00", "2026-12-26T10:00"))
                        .plan("写报告", "", NOW));
        assertThrows(LlmException.class,
                () -> plannerReturning(validPlanJson().replace(
                        "2026-12-26T09:30", "2026-12-25T20:00"))
                        .plan("写报告", "", NOW));
        assertThrows(LlmException.class,
                () -> plannerReturning(validPlanJson().replace(
                        "\"estimatedMinutes\":30", "\"estimatedMinutes\":5"))
                        .plan("写报告", "", NOW));
        assertThrows(LlmException.class,
                () -> plannerReturning(validPlanJson().replace(
                        "\"estimatedMinutes\":30", "\"estimatedMinutes\":30.5"))
                        .plan("写报告", "", NOW));
        assertThrows(LlmException.class,
                () -> plannerReturning(validPlanJson().replace(
                        "2026-12-26T09:30", "2026-12-26T09:30:45"))
                        .plan("写报告", "", NOW));
        assertThrows(LlmException.class,
                () -> plannerReturning(validPlanJson().replace(
                        "2026-12-26T09:30", NOW.plusMinutes(10).format(
                                DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"))))
                        .plan("写报告", "", NOW));
        String sixtyDays = NOW.plusDays(60).format(
                DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"));
        String sixtyOneDays = NOW.plusDays(61).format(
                DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"));
        assertThrows(LlmException.class,
                () -> plannerReturning(validPlanJson().replace(
                        "2026-12-26T11:00", sixtyOneDays)).plan("写报告", "", NOW));
        assertEquals(2, plannerReturning(validPlanJson().replace(
                "2026-12-26T11:00", sixtyDays)).plan("写报告", "", NOW)
                .getSteps().size());
        assertThrows(LlmException.class,
                () -> plannerReturning(planWithSteps(13)).plan("写报告", "", NOW));
        assertThrows(LlmException.class,
                () -> plannerReturning(validPlanJson().replace(
                        "收集报告要求", "收集报告要求收集报告要求收集报告要求收集报告要求"
                                + "收集报告要求收集报告要求收集报告要求收集报告要求"
                                + "收集报告要求收集报告要求"))
                        .plan("写报告", "", NOW));
    }

    @Test
    void disabledSettingsNeverCallTheTransport() throws Exception {
        final AtomicInteger calls = new AtomicInteger();
        LlmSettings disabled = new LlmSettings(false,
                "https://example.test/v1/chat/completions", "test-model", "secret-key");
        LlmTaskPlanner planner = new LlmTaskPlanner(disabled,
                new LlmTaskPlanner.Transport() {
                    @Override
                    public String post(String url, String key, String body) {
                        calls.incrementAndGet();
                        return response(validPlanJson());
                    }
                });
        assertFalse(disabled.isConfigured());
        assertThrows(LlmException.class, () -> planner.plan("写报告", "", NOW));
        assertEquals(0, calls.get());
    }

    @Test
    void transportFailureBecomesReadableException() throws Exception {
        LlmTaskPlanner planner = new LlmTaskPlanner(configured(),
                new LlmTaskPlanner.Transport() {
                    @Override
                    public String post(String url, String key, String body) throws IOException {
                        throw new IOException("connection refused");
                    }
                });
        assertThrows(LlmException.class, () -> planner.plan("写报告", "", NOW));
    }

    private static LlmSettings configured() {
        return new LlmSettings(true, "https://example.test/v1/chat/completions",
                "test-model", "secret-key");
    }

    private static LlmTaskPlanner plannerReturning(final String content) {
        return new LlmTaskPlanner(configured(), new LlmTaskPlanner.Transport() {
            @Override
            public String post(String url, String key, String body) {
                return response(content);
            }
        });
    }

    private static String validPlanJson() {
        return "{\"summary\":\"先明确要求，再在周六上午完成提纲。\",\"steps\":["
                + "{\"title\":\"收集报告要求\",\"detail\":\"确认评分标准和页数限制\","
                + "\"estimatedMinutes\":30,\"dueAt\":\"2026-12-26T09:30\","
                + "\"priority\":\"HIGH\",\"category\":\"学习\"},"
                + "{\"title\":\"列提纲并填素材\",\"detail\":\"写出一级标题和每节要点\","
                + "\"estimatedMinutes\":60,\"dueAt\":\"2026-12-26T11:00\","
                + "\"priority\":\"MEDIUM\",\"category\":\"学习\"}"
                + "]}";
    }

    private static String planWithSteps(int count) {
        StringBuilder sb = new StringBuilder("{\"summary\":\"x\",\"steps\":[");
        LocalDateTime base = LocalDateTime.of(2026, 12, 26, 9, 0);
        for (int i = 0; i < count; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append("{\"title\":\"步骤").append(i + 1).append("\",")
                    .append("\"detail\":\"测试\",\"estimatedMinutes\":30,\"dueAt\":\"")
                    .append(base.plusMinutes(i * 60L).format(
                            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")))
                    .append("\",\"priority\":\"HIGH\",\"category\":\"学习\"}");
        }
        return sb.append("]}").toString();
    }

    private static String response(String content) {
        Map<String, Object> message = new LinkedHashMap<String, Object>();
        message.put("content", content);
        Map<String, Object> choice = new LinkedHashMap<String, Object>();
        choice.put("message", message);
        Map<String, Object> root = new LinkedHashMap<String, Object>();
        root.put("choices", java.util.Arrays.<Object>asList(choice));
        return JsonUtil.write(root);
    }
}
