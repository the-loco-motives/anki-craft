package dev.ankicraft;

import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Loader-independent entry point. Each loader's client entrypoint calls {@link #init}. */
public final class AnkiCraft {
    public static final String MOD_ID = "ankicraft";
    public static final Logger LOGGER = LoggerFactory.getLogger("AnkiCraft");

    private static Path configDir;

    private AnkiCraft() {}

    public static void init(Path loaderConfigDir) {
        configDir = loaderConfigDir;
        LOGGER.info("AnkiCraft loaded (config dir: {})", configDir);
    }

    public static Path configDir() {
        return configDir;
    }
}
