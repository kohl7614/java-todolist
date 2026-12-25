package todolist.agent;

import java.util.prefs.Preferences;

/**
 * 可选联网增强配置。默认关闭；apiKey 只保存在本机 Java Preferences（未加密），
 * 不会写入日志或任务数据。
 */
public final class LlmSettings {

    private static final String PREFIX = "llm.";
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

    public static LlmSettings load() {
        try {
            Preferences prefs = Preferences.userNodeForPackage(LlmSettings.class);
            return new LlmSettings(prefs.getBoolean(PREFIX + "enabled", false),
                    prefs.get(PREFIX + "endpoint", ""),
                    prefs.get(PREFIX + "model", ""),
                    prefs.get(PREFIX + "apiKey", ""));
        } catch (RuntimeException e) {
            return disabled();
        }
    }

    public void save() {
        try {
            Preferences prefs = Preferences.userNodeForPackage(LlmSettings.class);
            prefs.putBoolean(PREFIX + "enabled", enabled);
            prefs.put(PREFIX + "endpoint", endpoint);
            prefs.put(PREFIX + "model", model);
            prefs.put(PREFIX + "apiKey", apiKey);
            prefs.flush();
        } catch (Exception ignored) {
            // 无 Preferences 权限时本次运行仍使用内存中的设置。
        }
    }
}
