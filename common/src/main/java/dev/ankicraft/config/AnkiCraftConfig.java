package dev.ankicraft.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import dev.ankicraft.AnkiCraft;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

/** Settings, saved to {@code config/ankicraft.json}. */
public final class AnkiCraftConfig {
    public static final String DEFAULT_HOST = "127.0.0.1";
    public static final int DEFAULT_PORT = 8765;
    public static final int DEFAULT_TIMEOUT_MS = 5000;
    public static final int MIN_TIMEOUT_MS = 500;
    public static final int MAX_TIMEOUT_MS = 60_000;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** Where AnkiConnect listens. Change it only if you changed AnkiConnect's own settings. */
    public String host = DEFAULT_HOST;
    public int port = DEFAULT_PORT;
    /** AnkiConnect's API key, if you set one in its config. Empty for none. */
    public String apiKey = "";
    /** How long to wait for Anki before giving up, in milliseconds. */
    public int timeoutMs = DEFAULT_TIMEOUT_MS;
    /** The deck opened last time, highlighted in the deck picker. */
    public String lastDeck = "";
    /** A deck to open straight away, skipping the deck picker. Empty to pick each time. */
    public String defaultDeck = "";
    /** Whether the review screen pauses a singleplayer game (multiplayer games never pause). */
    public boolean pauseGame = true;
    /** Whether the corner counter ("Anki: 43 due") is shown while playing. Off until switched on. */
    public boolean hud = false;

    public Duration timeout() {
        return Duration.ofMillis(timeoutMs);
    }

    /**
     * Reads the file, or writes one with the defaults if there is none. A file that can't be
     * read is left alone (so a typo doesn't wipe the player's settings) and the defaults are used.
     */
    public static AnkiCraftConfig load(Path file) {
        if (!Files.exists(file)) {
            AnkiCraftConfig defaults = new AnkiCraftConfig();
            defaults.save(file);
            return defaults;
        }
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            AnkiCraftConfig config = GSON.fromJson(reader, AnkiCraftConfig.class);
            return config == null ? new AnkiCraftConfig() : config.sanitized();
        } catch (IOException | JsonParseException e) {
            AnkiCraft.LOGGER.warn("Couldn't read {}, using the defaults: {}", file, e.getMessage());
            return new AnkiCraftConfig();
        }
    }

    public void save(Path file) {
        try {
            Files.createDirectories(file.getParent());
            try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                GSON.toJson(this, writer);
            }
        } catch (IOException e) {
            AnkiCraft.LOGGER.warn("Couldn't save {}: {}", file, e.getMessage());
        }
    }

    /** Replaces missing or out-of-range values with the defaults. */
    public AnkiCraftConfig sanitized() {
        if (host == null || host.isBlank()) {
            host = DEFAULT_HOST;
        }
        host = host.trim();
        if (port < 1 || port > 65535) {
            port = DEFAULT_PORT;
        }
        if (apiKey == null) {
            apiKey = "";
        }
        apiKey = apiKey.trim();
        if (lastDeck == null) {
            lastDeck = "";
        }
        if (defaultDeck == null) {
            defaultDeck = "";
        }
        if (timeoutMs < MIN_TIMEOUT_MS || timeoutMs > MAX_TIMEOUT_MS) {
            timeoutMs = DEFAULT_TIMEOUT_MS;
        }
        return this;
    }
}
