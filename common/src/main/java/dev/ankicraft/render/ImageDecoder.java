package dev.ankicraft.render;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Optional;
import javax.imageio.ImageIO;

/**
 * Decodes a card's image file with the JDK's ImageIO (PNG, JPEG, GIF's first frame, BMP) and
 * shrinks it to a size worth uploading as a texture. Runs off the game thread. WebP, SVG and other
 * formats ImageIO doesn't read come back empty, and the card shows a placeholder.
 */
public final class ImageDecoder {
    /** Largest side of the texture; a card never shows an image bigger than this on screen. */
    public static final int MAX_SIDE = 512;

    /**
     * @param argb           pixels row by row, 0xAARRGGBB
     * @param originalWidth  the file's own size, before shrinking, for layout
     */
    public record Decoded(int width, int height, int[] argb, int originalWidth, int originalHeight) {}

    private ImageDecoder() {}

    public static Optional<Decoded> decode(byte[] bytes) {
        BufferedImage image;
        try {
            image = ImageIO.read(new ByteArrayInputStream(bytes));
        } catch (IOException | RuntimeException e) { // corrupt files can throw unchecked exceptions too
            return Optional.empty();
        }
        if (image == null || image.getWidth() <= 0 || image.getHeight() <= 0) {
            return Optional.empty();
        }
        int ow = image.getWidth();
        int oh = image.getHeight();
        double scale = Math.min(1.0, (double) MAX_SIDE / Math.max(ow, oh));
        int w = Math.max(1, (int) Math.round(ow * scale));
        int h = Math.max(1, (int) Math.round(oh * scale));
        BufferedImage scaled = shrink(image, w, h);
        int[] argb = scaled.getRGB(0, 0, w, h, null, 0, w);
        return Optional.of(new Decoded(w, h, argb, ow, oh));
    }

    /** Halves repeatedly, then one bilinear step, so big photos don't turn to noise. */
    private static BufferedImage shrink(BufferedImage image, int w, int h) {
        BufferedImage current = image;
        int cw = image.getWidth();
        int ch = image.getHeight();
        do {
            cw = Math.max(w, cw / 2 >= w ? cw / 2 : w);
            ch = Math.max(h, ch / 2 >= h ? ch / 2 : h);
            BufferedImage next = new BufferedImage(cw, ch, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = next.createGraphics();
            try {
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                g.drawImage(current, 0, 0, cw, ch, null);
            } finally {
                g.dispose();
            }
            current = next;
        } while (cw != w || ch != h);
        return current;
    }
}
