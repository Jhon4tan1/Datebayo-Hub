package com.utp.config;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;

/**
 * Configuración central de la aplicación.
 *
 * Los archivos se cargan en este orden: config.properties, config.local.properties,
 * ~/.datebayo/config.properties bajo user.home y luego bajo USERPROFILE en Windows.
 * La última fuente de archivo prevalece; para cada clave, variable de entorno y
 * propiedad JVM (-D) prevalecen sobre los archivos.
 *
 * Así ninguna contraseña ni token queda escrito en el código fuente.
 */
public final class AppConfig {

    private static final Properties PROPS = new Properties();

    static {
        load("/config.properties");
        load("/config.local.properties");
        loadExternalConfiguration();
    }

    /**
     * Loads the private user file after classpath defaults. USERPROFILE is checked
     * explicitly because IntelliJ and the launched JVM can report different user.home
     * values on Windows. If both exist, the Windows profile file takes precedence.
     * Values are never logged.
     */
    private static void loadExternalConfiguration() {
        String home = System.getProperty("user.home", "");
        Path homeFile = Paths.get(home.isBlank() ? "." : home, ".datebayo", "config.properties");
        String profile = System.getenv("USERPROFILE");
        Path profileFile = profile == null || profile.isBlank()
                ? homeFile : Paths.get(profile, ".datebayo", "config.properties");
        loadExternalFile(homeFile);
        if (!profileFile.toAbsolutePath().normalize().equals(homeFile.toAbsolutePath().normalize())) {
            loadExternalFile(profileFile);
        }
    }

    private static void loadExternalFile(Path file) {
        if (!Files.isReadable(file)) return;
        try {
            String content = Files.readString(file, java.nio.charset.StandardCharsets.UTF_8);
            if (!content.isEmpty() && content.charAt(0) == '\uFEFF') content = content.substring(1);
            PROPS.load(new java.io.StringReader(content));
        } catch (IOException ignored) { }
    }
    private AppConfig() { }

    private static void load(String resource) {
        try (InputStream in = AppConfig.class.getResourceAsStream(resource)) {
            if (in != null) {
                PROPS.load(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8));
            }
        } catch (IOException ignored) { }
    }

    /** Obtiene un valor: entorno > -D > archivos. */
    public static String get(String key, String defaultValue) {
        String envKey = key.toUpperCase().replace('.', '_');
        String v = System.getenv(envKey);
        if (v == null || v.isBlank()) v = System.getProperty(key);
        if (v == null || v.isBlank()) v = PROPS.getProperty(key);
        return (v == null || v.isBlank()) ? defaultValue : v.trim();
    }

    public static int getInt(String key, int defaultValue) {
        try {
            return Integer.parseInt(get(key, String.valueOf(defaultValue)));
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    /** Carpeta donde se guardan los comprobantes de pago subidos. */
    public static Path uploadsDir() {
        String dir = get("datebayo.uploads.dir",
                Paths.get(System.getProperty("user.home"), "datebayo-uploads").toString());
        return Paths.get(dir);
    }
}
