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
}
