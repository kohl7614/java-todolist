package todolist.agent;

/**
 * LlmTaskPlanner 的内部连接参数。v2.7 起它不是用户可见设置，不做持久化：
 * API Key 由 {@link DeepSeekConfig} 从本机环境变量读取，不会写入日志或任务数据。
 */
public final class LlmSettings {

    private final boolean enabled;
    private final String endpoint;
    private final String model;
    private final String apiKey;

    public LlmSettings(boolean enabled, String endpoint, String model, String apiKey) {
        this.enabled = enabled;
        this.endpoint = endpoint == null ? "" : endpoint.trim();
        this.model = model == null ? "" : model.trim();
        this.apiKey = apiKey == null ? "" : apiKey.trim();
    }

    public static LlmSettings disabled() {
        return new LlmSettings(false, "", "", "");
    }

    public boolean isEnabled() {
        return enabled;
    }

    public String getEndpoint() {
        return endpoint;
    }

    public String getModel() {
        return model;
    }

    public String getApiKey() {
        return apiKey;
    }

    /** 启用且 endpoint 为 http(s) 完整 URL、model 与 apiKey 非空。 */
    public boolean isConfigured() {
        return enabled && isHttpUrl(endpoint)
                && !model.isEmpty() && !apiKey.isEmpty();
    }

    public static boolean isHttpUrl(String value) {
        if (value == null) {
            return false;
        }
        String v = value.trim();
        return (v.startsWith("http://") || v.startsWith("https://"))
                && v.length() > "https://".length();
    }

}
