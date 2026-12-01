package com.utp.i18n;

import com.utp.util.enums.ProductStatus;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ResourceBundleParityTest {
    private static final Path BUNDLE_DIR = Path.of("src/main/resources/i18n");
    private static final List<String> BUNDLES = List.of("messages.properties", "messages_es.properties",
            "messages_en.properties", "messages_pt.properties", "messages_fr.properties", "messages_it.properties");
    private static final Pattern XHTML_MESSAGE = Pattern.compile("msg\\s*\\[\\s*['\"]([^'\"]+)['\"]\\s*]");
    private static final Pattern JAVA_MESSAGE_CALL = Pattern.compile("Faces\\.(?:error|warn|info|fieldError)\\s*\\((.*?)\\)", Pattern.DOTALL);
    private static final Pattern JAVA_STRING = Pattern.compile("\"((?:\\\\.|[^\"\\\\])*)\"");
    private static final Pattern MESSAGE_KEY = Pattern.compile("[a-z][a-zA-Z0-9_-]*(?:\\.[a-zA-Z0-9_-]+)+");
    private static final Pattern VALIDATOR_MESSAGE = Pattern.compile("(?:message|validatorMessage|requiredMessage)\\s*=\\s*\"\\{([^}]+)}\"");
    private static final Pattern PROPERTY_KEY = Pattern.compile("^\\s*([^#!\\s][^:=\\s]*)\\s*[=:]");

    @Test
    void everyStaticViewBeanAndValidatorMessageExistsInAllBundlesWithoutDuplicateKeys() throws IOException {
        Set<String> referenced = collectStaticMessageReferences();
        referenced.addAll(List.of("pay.method.yape","pay.method.plin","pay.method.transferencia_bbva",
                "pay.method.transferencia_bcp","pay.cancelado","discovery.kicker","discovery.title","discovery.subtitle","discovery.search.placeholder","discovery.search.button","discovery.filter.all","discovery.filter.movies","discovery.filter.series","discovery.filter.anime","discovery.popular","discovery.popular.subtitle","discovery.region","discovery.empty","discovery.overview.missing","discovery.details.button","discovery.detail.kicker","discovery.detail.year","discovery.detail.minutes","discovery.detail.genres","discovery.providers.title","discovery.providers.unknown","discovery.providers.none","discovery.providers.link","discovery.provider.subscription","discovery.provider.free","discovery.provider.ads","discovery.provider.rent","discovery.provider.buy","discovery.page","discovery.page.previous","discovery.page.next","discovery.disabled","discovery.notConfigured","discovery.credits","discovery.error.connection","discovery.error.timeout","discovery.error.notFound","discovery.error.badRequest","discovery.error.unauthorized","discovery.error.rateLimit","discovery.error.server","discovery.error.response"));
        assertFalse(referenced.isEmpty(), "The source scanner must find message references");

        Set<String> expectedKeys = null;
        for (String file : BUNDLES) {
            Path path = BUNDLE_DIR.resolve(file);
            Properties properties = new Properties();
            try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                properties.load(reader);
            }
            assertNoDuplicateDeclarations(path);
            Set<String> keys = properties.stringPropertyNames();
            if (expectedKeys == null) expectedKeys = keys;
            else assertEquals(expectedKeys, keys, "Bundle key parity for " + file);
            Set<String> missing = new HashSet<>(referenced);
            missing.removeAll(keys);
            assertTrue(missing.isEmpty(), "Missing referenced keys in " + file + ": " + missing);
            for (ProductStatus status : ProductStatus.values()) {
                assertTrue(keys.contains("product.status." + status.name()),
                        "Missing dynamic product status in " + file + ": " + status);
            }
        }
    }

    @Test
    void allSupportedLanguagesLoadLocalizedDivisionAndCouponText() {
        Locale[] locales = {Locale.forLanguageTag("es-PE"), Locale.US, Locale.forLanguageTag("pt-BR"),
                Locale.FRANCE, Locale.ITALY};
        Set<String> divisionLabels = new HashSet<>();
        for (Locale locale : locales) {
            ResourceBundle bundle = ResourceBundle.getBundle("i18n.messages", locale);
            divisionLabels.add(bundle.getString("store.division.ai"));
            assertTrue(bundle.getString("cart.coupon.minimum").contains("{0}"));
        }
        assertEquals(5, divisionLabels.size());
        assertNotEquals(ResourceBundle.getBundle("i18n.messages", Locale.forLanguageTag("es-PE"))
                .getString("store.division.ai"), ResourceBundle.getBundle("i18n.messages", Locale.US)
                .getString("store.division.ai"));
    }

    private static Set<String> collectStaticMessageReferences() throws IOException {
        Set<String> references = new HashSet<>();
        for (Path sourceRoot : List.of(Path.of("src/main/webapp"), Path.of("src/main/java"))) {
            try (Stream<Path> paths = Files.walk(sourceRoot)) {
                for (Path path : paths.filter(Files::isRegularFile)
                        .filter(p -> p.toString().endsWith(".xhtml") || p.toString().endsWith(".java")).toList()) {
                    String source = Files.readString(path, StandardCharsets.UTF_8);
                    Matcher xhtml = XHTML_MESSAGE.matcher(source);
                    while (xhtml.find()) references.add(xhtml.group(1));
                    Matcher validator = VALIDATOR_MESSAGE.matcher(source);
                    while (validator.find()) references.add(validator.group(1));
                    Matcher calls = JAVA_MESSAGE_CALL.matcher(source);
                    while (calls.find()) {
                        Matcher literals = JAVA_STRING.matcher(calls.group(1));
                        while (literals.find()) {
                            String candidate = literals.group(1);
                            if (MESSAGE_KEY.matcher(candidate).matches()) references.add(candidate);
                        }
                    }
                }
            }
        }
        return references;
    }

    private static void assertNoDuplicateDeclarations(Path path) throws IOException {
        Set<String> declared = new HashSet<>();
        List<String> duplicates = new ArrayList<>();
        List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.isBlank() || line.stripLeading().startsWith("#") || line.stripLeading().startsWith("!")) continue;
            Matcher key = PROPERTY_KEY.matcher(line);
            if (key.find() && !declared.add(key.group(1))) duplicates.add(key.group(1) + " at line " + (i + 1));
        }
        assertTrue(duplicates.isEmpty(), "Duplicate keys in " + path + ": " + duplicates);
    }
}
