package todolist.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DeepSeekConfigTest {

    @TempDir
    Path temp;

    @Test
    void readsTheApiKeyFromTheEnvironmentFirst() throws Exception {
        Path zshrc = temp.resolve(".zshrc");
        Files.write(zshrc, Collections.singletonList("export DEEPSEEK_API_KEY=file-key"));
        Map<String, String> env = new HashMap<String, String>();
        env.put("DEEPSEEK_API_KEY", "  env-key  ");

        DeepSeekConfig config = DeepSeekConfig.resolve(env, zshrc);

        assertEquals("env-key", config.getApiKey());
        assertTrue(config.isConfigured());
        assertEquals("https://api.deepseek.com/chat/completions", config.getEndpoint());
        assertEquals("deepseek-flash", config.getModel());
        assertEquals("DeepSeek Flash 1214", config.getDisplayName());
    }

    @Test
    void fallsBackToTheExportLineInLocalZshrc() throws Exception {
        Path zshrc = temp.resolve(".zshrc");
        Files.write(zshrc, java.util.Arrays.asList(
                "# local development settings",
                "export DEEPSEEK_API_KEY=\"local-key\"   # local development key",
                "export OTHER_SETTING=ignored"));

        DeepSeekConfig config = DeepSeekConfig.resolve(
                Collections.<String, String>emptyMap(), zshrc);

        assertEquals("local-key", config.getApiKey());
        assertTrue(config.isConfigured());

        Path singleQuoted = temp.resolve(".zshrc-single");
        Files.write(singleQuoted, Collections.singletonList(
                "export DEEPSEEK_API_KEY='single-key' # another comment"));
        assertEquals("single-key", DeepSeekConfig.resolve(
                Collections.<String, String>emptyMap(), singleQuoted).getApiKey());
    }

    @Test
    void missingEnvironmentAndMissingOrDisabledFileMeanNotConfigured() throws Exception {
        DeepSeekConfig missing = DeepSeekConfig.resolve(
                Collections.<String, String>emptyMap(), temp.resolve("does-not-exist"));
        assertFalse(missing.isConfigured());
        assertEquals("", missing.getApiKey());

        Path zshrc = temp.resolve(".zshrc");
        Files.write(zshrc, java.util.Arrays.asList(
                "# DEEPSEEK_API_KEY=commented-out",
                "SOME_OTHER_KEY=value"));
        assertFalse(DeepSeekConfig.resolve(
                Collections.<String, String>emptyMap(), zshrc).isConfigured());
    }
}
