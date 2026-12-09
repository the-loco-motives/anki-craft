package dev.ankicraft.forge;

import dev.ankicraft.AnkiCraft;
import dev.ankicraft.command.AnkiCraftCommands;
import dev.ankicraft.screen.AnkiCraftKeys;
import dev.ankicraft.screen.SettingsScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.loading.FMLPaths;

/** Forge glue: connects Forge events to the loader-independent code in common. */
final class AnkiCraftForgeClient {
    private AnkiCraftForgeClient() {}

    // ModLoadingContext.get() is deprecated in newer Forge builds; see AnkiCraftForge.
    @SuppressWarnings("removal")
    static void init(IEventBus modBus) {
        AnkiCraft.init(FMLPaths.CONFIGDIR.get());

        MinecraftForge.EVENT_BUS.addListener((RegisterClientCommandsEvent event) ->
                event.getDispatcher().register(AnkiCraftCommands.<CommandSourceStack>tree()));

        // The Config button in the mods list.
        ModLoadingContext.get().registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new ConfigScreenHandler.ConfigScreenFactory((minecraft, parent) -> new SettingsScreen(parent)));

        modBus.addListener((RegisterKeyMappingsEvent event) -> event.register(AnkiCraftKeys.REVIEW));
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent event) -> {
            if (event.phase == TickEvent.Phase.END) {
                AnkiCraftKeys.tick(Minecraft.getInstance());
            }
        });
    }
}
