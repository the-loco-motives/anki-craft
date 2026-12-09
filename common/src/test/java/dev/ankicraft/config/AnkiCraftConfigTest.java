package dev.ankicraft.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AnkiCraftConfigTest {
    @TempDir
    Path dir;

    private Path write(String json) throws IOException {
        Path file = dir.resolve("ankicraft.json");
        Files.writeString(file, json, StandardCharsets.UTF_8);
        return file;
    }

    @Test
    void writesDefaultsWhenThereIsNoFile() throws IOException {
        Path file = dir.resolve("config").resolve("ankicraft.json");

        AnkiCraftConfig config = AnkiCraftConfig.load(file);

        assertEquals("127.0.0.1", config.host);
        assertEquals(8765, config.port);
        assertEquals("", config.apiKey);
        assertEquals(5000, config.timeoutMs);
        assertTrue(Files.readString(file).contains("\"port\": 8765"));
    }

    @Test
    void readsTheFile() throws IOException {
        AnkiCraftConfig config = AnkiCraftConfig.load(write(
                "{\"host\": \"localhost\", \"port\": 9000, \"apiKey\": \" secret \", \"timeoutMs\": 8000}"));

        assertEquals("localhost", config.host);
        assertEquals(9000, config.port);
        assertEquals("secret", config.apiKey);
        assertEquals(8000, config.timeoutMs);
    }

    @Test
    void fillsMissingAndInvalidValuesWithDefaults() throws IOException {
        AnkiCraftConfig config = AnkiCraftConfig.load(write(
                "{\"host\": \"  \", \"port\": 70000, \"apiKey\": null, \"timeoutMs\": 10}"));

        assertEquals("127.0.0.1", config.host);
        assertEquals(8765, config.port);
        assertEquals("", config.apiKey);
        assertEquals(5000, config.timeoutMs);
    }

    @Test
    void filesFromOlderVersionsGetTheNewSettingsDefaults() throws IOException {
        AnkiCraftConfig config = AnkiCraftConfig.load(write(
                "{\"host\": \"127.0.0.1\", \"port\": 8765, \"defaultDeck\": null, \"timeoutMs\": 999999}"));

        assertEquals("", config.defaultDeck);
        assertTrue(config.pauseGame);
        assertFalse(config.hud, "the due counter is off unless switched on");
        assertEquals(5000, config.timeoutMs, "over a minute is out of range");
    }

    @Test
    void keepsABrokenFileAndUsesDefaults() throws IOException {
        Path file = write("{\"port\": 9000,,,");

        AnkiCraftConfig config = AnkiCraftConfig.load(file);

        assertEquals(8765, config.port);
        assertEquals("{\"port\": 9000,,,", Files.readString(file), "the player's file is left alone");
    }
}
