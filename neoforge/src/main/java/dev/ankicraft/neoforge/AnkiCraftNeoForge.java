package dev.ankicraft.neoforge;

import dev.ankicraft.AnkiCraft;
import dev.ankicraft.command.AnkiCraftCommands;
import dev.ankicraft.screen.AnkiCraftKeys;
import dev.ankicraft.screen.SettingsScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * NeoForge entrypoint: connects NeoForge events to the loader-independent code in common.
 * {@code dist = CLIENT} means NeoForge never loads this class on a dedicated server.
 */
@Mod(value = AnkiCraft.MOD_ID, dist = Dist.CLIENT)
public final class AnkiCraftNeoForge {
    public AnkiCraftNeoForge(IEventBus modBus, ModContainer container) {
        AnkiCraft.init(FMLPaths.CONFIGDIR.get());

        NeoForge.EVENT_BUS.addListener((RegisterClientCommandsEvent event) ->
                event.getDispatcher().register(AnkiCraftCommands.<CommandSourceStack>tree()));

        // The Config button in the mods list.
        container.registerExtensionPoint(IConfigScreenFactory.class, (mod, parent) -> new SettingsScreen(parent));

        modBus.addListener((RegisterKeyMappingsEvent event) -> event.register(AnkiCraftKeys.REVIEW));
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> AnkiCraftKeys.tick(Minecraft.getInstance()));
    }
}
