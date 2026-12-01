package com.utp.util;

import com.utp.config.AppConfig;
import jakarta.servlet.http.Part;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Locale;
import java.util.UUID;

/** Almacén local de imágenes de catálogo, fuera de la raíz pública del WAR. */
public final class ProductImageStorage {
    private static final int MAX_BYTES = 5 * 1024 * 1024;
    private ProductImageStorage() { }

    public static String store(Part part) throws IOException {
        return store(part, AppConfig.uploadsDir());
    }

    static String store(Part part, Path uploadsDir) throws IOException {
        if (part == null || part.getSize() < 1 || part.getSize() > MAX_BYTES)
            throw new IOException("El archivo está vacío o supera 5 MB");
        String mime = part.getContentType() == null ? "" : part.getContentType().toLowerCase(Locale.ROOT);
        byte[] bytes;
        try (var in = part.getInputStream()) { bytes = in.readNBytes(MAX_BYTES + 1); }
        if (bytes.length < 1 || bytes.length > MAX_BYTES) throw new IOException("El tamaño de imagen no es válido");
        String extension = detectExtension(bytes);
        String expectedMime = switch (extension) { case "png" -> "image/png"; case "jpg" -> "image/jpeg"; case "webp" -> "image/webp"; default -> ""; };
        if (extension.isEmpty() || !expectedMime.equals(mime)) throw new IOException("Solo se aceptan imágenes PNG, JPEG o WebP válidas");
        validateImage(bytes, extension);

        Path root = uploadsDir.toAbsolutePath().normalize().resolve("products").normalize();
        Files.createDirectories(root);
        Path realRoot = root.toRealPath();
        String name = UUID.randomUUID().toString().replace("-", "") + "." + extension;
        Path target = realRoot.resolve(name).normalize();
        if (!target.startsWith(realRoot)) throw new IOException("Ruta de archivo no válida");
        Files.write(target, bytes, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        return "/product-image/" + name;
    }

    private static void validateImage(byte[] bytes, String extension) throws IOException {
        if ("webp".equals(extension)) {
            if (bytes.length < 30 || readLittleEndianInt(bytes, 4) != bytes.length - 8) {
                throw new IOException("El contenedor WebP no es válido");
            }
            String chunk = new String(bytes, 12, 4, java.nio.charset.StandardCharsets.US_ASCII);
            long chunkLength = Integer.toUnsignedLong(readLittleEndianInt(bytes, 16));
            if (!("VP8 ".equals(chunk) || "VP8L".equals(chunk) || "VP8X".equals(chunk))
                    || chunkLength < 1 || chunkLength + 20 > bytes.length) {
                throw new IOException("La imagen WebP no contiene un bloque de imagen válido");
            }
            return;
        }
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            if (input == null) throw new IOException("La imagen no se pudo leer");
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IOException("El archivo no contiene una imagen válida");
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                int width = reader.getWidth(0), height = reader.getHeight(0);
                if (width < 1 || height < 1 || width > 10000 || height > 10000
                        || (long) width * height > 40_000_000L) {
                    throw new IOException("Las dimensiones de la imagen exceden el límite permitido");
                }
            } finally { reader.dispose(); }
        }
    }

    private static int readLittleEndianInt(byte[] bytes, int offset) {
        return (bytes[offset] & 255) | ((bytes[offset + 1] & 255) << 8)
                | ((bytes[offset + 2] & 255) << 16) | ((bytes[offset + 3] & 255) << 24);
    }

    private static String detectExtension(byte[] b) {
        if (b.length >= 8 && (b[0]&255)==0x89 && b[1]=='P' && b[2]=='N' && b[3]=='G'
                && b[4]==13 && b[5]==10 && b[6]==26 && b[7]==10) return "png";
        if (b.length >= 3 && (b[0]&255)==0xff && (b[1]&255)==0xd8 && (b[2]&255)==0xff) return "jpg";
        if (b.length >= 12 && b[0]=='R' && b[1]=='I' && b[2]=='F' && b[3]=='F'
                && b[8]=='W' && b[9]=='E' && b[10]=='B' && b[11]=='P') return "webp";
        return "";
    }

    public static boolean isManagedPath(String value) {
        return value != null && value.matches("^/product-image/[0-9a-f]{32}\\.(png|jpg|webp)$");
    }

    public static void delete(String value) {
        if (!isManagedPath(value)) return;
        try {
            Path root = AppConfig.uploadsDir().toAbsolutePath().normalize().resolve("products").normalize();
            Path target = root.resolve(value.substring("/product-image/".length())).normalize();
            if (target.startsWith(root)) Files.deleteIfExists(target);
        } catch (IOException ignored) { }
    }
}
