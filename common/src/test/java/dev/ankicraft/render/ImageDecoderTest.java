package dev.ankicraft.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class ImageDecoderTest {
    private static byte[] encode(int width, int height, int argb, String format) throws IOException {
        int type = format.equals("png") ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        BufferedImage image = new BufferedImage(width, height, type);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                image.setRGB(x, y, argb);
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, format, out);
        return out.toByteArray();
    }

    @Test
    void smallImagesKeepTheirSizeAndPixels() throws IOException {
        ImageDecoder.Decoded d = ImageDecoder.decode(encode(3, 2, 0x80FF0000, "png")).orElseThrow();
        assertEquals(3, d.width());
        assertEquals(2, d.height());
        assertEquals(0x80FF0000, d.argb()[0]);
        assertEquals(6, d.argb().length);
    }

    @Test
    void bigImagesShrinkKeepingTheirShape() throws IOException {
        ImageDecoder.Decoded d = ImageDecoder.decode(encode(2000, 1000, 0xFF00FF00, "jpg")).orElseThrow();
        assertEquals(ImageDecoder.MAX_SIDE, d.width());
        assertEquals(ImageDecoder.MAX_SIDE / 2, d.height());
        assertEquals(2000, d.originalWidth());
        assertEquals(1000, d.originalHeight());
        int green = d.argb()[d.argb().length / 2] >> 8 & 0xFF;
        assertTrue(green > 200, "the colour survives shrinking");
    }

    @Test
    void unreadableFilesComeBackEmpty() {
        assertTrue(ImageDecoder.decode(new byte[] {1, 2, 3}).isEmpty());
        assertTrue(ImageDecoder.decode("RIFF....WEBPVP8 ".getBytes()).isEmpty());
    }

    @Test
    void readsWebP() {
        byte[] webp = solidLosslessWebP(4, 3, 0xFF, 0x20, 0xC0, 0x40);
        assertTrue(ImageDecoder.isWebP(webp));
        ImageDecoder.Decoded d = ImageDecoder.decode(webp).orElseThrow();
        assertEquals(4, d.width());
        assertEquals(3, d.height());
        assertEquals(0xFF20C040, d.argb()[5]);
    }

    /**
     * A lossless (VP8L) WebP of one colour: no transforms, and each of the five prefix codes has a
     * single symbol, so the pixels themselves take no bits at all.
     */
    private static byte[] solidLosslessWebP(int width, int height, int a, int r, int g, int b) {
        Bits bits = new Bits();
        bits.write(width - 1, 14).write(height - 1, 14).write(1, 1).write(0, 3); // size, alpha used, version
        bits.write(0, 1).write(0, 1).write(0, 1); // no transform, no colour cache, no meta prefix codes
        for (int symbol : new int[] {g, r, b, a, 0}) { // green, red, blue, alpha, distance
            bits.write(1, 1).write(0, 1).write(1, 1).write(symbol, 8); // simple code, 1 symbol, 8-bit
        }
        byte[] stream = bits.bytes();
        int chunk = 1 + stream.length;
        int padded = chunk + (chunk & 1);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes("RIFF".getBytes());
        writeLe32(out, 4 + 8 + padded);
        out.writeBytes("WEBPVP8L".getBytes());
        writeLe32(out, chunk);
        out.write(0x2F);
        out.writeBytes(stream);
        if ((chunk & 1) == 1) {
            out.write(0);
        }
        return out.toByteArray();
    }

    private static void writeLe32(ByteArrayOutputStream out, int v) {
        out.write(v & 0xFF);
        out.write(v >> 8 & 0xFF);
        out.write(v >> 16 & 0xFF);
        out.write(v >> 24 & 0xFF);
    }

    /** Writes bits least-significant first, the way VP8L reads them. */
    private static final class Bits {
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();
        private int current;
        private int count;

        Bits write(int value, int n) {
            for (int i = 0; i < n; i++) {
                current |= (value >> i & 1) << count;
                if (++count == 8) {
                    out.write(current);
                    current = 0;
                    count = 0;
                }
            }
            return this;
        }

        byte[] bytes() {
            if (count > 0) {
                out.write(current);
                current = 0;
                count = 0;
            }
            return out.toByteArray();
        }
    }
}
