package todolist.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import todolist.model.FocusSession;

class FocusHistoryStoreTest {

    @TempDir
    Path tempDir;

    @Test
    void appendsSessionsAndRoundTripsAcrossStoreInstances() throws Exception {
        Path file = tempDir.resolve("focus-history.json");
        FocusHistoryStore store = FocusHistoryStore.open(file);
        assertTrue(store.getAll().isEmpty());
        FocusSession linked = new FocusSession(7, "复习高数", 1500, 1500,
                LocalDateTime.of(2026, 12, 25, 9, 0),
                LocalDateTime.of(2026, 12, 25, 9, 25));
        FocusSession free = new FocusSession(0, "自由专注", 600, 540,
                LocalDateTime.of(2026, 12, 25, 10, 0),
                LocalDateTime.of(2026, 12, 25, 10, 9));

        store.append(linked);
        store.append(free);

        assertEquals(Arrays.asList(linked, free), store.getAll());
        assertTrue(Files.exists(file));
        FocusHistoryStore reopened = FocusHistoryStore.open(file);
        assertEquals(Arrays.asList(linked, free), reopened.getAll());
        Map<?, ?> root = (Map<?, ?>) JsonUtil.parse(
                new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
        assertEquals(Double.valueOf(1), root.get("version"));
        assertEquals(2, ((java.util.List<?>) root.get("sessions")).size());
    }

    @Test
    void malformedFileStartsEmptyAndCanBeReplacedByTheNextAppend() throws Exception {
        Path file = tempDir.resolve("focus-history.json");
        Files.write(file, "{broken".getBytes(StandardCharsets.UTF_8));
        FocusHistoryStore store = FocusHistoryStore.open(file);
        assertTrue(store.getAll().isEmpty());
        FocusSession session = new FocusSession(0, "自由专注", 300, 300,
                LocalDateTime.of(2026, 12, 25, 11, 0),
                LocalDateTime.of(2026, 12, 25, 11, 5));
        store.append(session);
        assertEquals(Arrays.asList(session), FocusHistoryStore.open(file).getAll());
    }

    @Test
    void missingFileIsEmptyAndUnwritablePathKeepsInMemoryHistory() throws Exception {
        Path missing = tempDir.resolve("missing.json");
        assertTrue(FocusHistoryStore.open(missing).getAll().isEmpty());
        assertFalse(Files.exists(missing));

        Path directoryPath = tempDir.resolve("history-is-a-directory");
        Files.createDirectories(directoryPath);
        FocusHistoryStore store = FocusHistoryStore.open(directoryPath);
        FocusSession session = new FocusSession(0, "自由专注", 60, 60,
                LocalDateTime.of(2026, 12, 25, 12, 0),
                LocalDateTime.of(2026, 12, 25, 12, 1));
        store.append(session);
        assertEquals(Arrays.asList(session), store.getAll());
    }
}
