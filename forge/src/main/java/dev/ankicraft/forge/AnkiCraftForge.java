package dev.ankicraft.forge;

import dev.ankicraft.AnkiCraft;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;

/**
 * Forge entrypoint. The mod is client-only: on a dedicated server it loads and does nothing,
 * and client classes are kept in {@link AnkiCraftForgeClient} so the server never touches them.
 */
@Mod(AnkiCraft.MOD_ID)
public final class AnkiCraftForge {
    // FMLJavaModLoadingContext.get() is deprecated in newer Forge builds, but its replacement
    // (constructor injection) is missing from older 1.20.1 builds that modpacks still use.
    @SuppressWarnings("removal")
    public AnkiCraftForge() {
        if (FMLEnvironment.dist.isClient()) {
            AnkiCraftForgeClient.init(FMLJavaModLoadingContext.get().getModEventBus());
        }
    }
}
