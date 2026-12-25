package todolist.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import todolist.storage.JsonUtil;

class LlmCommandClientTest {

    @Test
    void postsTheInstructionOnlyAndExtractsTheRewrittenCommand() throws Exception {
        final AtomicReference<String> endpoint = new AtomicReference<String>();
        final AtomicReference<String> apiKey = new AtomicReference<String>();
        final AtomicReference<String> body = new AtomicReference<String>();
        LlmCommandClient.Transport transport = new LlmCommandClient.Transport() {
            @Override
            public String post(String url, String key, String requestBody) {
                endpoint.set(url);
                apiKey.set(key);
                body.set(requestBody);
                return response("把逾期任务推迟到明天");
            }
        };
        LlmCommandClient client = new LlmCommandClient(configured(), transport);

        String rewritten = client.rewriteCommand("帮我把逾期的任务都推到明天");

        assertEquals("把逾期任务推迟到明天", rewritten);
        assertEquals("https://example.test/v1/chat/completions", endpoint.get());
        assertEquals("secret-key", apiKey.get());
        Map<?, ?> request = (Map<?, ?>) JsonUtil.parse(body.get());
        assertEquals("test-model", request.get("model"));
        List<?> messages = (List<?>) request.get("messages");
        assertEquals(2, messages.size());
        assertEquals("system", ((Map<?, ?>) messages.get(0)).get("role"));
        assertEquals("user", ((Map<?, ?>) messages.get(1)).get("role"));
        assertEquals("帮我把逾期的任务都推到明天",
                ((Map<?, ?>) messages.get(1)).get("content"));
    }

    @Test
    void stripsCodeFencesAndQuotedFirstLinesFromModelOutput() throws Exception {
        LlmCommandClient.Transport fenced = new LlmCommandClient.Transport() {
            @Override
            public String post(String url, String key, String body) {
                return response("```text\n\"把逾期任务推迟到明天\"\n```");
            }
        };
        assertEquals("把逾期任务推迟到明天",
                new LlmCommandClient(configured(), fenced).rewriteCommand("x"));
    }

    @Test
    void malformedResponsesAndTransportFailuresBecomeReadableExceptions() {
        LlmCommandClient.Transport brokenJson = new LlmCommandClient.Transport() {
            @Override
            public String post(String url, String key, String body) {
                return "not json";
            }
        };
        assertThrows(LlmException.class,
                () -> new LlmCommandClient(configured(), brokenJson).rewriteCommand("x"));

        LlmCommandClient.Transport empty = new LlmCommandClient.Transport() {
            @Override
            public String post(String url, String key, String body) {
                return response("   ");
            }
        };
        assertThrows(LlmException.class,
                () -> new LlmCommandClient(configured(), empty).rewriteCommand("x"));

        LlmCommandClient.Transport failing = new LlmCommandClient.Transport() {
            @Override
            public String post(String url, String key, String body) throws IOException {
                throw new IOException("connection refused");
            }
        };
        assertThrows(LlmException.class,
                () -> new LlmCommandClient(configured(), failing).rewriteCommand("x"));
    }

    @Test
    void disabledOrIncompleteSettingsNeverCallTheTransport() throws Exception {
        final AtomicInteger calls = new AtomicInteger();
        LlmCommandClient.Transport counting = new LlmCommandClient.Transport() {
            @Override
            public String post(String url, String key, String body) {
                calls.incrementAndGet();
                return response("完成今天到期的任务");
            }
        };
        LlmSettings disabled = new LlmSettings(false, "https://example.test/v1/chat/completions",
                "test-model", "secret-key");
        assertFalse(disabled.isConfigured());
        assertThrows(LlmException.class,
                () -> new LlmCommandClient(disabled, counting).rewriteCommand("x"));
        assertEquals(0, calls.get());
        assertThrows(LlmException.class, () -> new LlmCommandClient(
                new LlmSettings(true, "", "test-model", "secret-key"), counting).rewriteCommand("x"));
        assertEquals(0, calls.get());
        assertTrue(LlmSettings.isHttpUrl("https://example.test/v1/chat/completions"));
        assertFalse(LlmSettings.isHttpUrl("ftp://example.test/chat"));
    }

    private static LlmSettings configured() {
        return new LlmSettings(true, "https://example.test/v1/chat/completions",
                "test-model", "secret-key");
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
