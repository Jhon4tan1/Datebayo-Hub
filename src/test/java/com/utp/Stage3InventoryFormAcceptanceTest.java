package com.utp;

import com.utp.config.ConnectionPostgresSQL;
import com.utp.model.entity.ProductEntity;
import com.utp.persistence.dao.CatalogDAO;
import com.utp.util.CompleteAccountCredential;
import com.utp.util.PasswordUtil;
import com.utp.util.SecretVault;
import com.utp.util.enums.ProductStatus;
import com.utp.util.enums.UserStatus;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** Exercises the actual inventory JSF view, selection Ajax, actions and PostgreSQL writes using disposable fake data. */
class Stage3InventoryFormAcceptanceTest {
    private static final String BASE = "http://localhost:8082/datebayo";
    private static final String PASSWORD = "Inventory-Form-Fake-2026!";
    private static final ResourceBundle ES = ResourceBundle.getBundle("i18n.messages", Locale.forLanguageTag("es-PE"));

    @Test
    void dynamicInventoryLabelsExistInAllFiveResourceBundles() {
        List<String> keys = List.of("inventory.entry.title", "inventory.entry.help", "inventory.entry.empty",
                "inventory.entry.quantity", "inventory.entry.code", "inventory.entry.add",
                "inventory.profile.pin.optional", "inventory.error.product", "inventory.error.fields",
                "inventory.error.quantity", "inventory.error.stock.save", "inventory.stock.created", "cred.code",
                "inventory.profile.accounts.title", "inventory.profile.accounts.help",
                "inventory.digital.units.title", "inventory.digital.units.help", "inventory.digital.units.empty",
                "inventory.unit.id", "inventory.unit.created.date", "inventory.unit.kind.cuenta_completa",
                "inventory.unit.kind.licencia", "inventory.unit.kind.tarjeta", "inventory.digital.status.disponible",
                "inventory.digital.status.reservada", "inventory.digital.status.asignada", "inventory.digital.status.bloqueada");
        for (String language : List.of("es", "en", "pt", "fr", "it")) {
            ResourceBundle bundle = ResourceBundle.getBundle("i18n.messages", Locale.forLanguageTag(language));
            for (String key : keys) {
                assertTrue(bundle.containsKey(key), language + " missing " + key);
                assertFalse(bundle.getString(key).contains("???"), language + " unresolved " + key);
            }
        }
    }

    @Test
    void dynamicJsfInventoryFormSavesEveryProductTypeAndShowsStock() throws Exception {
        Assumptions.assumeTrue("1".equals(System.getenv("DATEBAYO_RUN_DB_TESTS")), "Opt-in local PostgreSQL test");
        assertEquals("jdbc:postgresql://localhost:5432/datebayo_hub_v3_prueba", System.getenv("DATEBAYO_DB_URL"));
        assertEquals("datebayo_hub_v3_prueba", scalar("SELECT current_database()"));
        assertTrue(scalar("SELECT version() LIKE 'PostgreSQL 18.%'").equals("t"));
        assertTrue(get(client(), "/admin/inventario.xhtml").statusCode() == 401 || portAvailable(), "Jetty must be available at 8082");

        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 12).toLowerCase(Locale.ROOT);
        String root = "qa.inventory." + suffix;
        String adminEmail = root + ".admin@example.invalid";
        String clientEmail = root + ".client@example.invalid";
        String tag = "QA Inv " + suffix;
        int adminId = 0;
        int clientId = 0;
        List<Integer> productIds = new ArrayList<>();
        CatalogDAO catalog = new CatalogDAO();

        try {
            adminId = insertUser(adminEmail, "ADMIN");
            clientId = insertUser(clientEmail, "CLIENTE");
            assertTrue(SecretVault.isConfigured(), "La clave AES existente debe estar disponible; la prueba no la regenera");
            HttpClient admin = login(adminEmail, "/admin/dashboard.xhtml");
            HttpClient customer = login(clientEmail, "/cliente/perfil.xhtml");
            verifyInventoryTranslations(admin);

            List<InventoryCase> cases = List.of(
                    new InventoryCase("CUENTA_PERFIL", 1, "profile", "FAKE-ACCOUNT-PASS-" + suffix, null),
                    new InventoryCase("SUSCRIPCION", 1, "complete", "FAKE-SUBSCRIPTION-PASS-" + suffix, null),
                    new InventoryCase("CUENTA_COMPLETA", 1, "complete", "FAKE-FULL-PASS-" + suffix, null),
                    new InventoryCase("RECARGA", 4, "quantity", null, null),
                    new InventoryCase("LICENCIA_DIGITAL", 1, "code", null, "FAKE-LICENSE-" + suffix),
                    new InventoryCase("TARJETA_DIGITAL", 1, "code", null, "FAKE-GIFTCARD-" + suffix)
            );

            for (InventoryCase c : cases) {
                String productName = tag + " " + c.type();
                int categoryId = categoryFor(c.type());
                int typeId = intScalar("SELECT id_tipo_producto FROM tipo_producto WHERE codigo=?", c.type());
                ProductEntity product = product(productName, categoryId, typeId, adminId, c.type());
                assertTrue(catalog.createProduct(product), "Create fictitious " + c.type() + " product");
                int productId = intScalar("SELECT id_producto FROM producto WHERE nombre=?", productName);
                productIds.add(productId);
                assertEquals(0, stock(productId));

                String page = get(admin, "/admin/inventario.xhtml").body();
                assertEquals(1, count(page, "<form[^>]*id=\"inventoryEntry\""), "solo un formulario para dar de alta inventario");
                assertFalse(page.contains("id=\"formInventory\"") || page.contains("id=\"formDigitalUnit\""),
                        "se quitaron los formularios separados anteriores");
                String form = form(page, "inventoryEntry");
                AjaxSelection selection = selectProduct(admin, productId, viewState(form));
                assertTypeFields(selection.fragment(), c.fieldKind(), c.type());

                Map<String, String> fields = new LinkedHashMap<>();
                fields.put("inventoryEntry", "inventoryEntry");
                fields.put("inventoryEntry:product", String.valueOf(productId));
                fields.put("jakarta.faces.ViewState", selection.viewState());
                switch (c.fieldKind()) {
                    case "profile" -> {
                        fields.put(inputName(selection.fragment(), "email"), root + ".profile@example.invalid");
                        fields.put(inputName(selection.fragment(), "pass"), c.accountPassword());
                        fields.put(inputName(selection.fragment(), "profileName"), "QA Profile " + suffix);
                        fields.put(inputName(selection.fragment(), "profilePin"), ""); // PIN is optional.
                    }
                    case "complete" -> {
                        fields.put(inputName(selection.fragment(), "email"), root + "." + c.type().toLowerCase(Locale.ROOT) + "@example.invalid");
                        fields.put(inputName(selection.fragment(), "pass"), c.accountPassword());
                    }
                    case "quantity" -> fields.put(inputName(selection.fragment(), "unitQuantity"), String.valueOf(c.quantity()));
                    case "code" -> fields.put(inputName(selection.fragment(), "unitCredential"), c.code());
                    default -> fail("Unknown test field kind " + c.fieldKind());
                }
                String submitName = inputName(form, "saveEntry");
                String submitValue = inputValue(form, "saveEntry");
                fields.put(submitName, submitValue);
                HttpResponse<String> posted = post(admin, "/admin/inventario.xhtml", fields);
                assertEquals(200, posted.statusCode(), c.type() + " form submit: " + shorten(posted.body()));
                assertFalse(posted.body().contains("ViewExpiredException"), c.type() + " must retain its JSF view");
                if ("complete".equals(c.fieldKind()) || "code".equals(c.fieldKind())) {
                    int tableStart = posted.body().indexOf("data-testid=\"digital-unit-inventory\"");
                    assertTrue(tableStart >= 0, "digital units table is present after saving " + c.type());
                    int tableEnd = posted.body().indexOf("</table>", tableStart);
                    assertTrue(tableEnd > tableStart, "digital units table is complete");
                    String digitalUnitsTable = posted.body().substring(tableStart, tableEnd);
                    assertTrue(digitalUnitsTable.contains(productName), c.type() + " is visible in the digital units table");
                    assertFalse(digitalUnitsTable.contains(c.accountPassword() == null ? c.code() : c.accountPassword()),
                            "inventory table must not expose credentials");
                }

                int expectedStock = c.quantity() == null ? 1 : c.quantity();
                assertEquals(expectedStock, stock(productId), c.type() + " stock persisted in PostgreSQL");
                ProductEntity adminCatalogProduct = catalog.getAllProductsForAdmin().stream()
                        .filter(p -> p.getIdProduct() == productId).findFirst().orElseThrow();
                assertEquals(expectedStock, adminCatalogProduct.getStockAvailable(), c.type() + " appears in admin catalog stock");
                assertEquals(c.type(), adminCatalogProduct.getProductTypeCode());

                String rest = get(customer, "/api/v1/productos/" + productId).body();
                assertTrue(rest.contains("\"stock\":" + expectedStock), c.type() + " REST/store data stock");
                String store = get(customer, "/cliente/tienda.xhtml").body();
                assertTrue(store.contains(productName), c.type() + " is shown in client store");
                assertTrue(store.contains(MessageFormat.format(ES.getString("store.stock.left"), expectedStock)),
                        c.type() + " stock indicator is visible in client store");

                if ("CUENTA_PERFIL".equals(c.type())) {
                    int accountId = intScalar("SELECT id_cuenta FROM cuenta_digital WHERE id_producto=?", productId);
                    assertCiphertext("SELECT contrasena_cifrada FROM cuenta_digital WHERE id_cuenta=?", accountId, c.accountPassword());
                    assertEquals(1, intScalar("SELECT count(*) FROM perfil_digital WHERE id_cuenta=? AND estado='disponible'", accountId));
                    assertEquals(1, intScalar("SELECT count(*) FROM perfil_digital WHERE id_cuenta=? AND contrasena_perfil_cifrada IS NULL", accountId));
                } else if ("CUENTA_COMPLETA".equals(c.type()) || "SUSCRIPCION".equals(c.type())) {
                    String stored = stringScalar("SELECT credencial_cifrada FROM inventario_unidad_digital WHERE id_producto=? AND clase='cuenta_completa'", productId);
                    assertTrue(stored.startsWith("enc:v1:"));
                    assertFalse(stored.contains(c.accountPassword()), "the full credentials must never be stored in plaintext");
                    CompleteAccountCredential.Parts unpacked = CompleteAccountCredential.unpack(SecretVault.decrypt(stored));
                    assertNotNull(unpacked);
                    assertEquals(root + "." + c.type().toLowerCase(Locale.ROOT) + "@example.invalid", unpacked.email());
                    assertEquals(c.accountPassword(), unpacked.password());
                } else if ("RECARGA".equals(c.type())) {
                    assertEquals(c.quantity(), intScalar("SELECT cantidad FROM inventario_movimiento WHERE id_producto=? AND tipo='entrada' ORDER BY id_movimiento DESC LIMIT 1", productId));
                } else {
                    String stored = stringScalar("SELECT credencial_cifrada FROM inventario_unidad_digital WHERE id_producto=?", productId);
                    assertTrue(stored.startsWith("enc:v1:"));
                    assertEquals(c.code(), SecretVault.decrypt(stored));
                }
            }
        } finally {
            cleanupProducts(productIds);
            if (clientId > 0) deleteUser(clientId);
            if (adminId > 0) deleteUser(adminId);
        }
    }

    private static void assertTypeFields(String html, String kind, String productType) {
        switch (kind) {
            case "profile" -> {
                assertTrue(hasInput(html, "email") && hasInput(html, "pass"), productType + " email/password fields");
                assertTrue(hasInput(html, "profileName") && hasInput(html, "profilePin"), productType + " profile and optional PIN fields");
                assertFalse(hasInput(html, "unitQuantity") || hasInput(html, "unitCredential"));
            }
            case "complete" -> {
                assertTrue(hasInput(html, "email") && hasInput(html, "pass"), productType + " complete-account fields");
                assertFalse(html.contains("profilesBox") || hasInput(html, "unitQuantity") || hasInput(html, "unitCredential"));
            }
            case "quantity" -> {
                assertTrue(hasInput(html, "unitQuantity"), productType + " quantity field");
                assertFalse(hasInput(html, "email") || hasInput(html, "pass") || hasInput(html, "unitCredential"));
            }
            case "code" -> {
                assertTrue(hasInput(html, "unitCredential"), productType + " code field");
                assertFalse(hasInput(html, "email") || hasInput(html, "pass") || hasInput(html, "unitQuantity"));
            }
            default -> fail("Unknown type " + kind);
        }
    }

    private static ProductEntity product(String name, int categoryId, int typeId, int adminId, String type) throws SQLException {
        ProductEntity p = new ProductEntity();
        p.setIdCategory(categoryId);
        p.setIdProductType(typeId);
        p.setName(name);
        p.setDescription("Unidad de prueba ficticia para validar el inventario.");
        p.setAdminNotes("QA ficticia; retirar después de la prueba.");
        p.setUrlImage("/resources/images/products/netflix.svg");
        p.setDivision("RECARGA".equals(type) ? "GAMING_TOPUP" : divisionFor(categoryId));
        p.setDuration("Prueba");
        p.setPurchaseRequirements("Datos ficticios de prueba");
        p.setPrice(3.25);
        p.setProductStatus(ProductStatus.publicado);
        p.setAllowsMiltiplePurchases(true);
        p.setMinimumQuantity(1);
        p.setMacximumQuantity(10);
        p.setCreatedBy(adminId);
        p.setDemoOnly(true);
        p.setSaleVerified(true);
        p.setReferencePrice(false);
        return p;
    }

    private static int categoryFor(String type) throws SQLException {
        String division = "RECARGA".equals(type) ? "GAMING_TOPUP" : "STREAMING_ENTERTAINMENT";
        return intScalar("SELECT id_categoria FROM categoria WHERE division=? ORDER BY id_categoria LIMIT 1", division);
    }

    private static String divisionFor(int categoryId) throws SQLException {
        return stringScalar("SELECT division FROM categoria WHERE id_categoria=?", categoryId);
    }

    private static AjaxSelection selectProduct(HttpClient client, int productId, String state) throws Exception {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("inventoryEntry", "inventoryEntry");
        fields.put("jakarta.faces.partial.ajax", "true");
        fields.put("jakarta.faces.source", "inventoryEntry:product");
        fields.put("jakarta.faces.partial.execute", "inventoryEntry:product");
        fields.put("jakarta.faces.partial.render", "inventoryEntry:inventoryFields inventoryEntry:entryMessages");
        fields.put("jakarta.faces.behavior.event", "change");
        fields.put("jakarta.faces.partial.event", "change");
        fields.put("inventoryEntry:product", String.valueOf(productId));
        fields.put("jakarta.faces.ViewState", state);
        HttpResponse<String> response = client.send(HttpRequest.newBuilder(URI.create(BASE + "/admin/inventario.xhtml"))
                        .header("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                        .header("Faces-Request", "partial/ajax")
                        .header("Accept", "text/xml, */*")
                        .POST(HttpRequest.BodyPublishers.ofString(encode(fields))).build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode(), "product selector JSF Ajax");
        String body = response.body();
        assertFalse(body.contains("ViewExpiredException"), body);
        String fragment = update(body, "inventoryEntry:inventoryFields");
        String viewState = update(body, "jakarta.faces.ViewState");
        return new AjaxSelection(fragment, viewState);
    }

    private static void verifyInventoryTranslations(HttpClient admin) throws Exception {
        for (String language : List.of("es", "en", "pt", "fr", "it")) {
            String page = get(admin, "/admin/inventario.xhtml").body();
            String form = form(page, "langForm");
            Matcher link = Pattern.compile("(?is)<a[^>]*id=\"([^\"]+)\"[^>]*>\\s*" + language.toUpperCase(Locale.ROOT) + "\\s*</a>").matcher(form);
            assertTrue(link.find(), "language selector " + language);
            Map<String, String> fields = new LinkedHashMap<>();
            fields.put("langForm", "langForm");
            fields.put(link.group(1), link.group(1));
            fields.put("jakarta.faces.ViewState", viewState(form));
            HttpResponse<String> response = post(admin, "/admin/inventario.xhtml", fields);
            assertTrue(response.statusCode() == 200 || response.statusCode() == 302 || response.statusCode() == 303,
                    "switch language " + language);
            String localized = get(admin, "/admin/inventario.xhtml").body();
            ResourceBundle bundle = ResourceBundle.getBundle("i18n.messages", Locale.forLanguageTag(language));
            assertTrue(localized.contains(bundle.getString("inventory.entry.title")), "dynamic view language " + language);
            assertFalse(Pattern.compile("\\?\\?\\?[a-zA-Z0-9_.-]+\\?\\?\\?").matcher(localized).find(),
                    "no unresolved labels in " + language);
        }
    }

    private static String update(String xml, String id) {
        Pattern p = Pattern.compile("(?is)<update id=\"[^\"]*" + Pattern.quote(id) + "(?::\\d+)?\">(.*?)</update>");
        Matcher m = p.matcher(xml);
        assertTrue(m.find(), "JSF partial update " + id + ": " + shorten(xml));
        String value = m.group(1).trim();
        if (value.startsWith("<![CDATA[") && value.endsWith("]]>") ) {
            value = value.substring(9, value.length() - 3);
        }
        return value;
    }

    private static String form(String html, String id) {
        Matcher m = Pattern.compile("(?is)<form[^>]*id=\"" + Pattern.quote(id) + "\"[^>]*>.*?</form>").matcher(html);
        assertTrue(m.find(), "JSF form " + id);
        return m.group();
    }

    private static String viewState(String html) { return attribute(html, "name=\"jakarta.faces.ViewState\"[^>]*value=\"([^\"]+)\""); }

    private static String inputName(String html, String suffix) {
        return attribute(html, "<input[^>]*(?:id|name)=\"([^\"]*:" + Pattern.quote(suffix) + ")\"[^>]*>");
    }

    private static String inputValue(String html, String suffix) {
        String input = attribute(html, "(<input[^>]*id=\"[^\"]*:" + Pattern.quote(suffix) + "\"[^>]*>)");
        return attribute(input, "value=\"([^\"]*)\"");
    }

    private static boolean hasInput(String html, String suffix) {
        return Pattern.compile("(?is)<input[^>]*(?:id|name)=\"[^\"]*:" + Pattern.quote(suffix) + "\"").matcher(html).find();
    }

    private static String attribute(String html, String regex) {
        Matcher m = Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(html);
        assertTrue(m.find(), "Missing HTML attribute " + regex + ": " + shorten(html));
        return m.group(1);
    }

    private static HttpClient login(String email, String destination) throws Exception {
        HttpClient browser = client();
        String page = get(browser, "/index.xhtml").body();
        String form = form(page, "loginForm");
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("loginForm", "loginForm");
        fields.put("loginForm:correo", email);
        fields.put("loginForm:clave", PASSWORD);
        fields.put("jakarta.faces.ViewState", viewState(form));
        // Find the rendered submit control so the real JSF action is invoked.
        Matcher submit = Pattern.compile("<input[^>]*type=\"submit\"[^>]*>").matcher(form);
        assertTrue(submit.find(), "JSF login submit");
        String tag = submit.group();
        String name = attribute(tag, "name=\"([^\"]+)\"");
        String value = attribute(tag, "value=\"([^\"]*)\"");
        fields.put(name, value);
        HttpResponse<String> posted = post(browser, "/index.xhtml", fields);
        assertTrue(posted.statusCode() == 200 || posted.statusCode() == 302 || posted.statusCode() == 303,
                "JSF login status=" + posted.statusCode());
        assertEquals(200, get(browser, destination).statusCode(), "authenticated page " + destination);
        return browser;
    }

    private static HttpClient client() {
        return HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL))
                .followRedirects(HttpClient.Redirect.NEVER).build();
    }

    private static HttpResponse<String> get(HttpClient client, String path) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(BASE + path)).GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private static HttpResponse<String> post(HttpClient client, String path, Map<String, String> fields) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(BASE + path))
                .header("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                .POST(HttpRequest.BodyPublishers.ofString(encode(fields))).build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String encode(Map<String, String> fields) {
        return fields.entrySet().stream().map(e -> enc(e.getKey()) + "=" + enc(e.getValue()))
                .reduce((left, right) -> left + "&" + right).orElse("");
    }

    private static String enc(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }

    private static int insertUser(String email, String role) throws SQLException {
        int id;
        try (Connection c = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = c.prepareStatement("INSERT INTO usuario(nombres,apellidos,correo,password_hash,estado,fecha_registro,ultimo_acceso) VALUES(?,?,?,?, 'activo',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP) RETURNING id_usuario")) {
            ps.setString(1, "QA Inventario");
            ps.setString(2, "Ficticio");
            ps.setString(3, email);
            ps.setString(4, PasswordUtil.hash(PASSWORD));
            try (ResultSet rs = ps.executeQuery()) { assertTrue(rs.next()); id = rs.getInt(1); }
        }
        try (Connection c = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = c.prepareStatement("INSERT INTO usuario_rol(id_usuario,id_rol) SELECT ?,id_rol FROM rol WHERE nombre=?")) {
            ps.setInt(1, id); ps.setString(2, role); assertEquals(1, ps.executeUpdate());
        }
        return id;
    }

    private static void cleanupProducts(List<Integer> ids) throws SQLException {
        for (int id : ids) {
            try (Connection c = ConnectionPostgresSQL.getInstancia().getConexion()) {
                c.setAutoCommit(false);
                try {
                    execute(c, "DELETE FROM inventario_movimiento WHERE id_producto=?", id);
                    execute(c, "DELETE FROM perfil_digital WHERE id_cuenta IN (SELECT id_cuenta FROM cuenta_digital WHERE id_producto=?)", id);
                    execute(c, "DELETE FROM cuenta_digital WHERE id_producto=?", id);
                    execute(c, "DELETE FROM inventario_unidad_digital WHERE id_producto=?", id);
                    execute(c, "DELETE FROM inventario WHERE id_producto=?", id);
                    execute(c, "DELETE FROM producto WHERE id_producto=?", id);
                    c.commit();
                } catch (SQLException e) { c.rollback(); throw e; }
            }
        }
    }

    private static void deleteUser(int id) throws SQLException {
        try (Connection c = ConnectionPostgresSQL.getInstancia().getConexion()) {
            c.setAutoCommit(false);
            try {
                execute(c, "DELETE FROM usuario_rol WHERE id_usuario=?", id);
                execute(c, "DELETE FROM usuario WHERE id_usuario=?", id);
                c.commit();
            } catch (SQLException e) { c.rollback(); throw e; }
        }
    }

    private static void execute(Connection c, String sql, int value) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) { ps.setInt(1, value); ps.executeUpdate(); }
    }

    private static int stock(int id) throws SQLException { return intScalar("SELECT cantidad_disponible FROM inventario WHERE id_producto=?", id); }

    private static int intScalar(String sql, Object value) throws SQLException {
        try (Connection c = ConnectionPostgresSQL.getInstancia().getConexion(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setObject(1, value);
            try (ResultSet rs = ps.executeQuery()) { assertTrue(rs.next(), sql); return rs.getInt(1); }
        }
    }

    private static String stringScalar(String sql, Object value) throws SQLException {
        try (Connection c = ConnectionPostgresSQL.getInstancia().getConexion(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setObject(1, value);
            try (ResultSet rs = ps.executeQuery()) { assertTrue(rs.next(), sql); return rs.getString(1); }
        }
    }

    private static String scalar(String sql) throws SQLException {
        try (Connection c = ConnectionPostgresSQL.getInstancia().getConexion(); PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) { assertTrue(rs.next()); return rs.getString(1); }
    }

    private static void assertCiphertext(String sql, int id, String expected) throws Exception {
        String ciphertext = stringScalar(sql, id);
        assertTrue(ciphertext.startsWith("enc:v1:"));
        assertFalse(ciphertext.contains(expected));
        assertEquals(expected, SecretVault.decrypt(ciphertext));
    }

    private static int count(String value, String regex) {
        Matcher m = Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(value);
        int count = 0; while (m.find()) count++;
        return count;
    }

    private static String shorten(String value) { return value == null ? "" : value.substring(0, Math.min(value.length(), 500)); }

    private static boolean portAvailable() {
        try (java.net.Socket socket = new java.net.Socket("localhost", 8082)) { return true; }
        catch (Exception e) { return false; }
    }

    private record AjaxSelection(String fragment, String viewState) { }
    private record InventoryCase(String type, Integer quantity, String fieldKind, String accountPassword, String code) { }
}
