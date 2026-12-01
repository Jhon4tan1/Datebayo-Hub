package com.utp.util;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

class SecureImageTest {
    @Test
    void acceptsOnlyActuallyDecodableJpegOrPngWithinLimits() throws Exception {
        BufferedImage image = new BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(image, "png", output));
        SecureImage.Verified verified = SecureImage.verify(output.toByteArray());
        assertEquals("image/png", verified.mimeType());
        assertEquals(".png", verified.extension());
    }

    @Test
    void rejectsFakeHeaderAndOversizedImages() {
        assertThrows(IOException.class, () -> SecureImage.verify(
                new byte[]{(byte) 0x89, 'P', 'N', 'G', 0, 0, 0, 0, 0, 0, 0, 0}));
        assertThrows(IOException.class, () -> SecureImage.verify(new byte[SecureImage.MAX_BYTES + 1]));
    }
}