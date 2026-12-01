package com.utp.util;

import jakarta.servlet.http.Part;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ProductImageStorageTest {
    @TempDir Path temporaryDirectory;

    @Test
    void storesOnlyAValidatedRasterImageUnderGeneratedName() throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", output);

        String url = ProductImageStorage.store(new TestPart("image/png", output.toByteArray()), temporaryDirectory);
        assertTrue(ProductImageStorage.isManagedPath(url));
        Path saved = temporaryDirectory.resolve("products").resolve(url.substring("/product-image/".length()));
        assertTrue(Files.isRegularFile(saved));
        assertEquals(output.size(), Files.size(saved));
    }

    @Test
    void rejectsSvgAndInvalidPngContent() {
        assertThrows(IOException.class, () -> ProductImageStorage.store(
                new TestPart("image/svg+xml", "<svg/>".getBytes(java.nio.charset.StandardCharsets.UTF_8)), temporaryDirectory));
        assertThrows(IOException.class, () -> ProductImageStorage.store(
                new TestPart("image/png", new byte[]{(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10}), temporaryDirectory));
    }

    private record TestPart(String contentType, byte[] bytes) implements Part {
        @Override public InputStream getInputStream() { return new ByteArrayInputStream(bytes); }
        @Override public String getContentType() { return contentType; }
        @Override public String getName() { return "uploadImage"; }
        @Override public String getSubmittedFileName() { return "fake.png"; }
        @Override public long getSize() { return bytes.length; }
        @Override public void write(String fileName) { }
        @Override public void delete() { }
        @Override public String getHeader(String name) { return null; }
        @Override public Collection<String> getHeaders(String name) { return List.of(); }
        @Override public Collection<String> getHeaderNames() { return List.of(); }
    }
}
