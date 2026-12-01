package com.utp.util;

import com.utp.config.AppConfig;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.UserPrincipal;
import java.nio.file.attribute.UserPrincipalLookupService;
import java.nio.file.FileSystem;
import java.util.Arrays;
import java.util.Base64;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** Cifrado reversible AES-GCM para credenciales externas de inventario. */
public final class SecretVault {
    private static final String PREFIX = "enc:v1:";
    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static volatile byte[] cachedKey;

    private SecretVault() { }

    public static boolean isConfigured() {
        try { return keyBytes() != null; }
        catch (IllegalStateException e) { return false; }
    }

    /**
     * Inicializa una clave local estable solo después de que el llamador confirme
     * que no hay credenciales cifradas pendientes de una clave anterior.
     */
    public static synchronized void initializeIfAbsent(boolean encryptedCredentialsExist) {
        Path file = keyFile();
        if (Files.exists(file)) {
            cachedKey = readKeyFile(file);
            return;
        }
        String configured = AppConfig.get("datebayo.credentials.key", "");
        if (!configured.isBlank()) {
            persistKey(file, configured.trim());
            // En un arranque concurrente puede haber ganado otra instancia; la
            // fuente de verdad después de persistir siempre es el archivo local.
            cachedKey = readKeyFile(file);
            return;
        }
        if (encryptedCredentialsExist) {
            throw new IllegalStateException("Hay credenciales cifradas pero falta la clave local original.");
        }
        byte[] generated = new byte[32];
        RANDOM.nextBytes(generated);
        persistKey(file, Base64.getEncoder().encodeToString(generated));
        cachedKey = readKeyFile(file);
        Arrays.fill(generated, (byte) 0);
    }

    public static String encrypt(String value) {
        if (value == null || value.isBlank()) return null;
        byte[] key = keyBytes();
        byte[] nonce = new byte[NONCE_BYTES];
        RANDOM.nextBytes(nonce);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, nonce));
            byte[] encrypted = cipher.doFinal(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            byte[] payload = Arrays.copyOf(nonce, nonce.length + encrypted.length);
            System.arraycopy(encrypted, 0, payload, nonce.length, encrypted.length);
            return PREFIX + Base64.getEncoder().encodeToString(payload);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("No se pudo cifrar la credencial", e);
        }
    }

    /** Nunca revela valores heredados sin cifrar ni datos si falta la clave. */
    public static String decrypt(String stored) {
        if (stored == null || !stored.startsWith(PREFIX) || !isConfigured()) return "";
        try {
            byte[] payload = Base64.getDecoder().decode(stored.substring(PREFIX.length()));
            if (payload.length <= NONCE_BYTES) return "";
            byte[] nonce = Arrays.copyOfRange(payload, 0, NONCE_BYTES);
            byte[] encrypted = Arrays.copyOfRange(payload, NONCE_BYTES, payload.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(keyBytes(), "AES"), new GCMParameterSpec(TAG_BITS, nonce));
            return new String(cipher.doFinal(encrypted), java.nio.charset.StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            return "";
        }
    }

    private static byte[] keyBytes() {
        byte[] current = cachedKey;
        if (current != null) return current.clone();
        Path file = keyFile();
        if (Files.exists(file)) {
            cachedKey = readKeyFile(file);
            return cachedKey.clone();
        }
        String encoded = AppConfig.get("datebayo.credentials.key", "");
        if (encoded.isBlank()) throw new IllegalStateException("Falta la clave local de credenciales");
        cachedKey = decodeKey(encoded);
        return cachedKey.clone();
    }

    private static byte[] decodeKey(String encoded) {
        try {
            byte[] key = Base64.getDecoder().decode(encoded);
            if (key.length != 32) throw new IllegalStateException("La clave debe ser Base64 de 32 bytes");
            return key;
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("La clave local no tiene un formato válido", e);
        }
    }

    private static Path keyFile() {
        String configuredPath = System.getProperty("datebayo.credentials.file", "").trim();
        return configuredPath.isBlank()
                ? Paths.get(System.getProperty("user.home"), ".datebayo", "credentials.key")
                : Paths.get(configuredPath).toAbsolutePath().normalize();
    }

    private static byte[] readKeyFile(Path file) {
        try {
            String encoded = Files.readString(file, StandardCharsets.US_ASCII).trim();
            if (encoded.isBlank()) throw new IllegalStateException("El archivo de clave local está vacío");
            return decodeKey(encoded);
        } catch (java.io.IOException e) {
            throw new IllegalStateException("No se pudo leer la clave local", e);
        }
    }

    private static void persistKey(Path file, String encoded) {
        Path temp = null;
        try {
            Files.createDirectories(file.getParent());
            temp = Files.createTempFile(file.getParent(), ".credentials-", ".tmp");
            Files.writeString(temp, encoded + System.lineSeparator(), StandardCharsets.US_ASCII);
            restrictFileAccess(temp);
            try {
                // Sin REPLACE_EXISTING: una clave creada por otra instancia nunca se pisa.
                Files.move(temp, file);
            } catch (java.nio.file.FileAlreadyExistsException concurrentStart) {
                Files.deleteIfExists(temp);
                readKeyFile(file);
                return;
            }
            restrictFileAccess(file);
        } catch (java.io.IOException e) {
            throw new IllegalStateException("No se pudo proteger la clave local de credenciales", e);
        } finally {
            if (temp != null) try { Files.deleteIfExists(temp); } catch (java.io.IOException ignored) { }
        }
    }

    private static void restrictFileAccess(Path file) throws java.io.IOException {
        AclFileAttributeView acl = Files.getFileAttributeView(file, AclFileAttributeView.class);
        if (acl != null) {
            var owner = acl.getOwner();
            Set<AclEntryPermission> permissions = EnumSet.of(AclEntryPermission.READ_DATA,
                    AclEntryPermission.WRITE_DATA, AclEntryPermission.APPEND_DATA,
                    AclEntryPermission.READ_NAMED_ATTRS, AclEntryPermission.WRITE_NAMED_ATTRS,
                    AclEntryPermission.READ_ATTRIBUTES, AclEntryPermission.WRITE_ATTRIBUTES,
                    AclEntryPermission.READ_ACL, AclEntryPermission.WRITE_ACL,
                    AclEntryPermission.SYNCHRONIZE, AclEntryPermission.DELETE);
            Set<UserPrincipal> allowed = new java.util.LinkedHashSet<>();
            allowed.add(owner);
            // A launcher/service can create the file under a different owner
            // token than the desktop user who will read it on the next run.
            FileSystem fileSystem = file.getFileSystem();
            UserPrincipalLookupService lookup = fileSystem.getUserPrincipalLookupService();
            for (String username : List.of(System.getProperty("user.name", ""),
                    System.getenv().getOrDefault("USERNAME", ""))) {
                if (username.isBlank()) continue;
                try { allowed.add(lookup.lookupPrincipalByName(username)); }
                catch (IOException ignored) { }
            }
            List<AclEntry> privateAcl = new java.util.ArrayList<>();
            for (UserPrincipal principal : allowed) {
                privateAcl.add(AclEntry.newBuilder().setType(AclEntryType.ALLOW)
                        .setPrincipal(principal).setPermissions(permissions).build());
            }
            acl.setAcl(privateAcl);
            return;
        }
        if (Files.getFileAttributeView(file, PosixFileAttributeView.class) != null) {
            Files.setPosixFilePermissions(file, EnumSet.of(PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE));
            return;
        }
        throw new java.io.IOException("El sistema de archivos no ofrece permisos privados para la clave");
    }
}
