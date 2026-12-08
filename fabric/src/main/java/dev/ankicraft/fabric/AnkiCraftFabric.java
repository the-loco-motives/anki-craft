package dev.ankicraft.fabric;

import dev.ankicraft.AnkiCraft;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;

/** Fabric glue: connects Fabric API events to the loader-independent code in common. */
public final class AnkiCraftFabric implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        AnkiCraft.init(FabricLoader.getInstance().getConfigDir());
    }
}
