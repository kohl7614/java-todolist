package todolist.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import todolist.model.Priority;
import todolist.storage.JsonUtil;

class LlmTaskPlannerStreamingTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 25, 21, 0);

    @Test
    void streamsSummaryAndStepsThenValidatesTheWholePlan() throws Exception {
        final AtomicReference<String> endpoint = new AtomicReference<String>();
        final AtomicReference<String> apiKey = new AtomicReference<String>();
        final AtomicReference<String> body = new AtomicReference<String>();
        final List<String> events = new ArrayList<String>();
        final AtomicInteger reasoningDeltas = new AtomicInteger();
        LlmTaskPlanner.StreamListener listener = new LlmTaskPlanner.StreamListener() {
            @Override
            public void onReasoningDelta(String delta) {
                reasoningDeltas.incrementAndGet();
            }

            @Override
            public void onSummary(String summary) {
                events.add("summary:" + summary);
            }

            @Override
            public void onStep(TaskBreakdown.Step step) {
                events.add("step:" + step.getTitle());
            }
        };
        LlmTaskPlanner.StreamTransport transport = new LlmTaskPlanner.StreamTransport() {
            @Override
            public void post(String url, String key, String requestBody,
                             LlmTaskPlanner.StreamHandler handler) throws LlmException {
                endpoint.set(url);
                apiKey.set(key);
                body.set(requestBody);
                handler.onData(chunk(null, "先分析目标和时间。", null));
                handler.onData(chunk(summaryLine() + "\n", null, null));
                handler.onData(chunk(stepLine("收集报告要求", "2026-12-26T09:30",
                        "HIGH", "30") + "\n", null, null));
                handler.onData(chunk(stepLine("列提纲并填素材", "2026-12-26T11:00",
                        "MEDIUM", "60") + "\n", null, null));
                handler.onData(chunk(null, null, "stop"));
            }
        };

        TaskBreakdown plan = new LlmTaskPlanner(settings(), transport)
                .streamPlan("两周内完成 Java 课程设计报告，本周日截止", NOW, listener);

        assertEquals(2, plan.getSteps().size());
        assertEquals(90, plan.getTotalEstimatedMinutes());
        assertEquals(Priority.HIGH, plan.getSteps().get(0).getPriority());
        assertEquals(1, reasoningDeltas.get());
        assertEquals(3, events.size());
        assertTrue(events.get(0).startsWith("summary:"));
        assertEquals("step:收集报告要求", events.get(1));
        assertEquals("step:列提纲并填素材", events.get(2));
        assertEquals("https://api.deepseek.com/chat/completions", endpoint.get());
        assertEquals("secret-key", apiKey.get());

        Map<?, ?> request = (Map<?, ?>) JsonUtil.parse(body.get());
        assertEquals("deepseek-flash", request.get("model"));
        assertEquals(Boolean.TRUE, request.get("stream"));
        assertEquals("high", request.get("reasoning_effort"));
        Map<?, ?> thinking = (Map<?, ?>) request.get("thinking");
        assertEquals("enabled", thinking.get("type"));
        List<?> messages = (List<?>) request.get("messages");
        assertEquals(2, messages.size());
        String system = String.valueOf(((Map<?, ?>) messages.get(0)).get("content"));
        String user = String.valueOf(((Map<?, ?>) messages.get(1)).get("content"));
        assertTrue(system.contains("NDJSON"), system);
        assertTrue(system.contains("2026-12-25 21:00"), system);
        assertTrue(system.contains("\"type\":\"summary\""), system);
        assertTrue(user.contains("两周内完成 Java 课程设计报告，本周日截止"), user);
        assertTrue(system.contains("不要") && system.contains("思维链"), system);
        assertFalse(body.get().contains("secret-key"));
    }

    @Test
    void handlesLinesSplitAcrossChunksWithoutEmittingHalfSteps() throws Exception {
        final List<String> events = new ArrayList<String>();
        final AtomicReference<String> firstStep = new AtomicReference<String>("none");
        LlmTaskPlanner.StreamListener listener = new LlmTaskPlanner.StreamListener() {
            @Override
            public void onReasoningDelta(String delta) {
            }

            @Override
            public void onSummary(String summary) {
                events.add("summary");
            }

            @Override
            public void onStep(TaskBreakdown.Step step) {
                firstStep.compareAndSet("none", step.getTitle());
                events.add("step");
            }
        };
        LlmTaskPlanner.StreamTransport transport = new LlmTaskPlanner.StreamTransport() {
            @Override
            public void post(String url, String key, String requestBody,
                             LlmTaskPlanner.StreamHandler handler) throws LlmException {
                String all = summaryLine() + "\n"
                        + stepLine("收集报告要求", "2026-12-26T09:30", "HIGH", "30") + "\n"
                        + stepLine("列提纲并填素材", "2026-12-26T11:00", "MEDIUM", "60") + "\n";
                handler.onData(chunk(all.substring(0, 15), null, null));
                assertEquals("none", firstStep.get());
                handler.onData(chunk(all.substring(15, 95), null, null));
                handler.onData(chunk(all.substring(95), null, null));
                handler.onData(chunk(null, null, "stop"));
            }
        };

        TaskBreakdown plan = new LlmTaskPlanner(settings(), transport)
                .streamPlan("两周内完成 Java 课程设计报告", NOW, listener);

        assertEquals(2, plan.getSteps().size());
        assertEquals(3, events.size());
        assertEquals("收集报告要求", firstStep.get());
    }

    @Test
    void rejectsTruncatedStreamsUnknownLinesAndOverlappingSchedule() throws Exception {
        LlmTaskPlanner.StreamListener noop = new LlmTaskPlanner.StreamListener() {
            @Override
            public void onReasoningDelta(String delta) {
            }

            @Override
            public void onSummary(String summary) {
            }

            @Override
            public void onStep(TaskBreakdown.Step step) {
            }
        };
        assertThrows(LlmException.class, () -> plannerFor(oneFullPlanThenFinish(null))
                .streamPlan("写报告", NOW, noop));
        assertThrows(LlmException.class, () -> plannerFor(oneFullPlanThenFinish("length"))
                .streamPlan("写报告", NOW, noop));
        assertThrows(LlmException.class, () -> plannerFor(new LlmTaskPlanner.StreamTransport() {
            @Override
            public void post(String url, String key, String body,
                             LlmTaskPlanner.StreamHandler handler) throws LlmException {
                handler.onData(chunk("不是 JSON 的一行\n", null, null));
                handler.onData(chunk(null, null, "stop"));
            }
        }).streamPlan("写报告", NOW, noop));
        assertThrows(LlmException.class, () -> plannerFor(new LlmTaskPlanner.StreamTransport() {
            @Override
            public void post(String url, String key, String body,
                             LlmTaskPlanner.StreamHandler handler) throws LlmException {
                handler.onData(chunk(summaryLine() + "\n", null, null));
                handler.onData(chunk(stepLine("收集报告要求", "2026-12-26T09:30",
                        "HIGH", "30") + "\n", null, null));
                handler.onData(chunk(stepLine("列提纲并填素材", "2026-12-26T10:00",
                        "MEDIUM", "60") + "\n", null, null));
                handler.onData(chunk(null, null, "stop"));
            }
        }).streamPlan("写报告", NOW, noop));
    }

    @Test
    void disabledSettingsAndTransportFailuresNeverEmitOrCall() throws Exception {
        final AtomicInteger calls = new AtomicInteger();
        LlmTaskPlanner.StreamTransport counting = new LlmTaskPlanner.StreamTransport() {
            @Override
            public void post(String url, String key, String body,
                             LlmTaskPlanner.StreamHandler handler) {
                calls.incrementAndGet();
            }
        };
        LlmTaskPlanner disabled = new LlmTaskPlanner(new LlmSettings(false,
                "https://api.deepseek.com/chat/completions", "deepseek-flash", "secret-key"),
                counting);
        assertThrows(LlmException.class, () -> disabled.streamPlan("写报告", NOW, noopListener()));
        assertEquals(0, calls.get());

        LlmTaskPlanner failing = new LlmTaskPlanner(settings(), new LlmTaskPlanner.StreamTransport() {
            @Override
            public void post(String url, String key, String body,
                             LlmTaskPlanner.StreamHandler handler) throws IOException {
                throw new IOException("connection refused");
            }
        });
        assertThrows(LlmException.class, () -> failing.streamPlan("写报告", NOW, noopListener()));
    }

    @Test
    void acceptsA600CharacterGoalAndAFullLengthDetail() throws Exception {
        final String goal = repeat('目', 600);
        final String detail = repeat('细', 400);
        LlmTaskPlanner.StreamTransport transport = new LlmTaskPlanner.StreamTransport() {
            @Override
            public void post(String url, String key, String body,
                             LlmTaskPlanner.StreamHandler handler) throws LlmException {
                handler.onData(chunk(summaryLine() + "\n", null, null));
                handler.onData(chunk(stepLineWithDetail("第一步", detail,
                        "2026-12-26T09:30", "HIGH", "30") + "\n", null, null));
                handler.onData(chunk(stepLineWithDetail("第二步", detail,
                        "2026-12-26T11:00", "MEDIUM", "60") + "\n", null, null));
                handler.onData(chunk(null, null, "stop"));
            }
        };

        TaskBreakdown plan = plannerFor(transport).streamPlan(goal, NOW, noopListener());

        assertEquals(600, plan.getGoal().length());
        assertEquals(400, plan.getSteps().get(0).getDetail().length());
        assertTrue(plan.toTaskDetails().get(0).getNote().length() > 500);
        assertTrue(plan.toTaskDetails().get(0).getNote().length() <= 1200);
    }

    @Test
    void requiresSummaryBeforeStepsAndAcceptsTheLastLineWithoutANewline() throws Exception {
        final String twoSteps = "{\"type\":\"step\",\"title\":\"收集报告要求\","
                + "\"detail\":\"写出具体动作\" ,\"estimatedMinutes\":30,"
                + "\"dueAt\":\"2026-12-26T09:30\",\"priority\":\"HIGH\",\"category\":\"学习\"}\n"
                + "{\"type\":\"step\",\"title\":\"列提纲并填素材\","
                + "\"detail\":\"写出具体动作\",\"estimatedMinutes\":60,"
                + "\"dueAt\":\"2026-12-26T11:00\",\"priority\":\"MEDIUM\",\"category\":\"学习\"}";
        assertThrows(LlmException.class, () -> plannerFor(new LlmTaskPlanner.StreamTransport() {
            @Override
            public void post(String url, String key, String body,
                             LlmTaskPlanner.StreamHandler handler) throws LlmException {
                handler.onData(chunk(twoSteps, null, null));
                handler.onData(chunk(null, null, "stop"));
            }
        }).streamPlan("写报告", NOW, noopListener()));

        // Same plan but with a summary line; the final step line has no newline and must still parse.
        final String validNoTrailingNewline = summaryLine() + "\n" + twoSteps;
        TaskBreakdown plan = plannerFor(new LlmTaskPlanner.StreamTransport() {
            @Override
            public void post(String url, String key, String body,
                             LlmTaskPlanner.StreamHandler handler) throws LlmException {
                handler.onData(chunk(validNoTrailingNewline, null, null));
                handler.onData(chunk(null, null, "stop"));
            }
        }).streamPlan("写报告", NOW, noopListener());
        assertEquals(2, plan.getSteps().size());
    }

    @Test
    void cancelStreamingDelegatesToTheInjectedTransport() {
        final java.util.concurrent.atomic.AtomicBoolean cancelled =
                new java.util.concurrent.atomic.AtomicBoolean();
        LlmTaskPlanner planner = new LlmTaskPlanner(settings(),
                new LlmTaskPlanner.StreamTransport() {
                    @Override
                    public void post(String url, String key, String body,
                                     LlmTaskPlanner.StreamHandler handler) {
                    }

                    @Override
                    public void cancel() {
                        cancelled.set(true);
                    }
                });

        planner.cancelStreaming();

        assertTrue(cancelled.get());
    }

    private static LlmTaskPlanner.StreamTransport oneFullPlanThenFinish(final String finishReason) {
        return new LlmTaskPlanner.StreamTransport() {
            @Override
            public void post(String url, String key, String body,
                             LlmTaskPlanner.StreamHandler handler) throws LlmException {
                handler.onData(chunk(summaryLine() + "\n", null, null));
                handler.onData(chunk(stepLine("收集报告要求", "2026-12-26T09:30",
                        "HIGH", "30") + "\n", null, null));
                handler.onData(chunk(stepLine("列提纲并填素材", "2026-12-26T11:00",
                        "MEDIUM", "60") + "\n", null, null));
                handler.onData(chunk(null, null, finishReason));
            }
        };
    }

    private static LlmTaskPlanner plannerFor(LlmTaskPlanner.StreamTransport transport) {
        return new LlmTaskPlanner(settings(), transport);
    }

    private static LlmTaskPlanner.StreamListener noopListener() {
        return new LlmTaskPlanner.StreamListener() {
            @Override
            public void onReasoningDelta(String delta) {
            }

            @Override
            public void onSummary(String summary) {
            }

            @Override
            public void onStep(TaskBreakdown.Step step) {
            }
        };
    }

    private static LlmSettings settings() {
        return new LlmSettings(true, "https://api.deepseek.com/chat/completions",
                "deepseek-flash", "secret-key");
    }

    private static String summaryLine() {
        return "{\"type\":\"summary\",\"text\":\"先明确要求，再在周六上午完成提纲。\"}";
    }

    private static String stepLine(String title, String dueAt, String priority, String minutes) {
        return stepLineWithDetail(title, "写出具体动作和完成标准", dueAt, priority, minutes);
    }

    private static String stepLineWithDetail(String title, String detail, String dueAt,
                                             String priority, String minutes) {
        return "{\"type\":\"step\",\"title\":\"" + title + "\","
                + "\"detail\":\"" + detail + "\","
                + "\"estimatedMinutes\":" + minutes + ",\"dueAt\":\"" + dueAt + "\","
                + "\"priority\":\"" + priority + "\",\"category\":\"学习\"}";
    }

    private static String repeat(char c, int count) {
        StringBuilder sb = new StringBuilder(count);
        for (int i = 0; i < count; i++) {
            sb.append(c);
        }
        return sb.toString();
    }

    private static String chunk(String content, String reasoning, String finishReason) {
        Map<String, Object> delta = new LinkedHashMap<String, Object>();
        if (content != null) {
            delta.put("content", content);
        }
        if (reasoning != null) {
            delta.put("reasoning_content", reasoning);
        }
        Map<String, Object> choice = new LinkedHashMap<String, Object>();
        choice.put("index", Integer.valueOf(0));
        choice.put("delta", delta);
        if (finishReason != null) {
            choice.put("finish_reason", finishReason);
        }
        Map<String, Object> root = new LinkedHashMap<String, Object>();
        root.put("choices", java.util.Arrays.<Object>asList(choice));
        return JsonUtil.write(root);
    }
}
