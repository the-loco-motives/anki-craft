package dev.ankicraft.fabric;

import dev.ankicraft.AnkiCraft;
import dev.ankicraft.command.AnkiCraftCommands;
import dev.ankicraft.screen.AnkiCraftKeys;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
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

        KeyMappingHelper.registerKeyMapping(AnkiCraftKeys.REVIEW);
        ClientTickEvents.END_CLIENT_TICK.register(AnkiCraftKeys::tick);
    }
}
