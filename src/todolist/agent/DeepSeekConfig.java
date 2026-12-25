package todolist.agent;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;

/**
 * v2.7 的固定 DeepSeek 连接配置。不再提供设置界面，也不再使用 Preferences：
 * API Key 从本机环境变量 DEEPSEEK_API_KEY 读取；如果当前进程没有该变量
 * （例如从 Finder 双击启动），再只读地尝试 ~/.zshrc 里的同名 export 行。
 * API Key 永远不会被输出、写入日志或提交进仓库。
 */
public final class DeepSeekConfig {

    public static final String ENDPOINT = "https://api.deepseek.com/chat/completions";
    public static final String MODEL = "deepseek-flash";
    public static final String DISPLAY_NAME = "DeepSeek Flash 1214";
    public static final String API_KEY_ENV = "DEEPSEEK_API_KEY";

    private final String apiKey;

    public DeepSeekConfig(String apiKey) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
    }

    public boolean isConfigured() {
        return !apiKey.isEmpty();
    }

    public String getApiKey() {
        return apiKey;
    }

    public String getEndpoint() {
        return ENDPOINT;
    }

    public String getModel() {
        return MODEL;
    }

    public String getDisplayName() {
        return DISPLAY_NAME;
    }

    /** 当前运行的常规入口；读取环境变量，缺省时回退读取用户 .zshrc 的 export 行。 */
    public static DeepSeekConfig load() {
        String home = System.getProperty("user.home", ".");
        return resolve(System.getenv(), Paths.get(home, ".zshrc"));
    }

    static DeepSeekConfig resolve(Map<String, String> environment, Path zshrc) {
        String fromEnv = environment == null ? null : environment.get(API_KEY_ENV);
        if (fromEnv != null && !fromEnv.trim().isEmpty()) {
            return new DeepSeekConfig(fromEnv);
        }
        return new DeepSeekConfig(readFromZshrc(zshrc));
    }

    /**
     * 只识别形如 export DEEPSEEK_API_KEY=... 的赋值，不执行 shell，也不展开变量。
     * 文件不存在/不可读时按未配置处理。
     */
    private static String readFromZshrc(Path zshrc) {
        if (zshrc == null || !Files.isRegularFile(zshrc)) {
            return "";
        }
        List<String> lines;
        try {
            lines = Files.readAllLines(zshrc, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
        String found = "";
        for (String raw : lines) {
            String line = raw == null ? "" : raw.trim();
            if (line.startsWith("export ")) {
                line = line.substring("export ".length()).trim();
            }
            if (!line.startsWith(API_KEY_ENV)) {
                continue;
            }
            String rest = line.substring(API_KEY_ENV.length()).trim();
            if (!rest.startsWith("=")) {
                continue;
            }
            String value = rest.substring(1).trim();
            int comment = commentStart(value);
            if (comment >= 0) {
                value = value.substring(0, comment).trim();
            }
            if (value.length() >= 2 && ((value.startsWith("\"") && value.endsWith("\""))
                    || (value.startsWith("'") && value.endsWith("'")))) {
                value = value.substring(1, value.length() - 1);
            } else {
                int whitespace = firstWhitespace(value);
                if (whitespace >= 0) {
                    value = value.substring(0, whitespace);
                }
            }
            if (!value.trim().isEmpty()) {
                found = value.trim();
            }
        }
        return found;
    }

    private static int commentStart(String value) {
        boolean quoted = false;
        char quote = 0;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if ((c == '"' || c == '\'') && (i == 0 || value.charAt(i - 1) != '\\')) {
                if (quoted && c == quote) {
                    quoted = false;
                } else if (!quoted) {
                    quoted = true;
                    quote = c;
                }
            } else if (c == '#' && !quoted && (i == 0 || Character.isWhitespace(value.charAt(i - 1)))) {
                return i;
            }
        }
        return -1;
    }

    private static int firstWhitespace(String value) {
        for (int i = 0; i < value.length(); i++) {
            if (Character.isWhitespace(value.charAt(i))) {
                return i;
            }
        }
        return -1;
    }

    /** 兼容既有 LlmTaskPlanner 的参数对象；不属于用户可见的设置。 */
    public LlmSettings toLlmSettings() {
        return new LlmSettings(isConfigured(), ENDPOINT, MODEL, apiKey);
    }
}
