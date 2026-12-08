package dev.ankicraft.forge;

import dev.ankicraft.AnkiCraft;
import dev.ankicraft.command.AnkiCraftCommands;
import dev.ankicraft.screen.AnkiCraftKeys;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.loading.FMLPaths;

/** Forge glue: connects Forge events to the loader-independent code in common. */
final class AnkiCraftForgeClient {
    private AnkiCraftForgeClient() {}

    static void init(IEventBus modBus) {
        AnkiCraft.init(FMLPaths.CONFIGDIR.get());

        MinecraftForge.EVENT_BUS.addListener((RegisterClientCommandsEvent event) ->
                event.getDispatcher().register(AnkiCraftCommands.<CommandSourceStack>tree()));

        modBus.addListener((RegisterKeyMappingsEvent event) -> event.register(AnkiCraftKeys.REVIEW));
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent event) -> {
            if (event.phase == TickEvent.Phase.END) {
                AnkiCraftKeys.tick(Minecraft.getInstance());
            }
        });
    }
}
