package com.utp;

import com.utp.config.ConnectionPostgresSQL;
import com.utp.model.dto.ProductCatalogDTO;
import com.utp.model.entity.ProductEntity;
import com.utp.persistence.dao.CatalogDAO;
import com.utp.persistence.dao.InventoryDAO;
import com.utp.util.PasswordUtil;
import com.utp.util.enums.ProductStatus;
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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** Read-only catalog audit plus actual JSF pause/reactivate/edit acceptance in the test DB. */
class CatalogAvailabilityAcceptanceTest {
    private static final String BASE = "http://localhost:8082/datebayo";
    private static final String PASSWORD = "Catalog-Availability-Fake-2026!";

    @Test
    void demoAvailabilityPauseReactivateAndCommercialEditPreserveInventory() throws Exception {
        Assumptions.assumeTrue("1".equals(System.getenv("DATEBAYO_RUN_DB_TESTS")), "Opt-in local PostgreSQL + HTTP test");
        assertEquals("jdbc:postgresql://localhost:5432/datebayo_hub_v3_prueba", System.getenv("DATEBAYO_DB_URL"));
        assertEquals("datebayo_hub_v3_prueba", stringScalar("SELECT current_database()"));
        assertTrue(stringScalar("SELECT version() LIKE 'PostgreSQL 18.%'").equals("t"));
        assertEquals(200, get(client(), "/index.xhtml").statusCode(), "Jetty must serve the actual JSF application on port 8082");

        CatalogDAO catalog = new CatalogDAO();
        int adminId = 0, clientId = 0, fixtureProductId = 0;
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 12).toLowerCase(Locale.ROOT);
        String adminEmail = "qa.availability." + suffix + ".admin@example.invalid";
        String clientEmail = "qa.availability." + suffix + ".client@example.invalid";
        String fixtureName = "QA Availability " + suffix;
        try {
            List<ProductCatalogDTO> before = catalog.showProductsInTheCatalog();
            assertTrue(before.stream().anyMatch(p -> "CUENTA_PERFIL".equals(p.getProductTypeCode()) && p.isPurchasable()),
                    "al menos un perfil con datos DEMO_DATA está disponible");
            assertTrue(before.stream().anyMatch(p -> "SUSCRIPCION".equals(p.getProductTypeCode()) && p.isPurchasable()),
                    "al menos una cuenta completa/código de suscripción de demo está disponible");
            assertTrue(before.stream().anyMatch(p -> "RECARGA".equals(p.getProductTypeCode()) && p.isPurchasable()),
                    "la recarga explícitamente demo sigue disponible");
            assertTrue(before.stream().filter(p -> !p.isDemoOnly() && !p.isSaleVerified())
                    .allMatch(p -> !p.isPurchasable() || p.getSellableStockAvailable() > 0),
                    "inventario manual no verificado no se expone como stock comprable");

            adminId = insertUser(adminEmail, "ADMIN");
            clientId = insertUser(clientEmail, "CLIENTE");
            HttpClient admin = login(adminEmail, "admin");
            HttpClient customer = login(clientEmail, "client");

            int chatgptId = intScalar("SELECT id_producto FROM producto WHERE sku='DH-37'");
            int chatgptStock = intScalar("SELECT cantidad_disponible FROM inventario WHERE id_producto=?", chatgptId);
            assertTrue(chatgptStock > 0, "ChatGPT conserva el stock agregado, aunque no haya una unidad digital demo asignable");
            String chatgptState = stringScalar("SELECT estado FROM producto WHERE id_producto=?", chatgptId);
            int chatgptDemoUnits = intScalar("SELECT COUNT(*) FROM inventario_unidad_digital WHERE id_producto=? AND estado='disponible' AND es_demo=TRUE", chatgptId);
            if (!"publicado".equals(chatgptState)) {
                String rejected = clickCatalogAction(admin, "ChatGPT", "fa-play", false);
                assertTrue(rejected.contains("No se pudo reactivar"), "se informa la condición de publicación faltante");
                assertEquals("pausado", stringScalar("SELECT estado FROM producto WHERE id_producto=?", chatgptId));
                assertEquals(chatgptStock, intScalar("SELECT cantidad_disponible FROM inventario WHERE id_producto=?", chatgptId),
                        "un producto sin unidad digital demo no vende ni pierde stock al rechazar la reactivación");
                assertEquals(0, chatgptDemoUnits, "ChatGPT no tiene una credencial ficticia de entrega registrada");
            }

            ProductCatalogDTO toggleCandidate = before.stream()
                    .filter(p -> "SUSCRIPCION".equals(p.getProductTypeCode()) && p.isPurchasable())
                    .findFirst().orElseThrow();
            String toggleName = toggleCandidate.getName();
            int toggleId = intScalar("SELECT id_producto FROM producto WHERE nombre=? AND estado='publicado'", toggleName);
            int toggleStock = intScalar("SELECT cantidad_disponible FROM inventario WHERE id_producto=?", toggleId);
            String store = get(customer, "/cliente/tienda.xhtml").body();
            assertTrue(store.contains(toggleName), "la suscripción demo elegible aparece en la tienda real");
            assertFalse(productCard(store, toggleName).contains("Precio referencial. Confirma disponibilidad y condiciones antes de publicar."),
                    "la tarjeta vendible no muestra la advertencia administrativa de precio referencial");
            clickAdd(customer, store, toggleName);
            assertTrue(get(customer, "/cliente/carrito.xhtml").body().contains(toggleName),
                    "el botón JSF agrega la suscripción demo al carrito");
            removeCartItem(customer);

            clickCatalogAction(admin, toggleName, "fa-pause");
            assertEquals("pausado", stringScalar("SELECT estado FROM producto WHERE id_producto=?", toggleId));
            assertEquals(toggleStock, intScalar("SELECT cantidad_disponible FROM inventario WHERE id_producto=?", toggleId),
                    "pausar conserva existencias");
            assertFalse(get(customer, "/cliente/tienda.xhtml").body().contains(toggleName),
                    "pausar oculta el producto del catálogo público");
            clickCatalogAction(admin, toggleName, "fa-play");
            assertEquals("publicado", stringScalar("SELECT estado FROM producto WHERE id_producto=?", toggleId),
                    "reactivar un producto con unidad demo válida lo vuelve a publicar");
            assertTrue(get(customer, "/cliente/tienda.xhtml").body().contains(toggleName));
            assertEquals(toggleStock, intScalar("SELECT cantidad_disponible FROM inventario WHERE id_producto=?", toggleId),
                    "pausar y reactivar no cambian el stock");
            int refillType = intScalar("SELECT id_tipo_producto FROM tipo_producto WHERE codigo='RECARGA'");
            int category = intScalar("SELECT id_categoria FROM categoria WHERE division='GAMING_TOPUP' ORDER BY id_categoria LIMIT 1");
            ProductEntity fixture = fixture(fixtureName, category, refillType, adminId);
            assertTrue(catalog.createProduct(fixture), "crear fixture ficticio para comprobar el formulario de edición");
            fixtureProductId = intScalar("SELECT id_producto FROM producto WHERE nombre=?", fixtureName);
            assertTrue(new InventoryDAO().adjustStock(fixtureProductId, "entrada", 5, "QA ficticio de aceptación", adminId));
            assertEquals(5, intScalar("SELECT cantidad_disponible FROM inventario WHERE id_producto=?", fixtureProductId));

            String editPage = clickCatalogAction(admin, fixtureName, "fa-pen");
            String editForm = form(editPage, "formCatalog");
            assertTrue(editPage.contains("Editar producto"), "JSF muestra el formulario de edición");
            assertEquals(fixtureName, inputValue(editForm, "formCatalog:name"), "nombre precargado al editar");
            assertEquals("2.5", inputValue(editForm, "formCatalog:price"), "precio precargado al editar");

            Map<String,String> fields = editableForm(editForm);
            fields.put("formCatalog:price", "3.75");
            HttpResponse<String> saved = postMultipart(admin, "/admin/catalogo.xhtml", fields, "formCatalog:uploadImage");
            assertEquals(200, saved.statusCode(), "POST real del formulario JSF de edición; body=" + saved.body().substring(0, Math.min(1400, saved.body().length())));
            assertTrue(saved.body().contains("Producto actualizado") || saved.body().contains("actualizado"),
                    "la vista muestra confirmación después del POST");
            assertEquals(3.75, doubleScalar("SELECT precio FROM producto WHERE id_producto=?", fixtureProductId), 0.001);
            assertEquals(5, intScalar("SELECT cantidad_disponible FROM inventario WHERE id_producto=?", fixtureProductId),
                    "editar precio no reemplaza ni modifica el stock");
            int editedProductId = fixtureProductId;
            assertEquals(5, catalog.getAllProductsForAdmin().stream()
                    .filter(p -> p.getIdProduct() == editedProductId).findFirst().orElseThrow().getStockAvailable());

            List<ProductCatalogDTO> after = catalog.showProductsInTheCatalog();
            long buyable = after.stream().filter(ProductCatalogDTO::isPurchasable).count();
            assertTrue(buyable >= 17, "el catálogo demo debe ofrecer la mayoría de productos con unidades sintéticas; disponibles=" + buyable);
            long exhausted = after.stream().filter(p -> p.getStockAvailable() <= 0).count();
            assertTrue(exhausted >= 2, "se conservan productos agotados para demostrar el control de stock");
            System.out.println("CATALOG_ACCEPTANCE available=" + buyable + " published=" + after.size() + " exhausted=" + exhausted);
            assertTrue(get(client(), "/api/v1/productos").body().contains("\"disponible\":true"),
                    "API REST pública devuelve disponibilidad real calculada desde PostgreSQL");
        } finally {
            if (fixtureProductId > 0) cleanupFixture(fixtureProductId, fixtureName);
            if (clientId > 0) deleteUser(clientId);
            if (adminId > 0) deleteUser(adminId);
        }
        List<ProductCatalogDTO> finalCatalog = catalog.showProductsInTheCatalog();
        long finalSellable = finalCatalog.stream().filter(ProductCatalogDTO::isPurchasable).count();
        long finalExhausted = finalCatalog.stream().filter(p -> p.getStockAvailable() <= 0).count();
        System.out.println("CATALOG_ACCEPTANCE_AFTER_CLEANUP available=" + finalSellable
                + " published=" + finalCatalog.size() + " exhausted=" + finalExhausted);
        for (String type : List.of("CUENTA_PERFIL", "SUSCRIPCION", "CUENTA_COMPLETA", "RECARGA", "LICENCIA_DIGITAL", "TARJETA_DIGITAL")) {
            long count = finalCatalog.stream().filter(p -> type.equals(p.getProductTypeCode()) && p.isPurchasable()).count();
            System.out.println("CATALOG_TYPE_AVAILABLE " + type + "=" + count);
        }
    }

    private static ProductEntity fixture(String name, int categoryId, int typeId, int adminId) {
        ProductEntity p = new ProductEntity();
        p.setIdCategory(categoryId); p.setIdProductType(typeId); p.setName(name);
        p.setDescription("Unidad ficticia para una prueba automatizada.");
        p.setAdminNotes("QA ficticio; eliminar al cerrar la aceptación.");
        p.setUrlImage("/resources/images/products/dh-21.svg"); p.setDivision("GAMING_TOPUP");
        p.setDuration("Demo"); p.setPurchaseRequirements("Datos ficticios"); p.setPrice(2.5);
        p.setProductStatus(ProductStatus.publicado); p.setAllowsMiltiplePurchases(true);
        p.setMinimumQuantity(1); p.setMacximumQuantity(10); p.setCreatedBy(adminId);
        p.setDemoOnly(true); p.setSaleVerified(false); p.setReferencePrice(false); p.setStockAvailable(0);
        return p;
    }

    private static String clickCatalogAction(HttpClient c, String product, String icon) throws Exception {
        return clickCatalogAction(c, product, icon, true);
    }

    private static String clickCatalogAction(HttpClient c, String product, String icon, boolean expectSuccess) throws Exception {
        String html = searchCatalog(c, product);
        String table = form(html, "tableCatalog");
        Matcher rows = Pattern.compile("(?is)<tr\\b.*?</tr>").matcher(table);
        String row = null;
        while (rows.find()) if (rows.group().contains(product)) { row = rows.group(); break; }
        assertNotNull(row, "producto en una fila del catálogo administrativo: " + product);
        Matcher anchors = Pattern.compile("(?is)<a\\b[^>]*>.*?</a>").matcher(row);
        String actionAnchor = null;
        while (anchors.find()) {
            if (anchors.group().contains(icon)) { actionAnchor = anchors.group(); break; }
        }
        assertNotNull(actionAnchor, "acción JSF " + icon + " para " + product);
        String commandId = attr(actionAnchor, "id=\"([^\"]+)\"");
        Map<String,String> fields = new LinkedHashMap<>(); fields.put("tableCatalog", "tableCatalog");
        fields.put(commandId, commandId); fields.put("jakarta.faces.ViewState", viewState(table));
        HttpResponse<String> response = post(c, "/admin/catalogo.xhtml", fields);
        assertTrue(response.statusCode() == 200 || response.statusCode() == 302 || response.statusCode() == 303,
                "POST de acción JSF " + icon + " status=" + response.statusCode());
        assertFalse(response.body().contains("ViewExpiredException"), "sin vista JSF expirada");
        if ("fa-play".equals(icon) || "fa-pause".equals(icon)) {
            String expected = expectSuccess ? "Disponibilidad actualizada" : "No se pudo reactivar";
            assertTrue(response.body().contains(expected),
                    "el formulario JSF debe devolver el resultado esperado; expected=" + expected
                            + ", messages=" + panelMessages(response.body()) + ", http=" + response.statusCode()
                            + ", command=" + commandId);
        }
        return response.body();
    }

    private static String searchCatalog(HttpClient c, String search) throws Exception {
        String html = get(c, "/admin/catalogo.xhtml").body();
        String f = form(html, "tableCatalog"); String source = "tableCatalog:search";
        HttpResponse<String> response = post(c, "/admin/catalogo.xhtml", Map.of(
                "tableCatalog", "tableCatalog", source, search, "jakarta.faces.ViewState", viewState(f)));
        assertEquals(200, response.statusCode(), "JSF search filter POST");
        assertFalse(response.body().contains("ViewExpiredException"));
        return response.body();
    }

    private static String productCard(String html, String name) {
        int at = html.indexOf(name); assertTrue(at >= 0, "producto en tienda: " + name);
        int start = html.lastIndexOf("<article", at), end = html.indexOf("</article>", at);
        assertTrue(start >= 0 && end > start, "tarjeta de producto: " + name);
        return html.substring(start, end + 10);
    }
    private static void clickAdd(HttpClient c, String html, String name) throws Exception {
        int at = html.indexOf(name); assertTrue(at >= 0, "producto en la tienda: " + name);
        int start = html.lastIndexOf("<article", at), end = html.indexOf("</article>", at);
        assertTrue(start >= 0 && end > start);
        String card = html.substring(start, end + 10);
        Matcher button = Pattern.compile("<input[^>]*type=\"submit\"[^>]*name=\"([^\"]+)\"[^>]*value=\"([^\"]*)\"").matcher(card);
        assertTrue(button.find(), "h:commandButton JSF de agregar");
        HttpResponse<String> response = post(c, "/cliente/tienda.xhtml", Map.of(
                "gridForm", "gridForm", button.group(1), button.group(2),
                "jakarta.faces.ViewState", viewState(form(html, "gridForm"))));
        assertTrue(response.statusCode() == 200 || response.statusCode() == 302 || response.statusCode() == 303);
    }

    private static void removeCartItem(HttpClient c) throws Exception {
        String html = get(c, "/cliente/carrito.xhtml").body();
        String f = form(html, "cartForm");
        Matcher a = Pattern.compile("(?is)<a[^>]*class=\"[^\"]*btn-danger-soft[^\"]*\"[^>]*>").matcher(f);
        assertTrue(a.find(), "acción JSF para quitar producto del carrito");
        String id = attr(a.group(), "id=\"([^\"]+)\"");
        post(c, "/cliente/carrito.xhtml", Map.of("cartForm", "cartForm", id, id,
                "jakarta.faces.ViewState", viewState(f)));
    }

    private static Map<String,String> editableForm(String html) {
        Map<String,String> fields = new LinkedHashMap<>(); fields.put("formCatalog", "formCatalog");
        Matcher inputs = Pattern.compile("(?is)<input\\b[^>]*>").matcher(html);
        while (inputs.find()) {
            String tag = inputs.group(); String name = attribute(tag, "name");
            String type = attribute(tag, "type");
            if (name == null || "file".equalsIgnoreCase(type) || "submit".equalsIgnoreCase(type)
                    || name.endsWith("jakarta.faces.ViewState")) continue;
            if ("checkbox".equalsIgnoreCase(type) && !Pattern.compile("(?i)\\bchecked(?:=|\\s|>)").matcher(tag).find()) continue;
            String value = attribute(tag, "value");
            fields.put(name, value == null ? ("checkbox".equalsIgnoreCase(type) ? "on" : "") : decode(value));
        }
        Matcher areas = Pattern.compile("(?is)<textarea\\b[^>]*>(.*?)</textarea>").matcher(html);
        while (areas.find()) {
            String name = attribute(areas.group(), "name");
            if (name != null) fields.put(name, decode(areas.group(1)));
        }
        Matcher selects = Pattern.compile("(?is)<select\\b[^>]*>.*?</select>").matcher(html);
        while (selects.find()) {
            String select = selects.group(); String name = attribute(select, "name");
            if (name == null) continue;
            Matcher selected = Pattern.compile("(?is)<option\\b(?=[^>]*\\bselected(?:=|\\s|>))[^>]*value=\"([^\"]*)\"").matcher(select);
            if (selected.find()) fields.put(name, decode(selected.group(1)));
        }
        Matcher submit = Pattern.compile("<input[^>]*type=\"submit\"[^>]*name=\"([^\"]+)\"[^>]*value=\"([^\"]*)\"").matcher(html);
        assertTrue(submit.find(), "save button in JSF edit form");
        fields.put(submit.group(1), decode(submit.group(2)));
        fields.put("jakarta.faces.ViewState", viewState(html));
        return fields;
    }

    private static String inputValue(String html, String id) {
        Matcher m = Pattern.compile("(?is)<input\\b(?=[^>]*\\bid=\"" + Pattern.quote(id) + "\")[^>]*>").matcher(html);
        assertTrue(m.find(), "JSF input " + id);
        String value = attribute(m.group(), "value"); assertNotNull(value, "value of " + id); return decode(value);
    }

    private static HttpClient login(String email, String role) throws Exception {
        HttpClient c = client(); String html = get(c, "/index.xhtml").body();
        String f = form(html, "loginForm");
        Map<String,String> fields = new LinkedHashMap<>(); fields.put("loginForm", "loginForm");
        fields.put("loginForm:correo", email); fields.put("loginForm:clave", PASSWORD);
        fields.put("jakarta.faces.ViewState", viewState(f));
        Matcher submit = Pattern.compile("<input[^>]*type=\"submit\"[^>]*name=\"([^\"]+)\"[^>]*value=\"([^\"]*)\"").matcher(f);
        assertTrue(submit.find()); fields.put(submit.group(1), decode(submit.group(2)));
        HttpResponse<String> response = post(c, "/index.xhtml", fields);
        assertTrue(response.statusCode() == 302 || response.statusCode() == 303 || response.statusCode() == 200);
        assertEquals(200, get(c, "admin".equals(role) ? "/admin/dashboard.xhtml" : "/cliente/perfil.xhtml").statusCode());
        return c;
    }

    private static int insertUser(String email, String role) throws SQLException {
        int id;
        try (Connection c = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = c.prepareStatement("INSERT INTO usuario(nombres,apellidos,correo,password_hash,estado,fecha_registro,ultimo_acceso) VALUES('QA disponibilidad','Ficticio',?,?,'activo',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP) RETURNING id_usuario")) {
            ps.setString(1, email); ps.setString(2, PasswordUtil.hash(PASSWORD));
            try (ResultSet rs = ps.executeQuery()) { assertTrue(rs.next()); id = rs.getInt(1); }
        }
        try (Connection c = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = c.prepareStatement("INSERT INTO usuario_rol(id_usuario,id_rol) SELECT ?,id_rol FROM rol WHERE nombre=?")) {
            ps.setInt(1, id); ps.setString(2, role); assertEquals(1, ps.executeUpdate());
        }
        return id;
    }

    private static void deleteUser(int id) throws SQLException {
        try (Connection c = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = c.prepareStatement("DELETE FROM usuario_rol WHERE id_usuario=?")) { ps.setInt(1, id); ps.executeUpdate(); }
        try (Connection c = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = c.prepareStatement("DELETE FROM usuario WHERE id_usuario=?")) { ps.setInt(1, id); ps.executeUpdate(); }
    }

    private static int intScalar(String sql, Object... values) throws SQLException {
        try (Connection c = ConnectionPostgresSQL.getInstancia().getConexion(); PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < values.length; i++) ps.setObject(i + 1, values[i]);
            try (ResultSet rs = ps.executeQuery()) { assertTrue(rs.next(), sql); return rs.getInt(1); }
        }
    }

    private static double doubleScalar(String sql, Object... values) throws SQLException {
        try (Connection c = ConnectionPostgresSQL.getInstancia().getConexion(); PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < values.length; i++) ps.setObject(i + 1, values[i]);
            try (ResultSet rs = ps.executeQuery()) { assertTrue(rs.next(), sql); return rs.getDouble(1); }
        }
    }

    private static String stringScalar(String sql, Object... values) throws SQLException {
        try (Connection c = ConnectionPostgresSQL.getInstancia().getConexion(); PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < values.length; i++) ps.setObject(i + 1, values[i]);
            try (ResultSet rs = ps.executeQuery()) { assertTrue(rs.next(), sql); return rs.getString(1); }
        }
    }

    private static void cleanupFixture(int product, String name) throws SQLException {
        try (Connection c = ConnectionPostgresSQL.getInstancia().getConexion()) {
            c.setAutoCommit(false);
            try {
                try (PreparedStatement sales = c.prepareStatement("SELECT COUNT(*) FROM detalle_venta WHERE id_producto=?")) {
                    sales.setInt(1, product); try (ResultSet rs = sales.executeQuery()) { rs.next(); assertEquals(0, rs.getInt(1), "fixture has no sales to delete"); }
                }
                for (String sql : List.of("DELETE FROM inventario_movimiento WHERE id_producto=?",
                        "DELETE FROM inventario_unidad_digital WHERE id_producto=?",
                        "DELETE FROM perfil_digital WHERE id_cuenta IN (SELECT id_cuenta FROM cuenta_digital WHERE id_producto=?)",
                        "DELETE FROM cuenta_digital WHERE id_producto=?", "DELETE FROM inventario WHERE id_producto=?",
                        "DELETE FROM producto WHERE id_producto=? AND nombre=?")) {
                    try (PreparedStatement ps = c.prepareStatement(sql)) {
                        ps.setInt(1, product); if (sql.contains("nombre=?")) ps.setString(2, name); ps.executeUpdate();
                    }
                }
                c.commit();
            } catch (SQLException | RuntimeException e) { c.rollback(); throw e; }
        }
    }

    private static HttpClient client() {
        return HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL))
                .followRedirects(HttpClient.Redirect.NEVER).build();
    }

    private static HttpResponse<String> get(HttpClient c, String path) throws Exception {
        return c.send(HttpRequest.newBuilder(URI.create(BASE + path)).GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private static HttpResponse<String> postMultipart(HttpClient c, String path, Map<String,String> fields, String emptyFileField) throws Exception {
        String boundary = "----DatebayoAcceptance" + UUID.randomUUID().toString().replace("-", "");
        StringBuilder body = new StringBuilder();
        for (Map.Entry<String,String> field : fields.entrySet()) {
            body.append("--").append(boundary).append("\r\n")
                    .append("Content-Disposition: form-data; name=\"").append(field.getKey()).append("\"\r\n\r\n")
                    .append(field.getValue() == null ? "" : field.getValue()).append("\r\n");
        }
        body.append("--").append(boundary).append("\r\n")
                .append("Content-Disposition: form-data; name=\"").append(emptyFileField).append("\"; filename=\"\"\r\n")
                .append("Content-Type: application/octet-stream\r\n\r\n\r\n")
                .append("--").append(boundary).append("--\r\n");
        return c.send(HttpRequest.newBuilder(URI.create(BASE + path))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8)).build(),
                HttpResponse.BodyHandlers.ofString());
    }
    private static HttpResponse<String> post(HttpClient c, String path, Map<String,String> fields) throws Exception {
        String body = fields.entrySet().stream().map(e -> enc(e.getKey()) + "=" + enc(e.getValue()))
                .reduce((a,b) -> a + "&" + b).orElse("");
        return c.send(HttpRequest.newBuilder(URI.create(BASE + path))
                .header("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String form(String html, String id) {
        Matcher m = Pattern.compile("(?is)<form[^>]*id=\"" + Pattern.quote(id) + "\"[^>]*>.*?</form>").matcher(html);
        assertTrue(m.find(), "form JSF " + id); return m.group();
    }

    private static String viewState(String html) {
        return attr(html, "name=\"jakarta.faces.ViewState\"[^>]*value=\"([^\"]+)\"");
    }

    private static String attr(String html, String regex) {
        Matcher m = Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(html);
        assertTrue(m.find(), "HTML attribute " + regex); return m.group(1);
    }

    private static String attribute(String html, String name) {
        Matcher m = Pattern.compile("(?is)\\b" + Pattern.quote(name) + "=\"([^\"]*)\"").matcher(html);
        return m.find() ? m.group(1) : null;
    }

    private static String decode(String s) {
        return s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
                .replace("&#x27;", "'").replace("&lt;", "<").replace("&gt;", ">");
    }

    private static String panelMessages(String html) {
        Matcher panel = Pattern.compile("(?is)<div[^>]*id=\"[^\"]*:msgsPanel\"[^>]*>(.*?)</div>").matcher(html);
        if (!panel.find()) return "no message panel";
        return panel.group(1).replaceAll("(?is)<[^>]+>", " ").replace("&amp;", "&").trim();
    }

    private static String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8); }
}
