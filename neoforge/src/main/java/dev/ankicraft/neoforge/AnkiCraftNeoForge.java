package dev.ankicraft.neoforge;

import dev.ankicraft.AnkiCraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;

/**
 * NeoForge entrypoint: connects NeoForge events to the loader-independent code in common.
 * {@code dist = CLIENT} means NeoForge never loads this class on a dedicated server.
 */
@Mod(value = AnkiCraft.MOD_ID, dist = Dist.CLIENT)
public final class AnkiCraftNeoForge {
    public AnkiCraftNeoForge(IEventBus modBus, ModContainer container) {
        AnkiCraft.init(FMLPaths.CONFIGDIR.get());
    }
}
