package com.utp.util;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class SecretVaultPersistenceTest {
    @TempDir Path temporaryDirectory;

    @Test
    void storesAStableLocalKeyAndCanReadFictionalCredentialsAfterCacheReset() throws Exception {
        String previousFile = System.getProperty("datebayo.credentials.file");
        Path keyFile = temporaryDirectory.resolve("credentials.key");
        System.setProperty("datebayo.credentials.file", keyFile.toString());
        try {
            SecretVault.initializeIfAbsent(false);
            assertTrue(Files.isRegularFile(keyFile));

            String sampleCredential = "qa-ficticia@example.invalid:clave-de-prueba";
            String encrypted = SecretVault.encrypt(sampleCredential);
            assertNotNull(encrypted);
            assertTrue(encrypted.startsWith("enc:v1:"));
            assertNotEquals(sampleCredential, encrypted);

            // Simula un nuevo arranque de la aplicación sin mostrar ni exportar la clave.
            Field cachedKey = SecretVault.class.getDeclaredField("cachedKey");
            cachedKey.setAccessible(true);
            cachedKey.set(null, null);
            assertEquals(sampleCredential, SecretVault.decrypt(encrypted));
        } finally {
            if (previousFile == null) System.clearProperty("datebayo.credentials.file");
            else System.setProperty("datebayo.credentials.file", previousFile);
        }
    }
}
