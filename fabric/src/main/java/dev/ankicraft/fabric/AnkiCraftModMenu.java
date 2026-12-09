package dev.ankicraft.fabric;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import dev.ankicraft.screen.SettingsScreen;

/** Gives the mod a settings button in Mod Menu. Only Mod Menu loads this class, so it's optional. */
public final class AnkiCraftModMenu implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return SettingsScreen::new;
    }
}
