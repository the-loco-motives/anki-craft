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

    private static AnkiCraftConfig config;
    private static AnkiClient client;

    private AnkiCraft() {}

    public static void init(Path loaderConfigDir) {
        config = AnkiCraftConfig.load(loaderConfigDir.resolve(MOD_ID + ".json"));
        client = new AnkiConnectClient(config.host, config.port, config.apiKey, config.timeout());
        LOGGER.info("AnkiCraft loaded (AnkiConnect at {})", client.address());
    }

    public static AnkiCraftConfig config() {
        return config;
    }

    public static AnkiClient client() {
        return client;
    }
}
