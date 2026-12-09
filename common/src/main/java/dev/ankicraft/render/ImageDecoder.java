package dev.ankicraft.render;

import com.twelvemonkeys.imageio.plugins.webp.WebPImageReaderSpi;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Optional;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;

/**
 * Decodes a card's image file and shrinks it to a size worth uploading as a texture. Runs off the
 * game thread. PNG, JPEG, GIF (first frame) and BMP go through the JDK's ImageIO; WebP through the
 * bundled TwelveMonkeys reader, called directly so it works whatever class loader the game uses.
 * SVG and other formats come back empty, and the card shows a placeholder.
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
            image = isWebP(bytes) ? readWebP(bytes) : ImageIO.read(new ByteArrayInputStream(bytes));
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

    /** "RIFF", a size, then "WEBP". */
    static boolean isWebP(byte[] b) {
        return b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P';
    }

    private static BufferedImage readWebP(byte[] bytes) throws IOException {
        ImageReader reader = new WebPImageReaderSpi().createReaderInstance(null);
        try (ImageInputStream in = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            reader.setInput(in);
            return reader.read(0);
        } finally {
            reader.dispose();
        }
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
