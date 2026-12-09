package dev.ankicraft.screen;

import com.mojang.blaze3d.platform.NativeImage;
import dev.ankicraft.AnkiCraft;
import dev.ankicraft.anki.AnkiClient;
import dev.ankicraft.render.ImageDecoder;
import dev.ankicraft.render.ImageDecoder.Decoded;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.resources.Identifier;

/**
 * Card images as textures, fetched from Anki's media folder on first use. Fetching and decoding
 * happen off the game thread; the texture is made on the game thread, which then calls
 * {@code onLoaded} so the screen can lay the card out again.
 */
final class CardImages {
    private static final AtomicInteger NEXT_ID = new AtomicInteger();

    /** A loaded image: its texture, the texture's size, and the file's own size. */
    record Texture(Identifier id, int width, int height, int originalWidth, int originalHeight) {}

    private enum Status { LOADING, FAILED }

    private final AnkiClient client;
    private final Minecraft minecraft;
    private final Runnable onLoaded;
    /** A {@link Texture}, or a {@link Status} while loading or after failing. */
    private final Map<String, Object> entries = new HashMap<>();
    private int generation;
    private boolean closed;

    CardImages(AnkiClient client, Minecraft minecraft, Runnable onLoaded) {
        this.client = client;
        this.minecraft = minecraft;
        this.onLoaded = onLoaded;
    }

    /** The texture for a media file, or null while it loads or if it can't be shown. */
    Texture get(String file) {
        Object entry = entries.get(file);
        if (entry == null && !closed) {
            entries.put(file, Status.LOADING);
            load(file);
        }
        return entry instanceof Texture t ? t : null;
    }

    private void load(String file) {
        int requestedIn = generation;
        client.retrieveMediaFile(file)
                .thenApplyAsync(bytes -> bytes.flatMap(ImageDecoder::decode))
                .whenComplete((decoded, error) -> minecraft.execute(() -> {
                    if (closed || requestedIn != generation) {
                        return; // the card changed while this loaded
                    }
                    Optional<Decoded> image = error == null ? decoded : Optional.empty();
                    if (error != null) {
                        AnkiCraft.LOGGER.warn("Couldn't fetch card image {} from Anki: {}", file, error.toString());
                    } else if (image.isEmpty()) {
                        AnkiCraft.LOGGER.warn("Can't show card image {}: missing, or a format AnkiCraft can't read", file);
                    }
                    entries.put(file, image.isPresent() ? upload(image.get()) : Status.FAILED);
                    onLoaded.run();
                }));
    }

    private Texture upload(Decoded image) {
        NativeImage pixels = new NativeImage(image.width(), image.height(), false);
        int[] argb = image.argb();
        for (int y = 0; y < image.height(); y++) {
            for (int x = 0; x < image.width(); x++) {
                pixels.setPixel(x, y, argb[y * image.width() + x]);
            }
        }
        DynamicTexture texture = new DynamicTexture(() -> "AnkiCraft card image", pixels) {
            {
                // Smooth scaling: card images are usually drawn smaller or larger than their pixels.
                sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
            }
        };
        Identifier id = Identifier.fromNamespaceAndPath(AnkiCraft.MOD_ID, "card_image/" + NEXT_ID.getAndIncrement());
        minecraft.getTextureManager().register(id, texture);
        return new Texture(id, image.width(), image.height(), image.originalWidth(), image.originalHeight());
    }

    /** Frees every texture; images load again when next asked for. */
    void clear() {
        generation++;
        for (Object entry : entries.values()) {
            if (entry instanceof Texture t) {
                minecraft.getTextureManager().release(t.id());
            }
        }
        entries.clear();
    }

    void close() {
        clear();
        closed = true;
    }
}
