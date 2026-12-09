package dev.ankicraft;

import dev.ankicraft.anki.AnkiClient;
import dev.ankicraft.anki.AnkiConnectClient;
import dev.ankicraft.config.AnkiCraftConfig;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Loader-independent entry point. Each loader's client entrypoint calls {@link #init}. */
public final class AnkiCraft {
    public static final String MOD_ID = "ankicraft";
    public static final Logger LOGGER = LoggerFactory.getLogger("AnkiCraft");

    private static Path configFile;
    private static AnkiCraftConfig config;
    private static AnkiClient client;

    private AnkiCraft() {}

    public static void init(Path loaderConfigDir) {
        configFile = loaderConfigDir.resolve(MOD_ID + ".json");
        config = AnkiCraftConfig.load(configFile);
        client = clientFor(config);
        LOGGER.info("AnkiCraft loaded (AnkiConnect at {})", client.address());
    }

    /** A client for the connection settings in {@code settings}. */
    public static AnkiClient clientFor(AnkiCraftConfig settings) {
        return new AnkiConnectClient(settings.host, settings.port, settings.apiKey, settings.timeout());
    }

    /** Saves the settings after the player changed them, and reconnects with the new ones. */
    public static void saveConfig() {
        config.sanitized().save(configFile);
        client = clientFor(config);
    }

    public static AnkiCraftConfig config() {
        return config;
    }

    public static AnkiClient client() {
        return client;
    }

    /** Saves the deck the player opened, so the picker highlights it next time. */
    public static void rememberDeck(String deck) {
        if (!deck.equals(config.lastDeck)) {
            config.lastDeck = deck;
            config.save(configFile);
        }
    }
}
