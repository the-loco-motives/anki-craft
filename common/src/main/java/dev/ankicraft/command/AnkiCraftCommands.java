package dev.ankicraft.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.ankicraft.AnkiCraft;
import dev.ankicraft.anki.AnkiClient;
import dev.ankicraft.anki.AnkiConnectClient;
import dev.ankicraft.anki.AnkiException;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * The {@code /ankicraft} client command. The tree is built here for any command source type,
 * so Fabric (FabricClientCommandSource) and Forge/NeoForge (CommandSourceStack) register the same one.
 */
public final class AnkiCraftCommands {
    private AnkiCraftCommands() {}

    public static <S> LiteralArgumentBuilder<S> tree() {
        return LiteralArgumentBuilder.<S>literal(AnkiCraft.MOD_ID)
                .then(LiteralArgumentBuilder.<S>literal("ping").executes(context -> ping()));
    }

    /** Asks AnkiConnect for its version and reports the outcome in chat. Never blocks. */
    private static int ping() {
        AnkiClient client = AnkiCraft.client();
        String address = client.address();
        showInChat(Component.translatable("ankicraft.ping.checking", address).withStyle(ChatFormatting.GRAY));
        client.checkVersion().whenComplete((version, error) -> showInChat(error == null
                ? Component.translatable("ankicraft.ping.ok", version).withStyle(ChatFormatting.GREEN)
                : describe(AnkiException.unwrap(error), address).withStyle(ChatFormatting.RED)));
        return Command.SINGLE_SUCCESS;
    }

    /** A chat line explaining a failure, with what the player can do about it. */
    public static MutableComponent describe(AnkiException error, String address) {
        return switch (error.kind()) {
            case NOT_RUNNING -> Component.translatable("ankicraft.error.not_running", address);
            case TIMEOUT -> Component.translatable("ankicraft.error.timeout", seconds(AnkiCraft.config().timeoutMs));
            case API_KEY -> Component.translatable("ankicraft.error.api_key");
            case BAD_VERSION -> Component.translatable("ankicraft.error.bad_version",
                    error.detail(), AnkiConnectClient.API_VERSION);
            case API_ERROR -> Component.translatable("ankicraft.error.api_error", error.detail());
            case BAD_RESPONSE -> Component.translatable("ankicraft.error.bad_response", address);
        };
    }

    /** "5" for 5000 ms, "2.5" for 2500 ms. */
    private static String seconds(int millis) {
        return millis % 1000 == 0 ? String.valueOf(millis / 1000) : String.valueOf(millis / 1000.0);
    }

    /**
     * Adds a line to the chat on the game thread (callbacks arrive on HTTP threads). 26.x no
     * longer exposes the chat component through Gui, so this goes through its chat listener,
     * like a system message from the server.
     */
    private static void showInChat(Component message) {
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.execute(() -> minecraft.gui.chatListener().handleSystemMessage(message, false));
    }
}
