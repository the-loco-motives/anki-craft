package dev.ankicraft.fabric;

import dev.ankicraft.AnkiCraft;
import dev.ankicraft.command.AnkiCraftCommands;
import dev.ankicraft.screen.AnkiCraftClient;
import dev.ankicraft.screen.AnkiCraftKeys;
import dev.ankicraft.screen.AnkiHud;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.loader.api.FabricLoader;

/** Fabric glue: connects Fabric API events to the loader-independent code in common. */
public final class AnkiCraftFabric implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        AnkiCraft.init(FabricLoader.getInstance().getConfigDir());

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(AnkiCraftCommands.<FabricClientCommandSource>tree()));

        KeyBindingHelper.registerKeyBinding(AnkiCraftKeys.REVIEW);
        KeyBindingHelper.registerKeyBinding(AnkiCraftKeys.TOGGLE_HUD);
        ClientTickEvents.END_CLIENT_TICK.register(AnkiCraftClient::tick);
        HudRenderCallback.EVENT.register((graphics, tickDelta) -> AnkiHud.render(graphics));
    }
}
