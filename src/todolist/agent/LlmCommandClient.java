package todolist.agent;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import todolist.storage.JsonUtil;

/**
 * 可选的 OpenAI 兼容 chat/completions 调用：只把用户的一条指令改写成
 * TaskAgent 的有限中文句型，结果必须再经 TaskAgent.propose 校验。
 */
public final class LlmCommandClient {

    public interface Transport {
        String post(String endpoint, String apiKey, String requestBody) throws IOException;
    }

    private static final String SYSTEM_PROMPT =
            "你是 EasyToDo 的任务指令改写器。把用户输入改写成下面一种简短中文指令，"
                    + "只输出这一句，不要解释、不要 markdown、不要引号：\n"
                    + "· 把逾期任务推迟到明天\n"
                    + "· 把 #标签 的任务设为高优先级\n"
                    + "· 给 #标签 的任务加标签 #重要\n"
                    + "· 完成今天到期的任务\n"
                    + "· 删除已完成的任务\n"
                    + "· 查看先做什么？\n"
                    + "对象只能用：逾期、今天到期、未完成、已完成、所有任务、#标签、@分类；"
                    + "一次只能一种操作。时间使用“明天”“明天下午3点”“12月31日 18:00”这类格式。"
                    + "如果无法安全表达，只输出“无法理解”。不要执行操作，不要追问。";

    private final LlmSettings settings;
    private final Transport transport;

    public LlmCommandClient(LlmSettings settings) {
        this(settings, new HttpTransport());
    }

    public LlmCommandClient(LlmSettings settings, Transport transport) {
        this.settings = settings;
        this.transport = transport;
    }

    public String rewriteCommand(String userInput) throws LlmException {
        if (settings == null || !settings.isConfigured()) {
            throw new LlmException("联网增强未启用或配置不完整。");
        }
        String input = userInput == null ? "" : userInput.trim();
        if (input.isEmpty()) {
            throw new LlmException("没有可改写的指令。");
        }
        Map<String, Object> request = new LinkedHashMap<String, Object>();
        request.put("model", settings.getModel());
        request.put("temperature", Double.valueOf(0));
        request.put("stream", Boolean.FALSE);
        List<Object> messages = new ArrayList<Object>();
        messages.add(message("system", SYSTEM_PROMPT));
        messages.add(message("user", input));
        request.put("messages", messages);

        String raw;
        try {
            raw = transport.post(settings.getEndpoint(), settings.getApiKey(),
                    JsonUtil.write(request));
        } catch (IOException e) {
            throw new LlmException("联网增强请求失败："
                    + (e.getMessage() == null ? "网络错误" : e.getMessage()), e);
        } catch (RuntimeException e) {
            throw new LlmException("联网增强请求失败：" + e.getMessage(), e);
        }
        String content = extractContent(raw);
        String cleaned = clean(content);
        if (cleaned.isEmpty() || "无法理解".equals(cleaned)) {
            throw new LlmException("联网服务没有给出可执行的改写，仍请使用离线规则。");
        }
        if (cleaned.length() > 200) {
            throw new LlmException("联网增强返回过长，已忽略。");
        }
        return cleaned;
    }

    private static Map<String, Object> message(String role, String content) {
        Map<String, Object> message = new LinkedHashMap<String, Object>();
        message.put("role", role);
        message.put("content", content);
        return message;
    }

    private static String extractContent(String raw) throws LlmException {
        if (raw == null) {
            throw new LlmException("联网服务返回为空。");
        }
        Object parsed;
        try {
            parsed = JsonUtil.parse(raw);
        } catch (RuntimeException e) {
            throw new LlmException("联网服务返回的 JSON 无法解析。", e);
        }
        if (!(parsed instanceof Map)) {
            throw new LlmException("联网服务返回格式不正确。");
        }
        Map<?, ?> root = (Map<?, ?>) parsed;
        if (root.get("error") != null) {
            throw new LlmException("联网服务返回错误：" + root.get("error"));
        }
        Object choices = root.get("choices");
        if (!(choices instanceof List) || ((List<?>) choices).isEmpty()
                || !(((List<?>) choices).get(0) instanceof Map)) {
            throw new LlmException("联网服务没有返回 choices。");
        }
        Object message = ((Map<?, ?>) ((List<?>) choices).get(0)).get("message");
        if (!(message instanceof Map)) {
            throw new LlmException("联网服务没有返回 message。");
        }
        Object content = ((Map<?, ?>) message).get("content");
        if (!(content instanceof String)) {
            throw new LlmException("联网服务没有返回文本内容。");
        }
        return (String) content;
    }

    static String clean(String raw) {
        String s = raw == null ? "" : raw.trim();
        if (s.startsWith("```")) {
            int firstBreak = s.indexOf('\n');
            s = firstBreak < 0 ? "" : s.substring(firstBreak + 1);
            if (s.endsWith("```")) {
                s = s.substring(0, s.length() - 3);
            }
            s = s.trim();
        }
        while (s.length() >= 2 && isQuotePair(s.charAt(0), s.charAt(s.length() - 1))) {
            s = s.substring(1, s.length() - 1).trim();
        }
        int newline = s.indexOf('\n');
        if (newline >= 0) {
            s = s.substring(0, newline).trim();
        }
        if (s.startsWith("改写为：")) {
            s = s.substring("改写为：".length()).trim();
        }
        return s;
    }

    private static boolean isQuotePair(char first, char last) {
        return (first == '"' && last == '"')
                || (first == '\'' && last == '\'')
                || (first == '`' && last == '`');
    }

    private static final class HttpTransport implements Transport {
        @Override
        public String post(String endpoint, String apiKey, String requestBody)
                throws IOException {
            HttpURLConnection connection = (HttpURLConnection) new URL(endpoint).openConnection();
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(15000);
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
