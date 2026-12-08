package dev.ankicraft.forge;

import dev.ankicraft.AnkiCraft;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.loading.FMLPaths;

/** Forge glue: connects Forge events to the loader-independent code in common. */
final class AnkiCraftForgeClient {
    private AnkiCraftForgeClient() {}

    static void init(IEventBus modBus) {
        AnkiCraft.init(FMLPaths.CONFIGDIR.get());
    }
}
