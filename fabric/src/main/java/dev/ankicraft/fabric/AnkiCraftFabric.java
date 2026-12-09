package dev.ankicraft.fabric;

import dev.ankicraft.AnkiCraft;
import dev.ankicraft.command.AnkiCraftCommands;
import dev.ankicraft.screen.AnkiCraftClient;
import dev.ankicraft.screen.AnkiCraftKeys;
import dev.ankicraft.screen.AnkiHud;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.Identifier;

/** Fabric glue: connects Fabric API events to the loader-independent code in common. */
public final class AnkiCraftFabric implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        AnkiCraft.init(FabricLoader.getInstance().getConfigDir());

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(AnkiCraftCommands.<FabricClientCommandSource>tree()));

        KeyMappingHelper.registerKeyMapping(AnkiCraftKeys.REVIEW);
        KeyMappingHelper.registerKeyMapping(AnkiCraftKeys.TOGGLE_HUD);
        ClientTickEvents.END_CLIENT_TICK.register(AnkiCraftClient::tick);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(AnkiCraft.MOD_ID, "due_counter"),
                (graphics, deltaTracker) -> AnkiHud.render(graphics));
    }
}
