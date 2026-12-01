package com.utp;

import com.utp.config.AppConfig;
import com.utp.config.ConnectionPostgresSQL;
import com.utp.model.dto.CartDTO;
import com.utp.model.dto.ShoppingCartItemDTO;
import com.utp.model.dto.PaymentMethodConfig;
import com.utp.service.ApiException;
import com.utp.model.entity.PayEntity;
import com.utp.model.entity.DigitalAccountEntity;
import com.utp.model.entity.DigitalProfileEntity;
import com.utp.model.entity.ProductEntity;
import com.utp.model.entity.UserEntity;
import com.utp.model.entity.VoucherPayEntity;
import com.utp.persistence.dao.CatalogDAO;
import com.utp.persistence.dao.InventoryDAO;
import com.utp.persistence.dao.PaymentConfigDAO;
import com.utp.persistence.dao.PaymentReviewDAO;
import com.utp.persistence.dao.PurchaseDAO;
import com.utp.util.PasswordUtil;
import com.utp.util.CompleteAccountCredential;
import com.utp.util.enums.ProductStatus;
import com.utp.util.enums.DigitalAccountStatus;
import com.utp.util.enums.DigitalProfileStatus;
import com.utp.util.enums.UserStatus;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** Opt-in HTTP/JSF + PostgreSQL acceptance using fictitious data only. */
class Stage3PurchaseAcceptanceTest {
    private static final String BASE = "http://localhost:8082/datebayo";
    private static String lastAjaxResponse = "";
    private static final String PASSWORD = "Stage3-Fake-Only-2026!";
    private static final ResourceBundle ES = ResourceBundle.getBundle("i18n.messages", Locale.forLanguageTag("es-PE"));

    @Test
    void jsfCheckoutPaymentReviewDeliveryCancellationAndRejection() throws Exception {
        Assumptions.assumeTrue("1".equals(System.getenv("DATEBAYO_RUN_STAGE3_TESTS")),
                "Enable only when local Jetty and the test DB are ready");
        assertEquals("jdbc:postgresql://localhost:5432/datebayo_hub_v3_prueba", System.getenv("DATEBAYO_DB_URL"));
        assertEquals("datebayo_hub_v3_prueba", scalar("SELECT current_database()"));
        assertEquals("t", scalar("SELECT version() LIKE 'PostgreSQL 18.%'"));
        cleanupStaleStage3Fixture();

        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 12).toLowerCase(Locale.ROOT);
        String emailRoot = "stage3." + suffix;
        String adminEmail = emailRoot + ".admin@example.invalid";
        String clientEmail = emailRoot + ".client@example.invalid";
        String productName = "QA Top-Up " + suffix;
        String campaignName = "QA Stage 3 " + suffix;
        String couponCode = "QA" + suffix.toUpperCase(Locale.ROOT);
        int adminId = 0, clientId = 0, productId = 0, campaignId = 0, couponId = 0;
        List<Integer> digitalProductIds = new ArrayList<>();
        PaymentSnapshot previousYape = null;
        String testQr = null;
        CatalogDAO catalog = new CatalogDAO();
        InventoryDAO inventory = new InventoryDAO();

        try {
            previousYape = snapshotYape();
            adminId = insertUserWithRole(adminEmail, "ADMIN");
            UserEntity customer = new UserEntity();
            customer.setName("Cliente QA"); customer.setLastname("Ficticio"); customer.setEmail(clientEmail);
            customer.setPasswordHash(PasswordUtil.hash(PASSWORD)); customer.setUserStatus(UserStatus.activo);
            assertTrue(new com.utp.persistence.dao.UserDAO().registerClient(customer));
            clientId = intScalar("SELECT id_usuario FROM usuario WHERE correo=?", clientEmail);

            int categoryId = intScalar("SELECT id_categoria FROM categoria WHERE division='GAMING_TOPUP' ORDER BY id_categoria LIMIT 1");
            int refillType = intScalar("SELECT id_tipo_producto FROM tipo_producto WHERE codigo='RECARGA'");
            ProductEntity p = product(productName, categoryId, refillType, adminId);
            assertTrue(catalog.createProduct(p), "crear producto ficticio");
            productId = intScalar("SELECT id_producto FROM producto WHERE nombre=?", productName);
            final int testProductId = productId;
            assertTrue(inventory.adjustStock(productId, "entrada", 4, "QA Stage 3 ficticio " + suffix, adminId));
            ProductEntity published = catalog.getAllProductsForAdmin().stream()
                    .filter(x -> x.getIdProduct() == testProductId).findFirst().orElseThrow();
            published.setProductStatus(ProductStatus.publicado);
            published.setSaleVerified(true);
            published.setFeatured(true);
            assertTrue(catalog.updateProduct(published));
            assertEquals(4, stock(productId));

            assertTrue(catalog.saveCampaign(campaignName, "porcentaje", 10d,
                    LocalDate.now().minusDays(1), LocalDate.now().plusDays(3), "activa", adminId, null));
            campaignId = intScalar("SELECT id_campania FROM campania_descuento WHERE nombre=?", campaignName);
            assertTrue(catalog.generarCupon(campaignId, couponCode, 5, 3, adminId));
            couponId = intScalar("SELECT id_cupon FROM cupon WHERE codigo=?", couponCode);

            HttpClient admin = login(adminEmail, "admin");
            HttpResponse<String> settings = get(admin, "/admin/metodos-pago.xhtml");
            assertEquals(200, settings.statusCode());
            assertTrue(settings.body().contains("Yape"), "admin payment view body=" + shortText(settings.body()));
            testQr = configureFakeYape(admin, settings.body());
            PaymentMethodConfig yape = new PaymentConfigDAO().find("yape");
            assertTrue(yape.isReadyForCheckout() && yape.isDemoMode());
            assertTrue(yape.getQrPath().startsWith("/payment-qr/"));
            assertTrue(getBytes(admin, yape.getQrPath()).body().length > 30);

            HttpClient browser = login(clientEmail, "client");
            assertEquals(403, get(browser, "/admin/metodos-pago.xhtml").statusCode());
            HttpResponse<String> store = get(browser, "/cliente/tienda.xhtml");
            assertEquals(200, store.statusCode());
            assertTrue(store.body().contains(productName), "producto de prueba visible en la tienda");
            assertTrue(hasFxOrApiError(store.body()), "la API muestra cotización o mensaje de error traducido");

            clickAdd(browser, store.body(), productName);
            HttpResponse<String> cartPage = get(browser, "/cliente/carrito.xhtml");
            String cart = cartPage.body();
            assertTrue(cart.contains(productName), "cart HTTP=" + cartPage.statusCode() + " ajax=" + shortText(lastAjaxResponse) + " content=" + shortText(cart));
            PaymentMethodConfig plin = new PaymentConfigDAO().find("plin");
            assertNotNull(plin);
            assertTrue(plin.isReadyForCheckout() && plin.getQrPath() != null);
            assertTrue(getBytes(admin, plin.getQrPath()).statusCode() == 200,
                    "Plin QR endpoint is available to the application");
            assertTrue(containsQrSource(cart, yape.getQrPath()),
                    "checkout renders the selected Yape QR with its context path; " + qrSourceShape(cart));
            String plinAjax = selectPaymentMethod(browser, cart, "plin");
            assertTrue(containsQrSource(plinAjax, plin.getQrPath()),
                    "selecting Plin refreshes its QR in the JSF payment panel");
            cart = get(browser, "/cliente/carrito.xhtml").body();
            clickQuantity(browser, cart, "+");
            cart = get(browser, "/cliente/carrito.xhtml").body();
            assertTrue(cart.contains(">2</span>"), "acción JSF +");
            clickQuantity(browser, cart, "−");
            cart = get(browser, "/cliente/carrito.xhtml").body();
            assertTrue(cart.contains(">1</span>"), "acción JSF −");
            for (int n = 0; n < 3; n++) {
                clickQuantity(browser, cart, "+");
                cart = get(browser, "/cliente/carrito.xhtml").body();
            }
            assertTrue(cart.contains(">4</span>"), "carrito JSF permite llegar al stock disponible real");
            String overstockResponse = clickQuantity(browser, cart, "+");
            cart = get(browser, "/cliente/carrito.xhtml").body();
            assertTrue(cart.contains(">4</span>"), "el servidor rechaza superar el stock disponible");
            assertTrue(overstockResponse.contains("No hay más stock disponible"), "se informa el límite de existencias en la respuesta JSF");
            for (int n = 0; n < 3; n++) {
                clickQuantity(browser, cart, "−");
                cart = get(browser, "/cliente/carrito.xhtml").body();
            }
            assertTrue(cart.contains(">1</span>"), "se retorna a una unidad antes del checkout");
            clickAdd(browser, get(browser, "/cliente/tienda.xhtml").body(), productName);
            cart = get(browser, "/cliente/carrito.xhtml").body();
            assertTrue(cart.contains(">2</span>"));
            clickRemove(browser, cart);
            cart = get(browser, "/cliente/carrito.xhtml").body();
            assertTrue(cart.contains(ES.getString("cart.empty")), "acción JSF eliminar");
            clickAdd(browser, get(browser, "/cliente/tienda.xhtml").body(), productName);
            cart = get(browser, "/cliente/carrito.xhtml").body();

            applyCoupon(browser, cart, couponCode);
            cart = get(browser, "/cliente/carrito.xhtml").body();
            assertTrue(cart.contains(couponCode));
            assertTrue(cart.contains("9,00") || cart.contains("9.00"), "total con descuento 10%");
            removeCoupon(browser, cart);
            cart = get(browser, "/cliente/carrito.xhtml").body();
            assertFalse(cart.contains(couponCode), "retirar cupón");
            applyCoupon(browser, cart, couponCode);
            cart = get(browser, "/cliente/carrito.xhtml").body();

            long before = longScalar("SELECT count(*) FROM venta WHERE id_cliente=?", clientId);
            postInvalidReceipt(browser, cart, "FAKE-INVALID-" + suffix);
            assertEquals(before, longScalar("SELECT count(*) FROM venta WHERE id_cliente=?", clientId));
            assertEquals(4, stock(productId), "un comprobante inválido no reserva stock");

            String ref1 = "FAKE-OP-" + suffix + "-1";
            submitCheckout(browser, get(browser, "/cliente/carrito.xhtml").body(), ref1, png(0x223344));
            int sale1 = latestSale(clientId, productId);
            assertEquals("pago_en_revision", stringScalar("SELECT estado FROM venta WHERE id_venta=?", sale1));
            assertEquals("en_revision", stringScalar("SELECT estado FROM pago WHERE id_venta=?", sale1));
            assertEquals("yape", stringScalar("SELECT metodo_pago FROM pago WHERE id_venta=?", sale1));
            assertEquals(ref1, stringScalar("SELECT referencia_transaccion FROM pago WHERE id_venta=?", sale1));
            assertEquals(9.00, doubleScalar("SELECT total FROM venta WHERE id_venta=?", sale1), .001);
            assertEquals(1.00, doubleScalar("SELECT descuento_total FROM venta WHERE id_venta=?", sale1), .001);
            assertEquals(3, stock(productId));
            assertEquals(1, intScalar("SELECT cantidad_reservada FROM inventario WHERE id_producto=?", productId));

            int payment1 = intScalar("SELECT id_pago FROM pago WHERE id_venta=?", sale1);
            String receipt = stringScalar("SELECT nombre_archivo FROM comprobante_pago WHERE id_pago=?", payment1);
            assertTrue(Files.isRegularFile(AppConfig.uploadsDir().resolve(receipt)));
            assertEquals(403, get(browser, "/comprobantes/" + receipt).statusCode());
            assertEquals(200, getBytes(admin, "/comprobantes/" + receipt).statusCode());

            postOrderAction(admin, "/admin/pedidos.xhtml", orderNumber(sale1), ES.getString("orders.approve"));
            assertEquals("aprobado", stringScalar("SELECT estado FROM pago WHERE id_venta=?", sale1));
            assertEquals("en_proceso", stringScalar("SELECT estado FROM venta WHERE id_venta=?", sale1));
            int detail = intScalar("SELECT id_detalle FROM detalle_venta WHERE id_venta=?", sale1);
            assertEquals("en_proceso", stringScalar("SELECT estado FROM solicitud_servicio WHERE id_detalle=?", detail));
            postOrderAction(admin, "/admin/pedidos.xhtml", orderNumber(sale1), ES.getString("orders.delivery.retry"));
            assertEquals(0, intScalar("SELECT count(*) FROM entrega_unidad_digital WHERE id_detalle=?", detail));
            postOrderAction(admin, "/admin/pedidos.xhtml", orderNumber(sale1), ES.getString("orders.complete.service"));
            assertEquals("entregada", stringScalar("SELECT estado FROM venta WHERE id_venta=?", sale1));
            assertEquals("completada", stringScalar("SELECT estado FROM solicitud_servicio WHERE id_detalle=?", detail));
            assertEquals(0, intScalar("SELECT cantidad_reservada FROM inventario WHERE id_producto=?", productId));
            String profile = get(browser, "/cliente/perfil.xhtml").body();
            assertTrue(profile.contains(orderNumber(sale1)));
            assertTrue(profile.contains(ES.getString("status.entregada")));
            assertTrue(profile.contains(ES.getString("pay.aprobado")));
            assertTrue(profile.contains(ref1));

            submitAnother(browser, productName, "FAKE-OP-" + suffix + "-2", png(0x334455));
            int sale2 = latestSale(clientId, productId);
            postProfileCancel(browser, get(browser, "/cliente/perfil.xhtml").body(), orderNumber(sale2));
            assertEquals("cancelada", stringScalar("SELECT estado FROM venta WHERE id_venta=?", sale2));
            assertEquals("cancelado", stringScalar("SELECT estado FROM pago WHERE id_venta=?", sale2));
            assertEquals(3, stock(productId), "cancelación del cliente devuelve existencias");
            assertEquals(0, intScalar("SELECT cantidad_reservada FROM inventario WHERE id_producto=?", productId));

            submitAnother(browser, productName, "FAKE-OP-" + suffix + "-3", png(0x445566));
            int sale3 = latestSale(clientId, productId);
            postOrderAction(admin, "/admin/pedidos.xhtml", orderNumber(sale3), ES.getString("orders.reject"));
            assertEquals("cancelada", stringScalar("SELECT estado FROM venta WHERE id_venta=?", sale3));
            assertEquals("rechazado", stringScalar("SELECT estado FROM pago WHERE id_venta=?", sale3));
            assertEquals(3, stock(productId), "rechazo libera existencias una vez");
            assertEquals(0, intScalar("SELECT cantidad_reservada FROM inventario WHERE id_producto=?", productId));
            assertFalse(new PaymentReviewDAO().validate(intScalar("SELECT id_pago FROM pago WHERE id_venta=?", sale3),
                    sale3, adminId, "aprobado"), "un pago rechazado no admite doble aprobación");
            verifyDigitalCheckouts(admin, browser, catalog, inventory, adminId, clientId, suffix, digitalProductIds);
        } finally {
            if (clientId > 0) cleanSales(clientId);
            cleanupDigitalProducts(digitalProductIds);
            if (previousYape != null) restoreYape(previousYape);
            cleanup(clientId, adminId, productId, couponId, campaignId, testQr);
        }
    }

    private static void verifyDigitalCheckouts(HttpClient admin, HttpClient browser, CatalogDAO catalog,
                                               InventoryDAO inventory, int adminId, int clientId,
                                               String suffix, List<Integer> fixtureIds) throws Exception {
        int category = intScalar("SELECT id_categoria FROM categoria WHERE division='STREAMING_ENTERTAINMENT' ORDER BY id_categoria LIMIT 1");
        String[] types = {"CUENTA_PERFIL", "SUSCRIPCION", "CUENTA_COMPLETA", "LICENCIA_DIGITAL", "TARJETA_DIGITAL"};
        for (int n = 0; n < types.length; n++) {
            String type = types[n];
            String name = "QA Digital " + type + " " + suffix;
            int typeId = intScalar("SELECT id_tipo_producto FROM tipo_producto WHERE codigo=?", type);
            ProductEntity fixture = product(name, category, typeId, adminId);
            fixture.setDivision("STREAMING_ENTERTAINMENT");
            fixture.setDescription("Inventario ficticio temporal para aceptación automatizada; sin cuenta comercial real.");
            assertTrue(catalog.createProduct(fixture), "crear fixture digital " + type);
            int id = intScalar("SELECT id_producto FROM producto WHERE nombre=?", name);
            fixtureIds.add(id);

            String fake = "FAKE-" + type + "-" + suffix;
            if ("CUENTA_PERFIL".equals(type)) {
                DigitalAccountEntity account = new DigitalAccountEntity();
                account.setIdProduct(id);
                account.setAccountEmail("qa." + suffix + "." + n + "@example.invalid");
                account.setPaswordHash("FAKE-PASS-" + suffix + "-" + n);
                account.setProfileCapacity(1);
                account.setStatus(DigitalAccountStatus.disponible);
                account.setCreatedBy(adminId);
                DigitalProfileEntity profile = new DigitalProfileEntity();
                profile.setProfileName("Perfil QA " + suffix);
                profile.setEncryptedPasswordProfile("FAKE-PIN-" + suffix);
                profile.setDigitalProfileStatus(DigitalProfileStatus.disponible);
                assertTrue(inventory.registerDigitalAccount(account, List.of(profile)), "registrar perfil ficticio");
            } else {
                String unitClass = switch (type) {
                    case "SUSCRIPCION", "CUENTA_COMPLETA" -> "cuenta_completa";
                    case "LICENCIA_DIGITAL" -> "licencia";
                    case "TARJETA_DIGITAL" -> "tarjeta";
                    default -> throw new IllegalArgumentException("Tipo no cubierto: " + type);
                };
                String credential = "cuenta_completa".equals(unitClass)
                        ? CompleteAccountCredential.pack("qa." + suffix + "." + n + "@example.invalid", "FAKE-PASS-" + suffix + "-" + n)
                        : fake;
                assertTrue(inventory.registerDigitalUnit(id, unitClass, credential, adminId), "registrar unidad ficticia " + type);
            }
            ProductEntity publish = catalog.getAllProductsForAdmin().stream()
                    .filter(p -> p.getIdProduct() == id).findFirst().orElseThrow();
            publish.setProductStatus(ProductStatus.publicado);
            publish.setSaleVerified(true);
            assertTrue(catalog.updateProduct(publish), "publicar fixture con unidad digital válida");
            assertEquals(1, stock(id));

            String store = get(browser, "/cliente/tienda.xhtml").body();
            assertTrue(store.contains(name), type + " aparece en tienda JSF");
            clickAdd(browser, store, name);
            String cart = get(browser, "/cliente/carrito.xhtml").body();
            assertTrue(cart.contains(name), type + " entra al carrito JSF");
            String reference = "FAKE-OP-" + suffix + "-" + (10 + n);
            submitDigitalCheckout(browser, cart, reference, png(0x112200 + n));

            int sale = latestSale(clientId, id);
            int detail = intScalar("SELECT id_detalle FROM detalle_venta WHERE id_venta=?", sale);
            int payment = intScalar("SELECT id_pago FROM pago WHERE id_venta=?", sale);
            assertEquals("pago_en_revision", stringScalar("SELECT estado FROM venta WHERE id_venta=?", sale));
            assertEquals("en_revision", stringScalar("SELECT estado FROM pago WHERE id_pago=?", payment));
            assertEquals(0, stock(id), type + " reserva la unidad desde checkout");
            assertEquals(1, intScalar("SELECT cantidad_reservada FROM inventario WHERE id_producto=?", id));

            postOrderAction(admin, "/admin/pedidos.xhtml", orderNumber(sale), ES.getString("orders.approve"));
            assertEquals("aprobado", stringScalar("SELECT estado FROM pago WHERE id_pago=?", payment));
            assertEquals("entregada", stringScalar("SELECT estado FROM venta WHERE id_venta=?", sale),
                    type + " se asigna automáticamente después de validar el pago");
            if ("CUENTA_PERFIL".equals(type)) {
                assertEquals(1, intScalar("SELECT count(*) FROM asignacion_producto WHERE id_detalle=? AND id_perfil IS NOT NULL AND estado IN ('asignada','entregada')", detail));
                assertEquals(1, intScalar("SELECT count(*) FROM perfil_digital WHERE id_cuenta=(SELECT id_cuenta FROM cuenta_digital WHERE id_producto=?) AND estado='asignado'", id));
            } else {
                assertEquals(1, intScalar("SELECT count(*) FROM entrega_unidad_digital WHERE id_detalle=? AND estado IN ('asignada','entregada')", detail));
                assertEquals("asignada", stringScalar("SELECT estado FROM inventario_unidad_digital WHERE id_detalle=?", detail));
            }
            assertEquals(0, intScalar("SELECT cantidad_reservada FROM inventario WHERE id_producto=?", id));
            String profilePage = get(browser, "/cliente/perfil.xhtml").body();
            assertTrue(profilePage.contains(orderNumber(sale)), type + " pedido visible en el perfil del cliente");
            assertFalse(new PaymentReviewDAO().validate(payment, sale, adminId, "aprobado"), type + " no admite aprobación duplicada");
        }
    }

    private static void submitDigitalCheckout(HttpClient client, String html, String reference, byte[] image) throws Exception {
        String f = form(html, "payForm");
        Map<String,String> fields = new LinkedHashMap<>();
        fields.put("payForm", "payForm"); fields.put("payForm:method", "yape");
        fields.put("payForm:reference", reference); fields.put("jakarta.faces.ViewState", viewState(f));
        fields.put(lastSubmitName(f), lastSubmitValue(f));
        Matcher player = Pattern.compile("name=\"([^\"]+:playerId)\"").matcher(f);
        if (player.find()) fields.put(player.group(1), "QA-PLAYER-NO-REAL");
        Matcher server = Pattern.compile("name=\"([^\"]+:gameServer)\"").matcher(f);
        if (server.find()) fields.put(server.group(1), "QA-REGION");
        Matcher extra = Pattern.compile("name=\"([^\"]+:serviceData)\"").matcher(f);
        if (extra.find()) fields.put(extra.group(1), "QA-DEMO-SIN-DATOS-PERSONALES");
        HttpResponse<String> response = multipart(client, "/cliente/carrito.xhtml", fields,
                "payForm:voucher", "fake-digital-order.png", "image/png", image);
        Matcher messagePanel = Pattern.compile("(?is)<ul[^>]*class=\"[^\"]*db-messages[^\"]*\"[^>]*>(.*?)</ul>").matcher(response.body());
        String messages = messagePanel.find() ? messagePanel.group(1).replaceAll("(?is)<[^>]+>", " ").replaceAll("\\s+", " ").trim() : "sin mensaje JSF visible";
        assertTrue(response.statusCode() == 302 || response.statusCode() == 303,
                "checkout JSF " + response.statusCode() + ": " + messages);
        assertTrue(response.headers().firstValue("Location").orElse("").contains("cliente/perfil.xhtml"));
    }

    private static void cleanupDigitalProducts(List<Integer> ids) throws SQLException {
        for (int id : ids) {
            try (Connection c = ConnectionPostgresSQL.getInstancia().getConexion()) {
                c.setAutoCommit(false);
                try {
                    String[] sql = {
                            "DELETE FROM inventario_movimiento WHERE id_producto=?",
                            "DELETE FROM perfil_digital WHERE id_cuenta IN (SELECT id_cuenta FROM cuenta_digital WHERE id_producto=?)",
                            "DELETE FROM cuenta_digital WHERE id_producto=?",
                            "DELETE FROM inventario_unidad_digital WHERE id_producto=?",
                            "DELETE FROM inventario WHERE id_producto=?",
                            "DELETE FROM producto WHERE id_producto=?"
                    };
                    for (String q : sql) try (PreparedStatement ps = c.prepareStatement(q)) {
                        ps.setInt(1, id); ps.executeUpdate();
                    }
                    c.commit();
                } catch (SQLException | RuntimeException e) { c.rollback(); throw e; }
            }
        }
    }
    private static void cleanupStaleStage3Fixture() throws Exception {
        int client=firstIntOrZero("SELECT id_usuario FROM usuario WHERE correo LIKE 'stage3.%client@example.invalid' ORDER BY id_usuario LIMIT 1");
        int admin=firstIntOrZero("SELECT id_usuario FROM usuario WHERE correo LIKE 'stage3.%admin@example.invalid' ORDER BY id_usuario LIMIT 1");
        int product=firstIntOrZero("SELECT id_producto FROM producto WHERE nombre LIKE 'QA Top-Up %' ORDER BY id_producto LIMIT 1");
        int campaign=firstIntOrZero("SELECT id_campania FROM campania_descuento WHERE nombre LIKE 'QA Stage 3 %' ORDER BY id_campania LIMIT 1");
        int coupon=firstIntOrZero("SELECT c.id_cupon FROM cupon c JOIN campania_descuento ca USING(id_campania) WHERE ca.nombre LIKE 'QA Stage 3 %' ORDER BY c.id_cupon LIMIT 1");
        if(client>0||admin>0||product>0||coupon>0||campaign>0) cleanup(client,admin,product,coupon,campaign,null);
    }

    private static int firstIntOrZero(String sql) throws SQLException {
        try(Connection c=ConnectionPostgresSQL.getInstancia().getConexion();PreparedStatement ps=c.prepareStatement(sql);ResultSet rs=ps.executeQuery()){return rs.next()?rs.getInt(1):0;}
    }

    private static String configureFakeYape(HttpClient admin, String html) throws Exception {
        String f = form(html, "paymentConfigForm");
        String input = tagById(f, "paymentConfigForm:enabled");
        Map<String,String> fields = new LinkedHashMap<>();
        fields.put("paymentConfigForm", "paymentConfigForm");
        fields.put("paymentConfigForm:holder", "QA Ficticio");
        fields.put("paymentConfigForm:phone", "999999999");
        fields.put("paymentConfigForm:instructions", "Solo demostración local. No transferir dinero.");
        fields.put(attr(input, "name=\"([^\"]+)\""), "on");
        fields.put("jakarta.faces.ViewState", viewState(f));
        fields.put(lastSubmitName(f), lastSubmitValue(f));
        HttpResponse<String> response = multipart(admin, "/admin/metodos-pago.xhtml", fields,
                "paymentConfigForm:qr", "fake-qr.png", "image/png", png(0x556677));
        assertEquals(200, response.statusCode());
        PaymentMethodConfig config = new PaymentConfigDAO().find("yape");
        assertTrue(config.isReadyForCheckout());
        return config.getQrPath();
    }

    private static void clickAdd(HttpClient c, String html, String name) throws Exception {
        int at = html.indexOf(name); assertTrue(at >= 0, "producto en tienda");
        int start = html.lastIndexOf("<article", at), end = html.indexOf("</article>", at);
        assertTrue(start >= 0 && end > start);
        String card = html.substring(start, end + 10);
        Matcher b = Pattern.compile("<input[^>]*type=\"submit\"[^>]*name=\"([^\"]+)\"[^>]*value=\"([^\"]*)\"").matcher(card);
        assertTrue(b.find(), "h:commandButton agregar");
        postButton(c, "/cliente/tienda.xhtml", "gridForm", b.group(1), b.group(2), viewState(form(html, "gridForm")));
    }

    private static String clickQuantity(HttpClient c, String html, String label) throws Exception {
        String f = form(html, "cartForm");
        Matcher b = Pattern.compile("<input[^>]*type=\"submit\"[^>]*name=\"([^\"]+)\"[^>]*value=\"([^\"]*)\"").matcher(f);
        while (b.find()) if (label.equals(b.group(2))) {
            Map<String,String> fields = new LinkedHashMap<>();
            fields.put("cartForm", "cartForm"); fields.put(b.group(1), b.group(2));
            fields.put("jakarta.faces.ViewState", viewState(f));
            HttpResponse<String> response = postForm(c, "/cliente/carrito.xhtml", fields);
            assertEquals(200, response.statusCode(), "POST de cantidad en JSF");
            return response.body();
        }
        fail("Falta botón de cantidad " + label);
        return "";
    }

    private static void clickRemove(HttpClient c, String html) throws Exception {
        String f = form(html, "cartForm");
        Matcher m = Pattern.compile("(?is)<a[^>]*class=\"[^\"]*btn-danger-soft[^\\\"]*\"[^>]*>").matcher(f);
        assertTrue(m.find(), "enlace eliminar JSF");
        String id = attr(m.group(), "id=\"([^\"]+)\"");
        postButton(c, "/cliente/carrito.xhtml", "cartForm", id, id, viewState(f));
    }

    private static void applyCoupon(HttpClient c, String html, String code) throws Exception {
        String f = form(html, "couponForm");
        Map<String,String> fields = new LinkedHashMap<>();
        fields.put("couponForm", "couponForm"); fields.put("couponForm:code", code);
        fields.put("jakarta.faces.ViewState", viewState(f));
        fields.put(lastSubmitName(f), lastSubmitValue(f));
        assertEquals(200, postForm(c, "/cliente/carrito.xhtml", fields).statusCode());
    }

    private static void removeCoupon(HttpClient c, String html) throws Exception {
        String f = form(html, "couponForm");
        Matcher m = Pattern.compile("(?is)<a[^>]*>\\s*" + Pattern.quote(ES.getString("cart.coupon.remove")) + "\\s*</a>").matcher(f);
        assertTrue(m.find(), "enlace quitar cupón");
        String id = attr(m.group(), "id=\"([^\"]+)\"");
        ajaxClick(c, "/cliente/carrito.xhtml", "couponForm", id, id, viewState(f));
    }

    private static void postInvalidReceipt(HttpClient c, String html, String reference) throws Exception {
        Map<String,String> fields = checkoutFields(html, reference);
        HttpResponse<String> response = multipart(c, "/cliente/carrito.xhtml", fields,
                "payForm:voucher", "fake.png", "image/png", "not an image".getBytes(StandardCharsets.UTF_8));
        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains(ES.getString("checkout.error.voucher.type"))
                || response.body().contains("type"), "mensaje visible para comprobante no válido");
    }

    private static void submitCheckout(HttpClient c, String html, String reference, byte[] png) throws Exception {
        Map<String,String> fields = checkoutFields(html, reference);
        HttpResponse<String> response = multipart(c, "/cliente/carrito.xhtml", fields,
                "payForm:voucher", "proof.png", "image/png", png);
        assertTrue(response.statusCode() == 302 || response.statusCode() == 303,
                "POST multipart de checkout debe redirigir: " + response.statusCode() + " " + shortText(response.body()));
        assertTrue(response.headers().firstValue("Location").orElse("").contains("cliente/perfil.xhtml"));
    }

    private static Map<String,String> checkoutFields(String html, String reference) {
        String f = form(html, "payForm");
        Map<String,String> fields = new LinkedHashMap<>();
        fields.put("payForm", "payForm"); fields.put("payForm:method", "yape");
        fields.put("payForm:reference", reference); fields.put("jakarta.faces.ViewState", viewState(f));
        fields.put(lastSubmitName(f), lastSubmitValue(f));
        Matcher id = Pattern.compile("name=\"([^\"]+:playerId)\"").matcher(f);
        Matcher region = Pattern.compile("name=\"([^\"]+:gameServer)\"").matcher(f);
        assertTrue(id.find(), "campo de identificador del jugador");
        assertTrue(region.find(), "campo de región");
        fields.put(id.group(1), "QA-" + reference.substring(Math.max(0, reference.length()-6)));
        fields.put(region.group(1), "QA-Region");
        return fields;
    }

    private static void submitAnother(HttpClient c, String product, String reference, byte[] image) throws Exception {
        clickAdd(c, get(c, "/cliente/tienda.xhtml").body(), product);
        submitCheckout(c, get(c, "/cliente/carrito.xhtml").body(), reference, image);
    }

    private static void postOrderAction(HttpClient c, String path, String number, String label) throws Exception {
        String html = get(c, path).body();
        String tr = row(html, number);
        Matcher forms = Pattern.compile("(?is)<form[^>]*>.*?</form>").matcher(tr);
        while(forms.find()) {
            String block=forms.group(); String[] button=findSubmit(block,label);
            if(button!=null) {
                String id=attr(block,"id=\"([^\"]+)\"");
                postButton(c,path,id,button[0],button[1],viewState(block)); return;
            }
        }
        Matcher b=Pattern.compile("<input[^>]*type=\"submit\"[^>]*name=\"([^\"]+)\"[^>]*value=\"([^\"]*)\"").matcher(tr);
        while(b.find()) if(label.equals(b.group(2))) {
            int fs=html.lastIndexOf("<form",html.indexOf(tr)); int fe=html.indexOf("</form>",fs);
            assertTrue(fs>=0&&fe>fs); String block=html.substring(fs,fe+7);
            String id=attr(block,"id=\"([^\"]+)\"");
            postButton(c,path,id,b.group(1),b.group(2),viewState(block)); return;
        }
        fail("No se encontró la acción " + label + " del pedido " + number);
    }

    private static void postProfileCancel(HttpClient c, String html, String number) throws Exception {
        String tr=row(html,number); Matcher forms=Pattern.compile("(?is)<form[^>]*>.*?</form>").matcher(tr);
        while(forms.find()) {
            String block=forms.group(); String[] button=findSubmit(block,ES.getString("profile.order.cancel"));
            if(button!=null) {
                postButton(c,"/cliente/perfil.xhtml",attr(block,"id=\"([^\"]+)\""),
                        button[0],button[1],viewState(block)); return;
            }
        }
        fail("Falta la acción JSF cancelar pedido");
    }

    private static String[] findSubmit(String html,String value) {
        Matcher m=Pattern.compile("<input[^>]*type=\"submit\"[^>]*name=\"([^\"]+)\"[^>]*value=\"([^\"]*)\"").matcher(html);
        while(m.find()) if(value.equals(m.group(2))) return new String[]{m.group(1),m.group(2)};
        return null;
    }

    private static void ajaxClick(HttpClient c,String path,String form,String source,String value,String state) throws Exception {
        Map<String,String> fields=new LinkedHashMap<>();
        fields.put(form,form); fields.put(source,value);
        fields.put("jakarta.faces.partial.ajax","true"); fields.put("jakarta.faces.source",source);
        fields.put("jakarta.faces.partial.execute",source); fields.put("jakarta.faces.partial.render","@all");
        fields.put("jakarta.faces.ViewState",state);
        HttpRequest request=HttpRequest.newBuilder(URI.create(BASE+path))
                .header("Content-Type","application/x-www-form-urlencoded; charset=UTF-8")
                .header("Faces-Request","partial/ajax").POST(HttpRequest.BodyPublishers.ofString(encode(fields))).build();
        HttpResponse<String> response=c.send(request,HttpResponse.BodyHandlers.ofString());
        assertEquals(200,response.statusCode(),"JSF AJAX "+source);
        lastAjaxResponse=response.body();
        assertFalse(response.body().contains("ViewExpiredException"));
    }

    private static String selectPaymentMethod(HttpClient c,String html,String method)throws Exception {
        String source="payForm:method";
        Map<String,String> fields=new LinkedHashMap<>();
        fields.put("payForm","payForm"); fields.put(source,method);
        fields.put("jakarta.faces.partial.ajax","true"); fields.put("jakarta.faces.source",source);
        fields.put("jakarta.faces.partial.execute",source); fields.put("jakarta.faces.partial.render","payForm:paymentDestination");
        fields.put("jakarta.faces.ViewState",viewState(form(html,"payForm")));
        HttpResponse<String> response=c.send(HttpRequest.newBuilder(URI.create(BASE+"/cliente/carrito.xhtml"))
                .header("Content-Type","application/x-www-form-urlencoded; charset=UTF-8")
                .header("Faces-Request","partial/ajax").POST(HttpRequest.BodyPublishers.ofString(encode(fields))).build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200,response.statusCode(),"JSF AJAX payment method selection");
        assertFalse(response.body().contains("ViewExpiredException"));
        return response.body();
    }

    private static boolean containsQrSource(String html,String qrPath) {
        if(qrPath==null||qrPath.isBlank())return false;
        String expected="/datebayo"+qrPath;
        return Pattern.compile("(?is)<img\\b[^>]*src=\""+Pattern.quote(expected)+"\"").matcher(html).find();
    }

    private static String qrSourceShape(String html) {
        Matcher m=Pattern.compile("(?is)<img\\b[^>]*src=\"([^\"]*)\"").matcher(html);
        java.util.List<String> shapes=new java.util.ArrayList<>();int count=0;
        while(m.find()) {
            count++;String src=m.group(1);
            if(src.contains("payment-qr"))shapes.add(src.replaceAll("[0-9a-fA-F-]{36}","<id>"));
        }
        return "checkout image count="+count+", qr source shapes="+shapes;
    }

    private static void postButton(HttpClient c,String path,String form,String name,String value,String state) throws Exception {
        Map<String,String> fields=new LinkedHashMap<>();fields.put(form,form);fields.put(name,value);fields.put("jakarta.faces.ViewState",state);
        HttpResponse<String> response=postForm(c,path,fields);
        assertTrue(response.statusCode()==200||response.statusCode()==302||response.statusCode()==303);
    }

    private static HttpResponse<String> postForm(HttpClient c,String path,Map<String,String> fields) throws Exception {
        return c.send(HttpRequest.newBuilder(URI.create(BASE+path))
                .header("Content-Type","application/x-www-form-urlencoded; charset=UTF-8")
                .POST(HttpRequest.BodyPublishers.ofString(encode(fields))).build(),HttpResponse.BodyHandlers.ofString());
    }

    private static HttpResponse<String> multipart(HttpClient c,String path,Map<String,String> fields,
                                                   String fileField,String filename,String mime,byte[] bytes) throws Exception {
        String boundary="----Datebayo"+UUID.randomUUID().toString().replace("-","");
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        for(var e:fields.entrySet()) write(out,"--"+boundary+"\r\nContent-Disposition: form-data; name=\""+e.getKey()+"\"\r\n\r\n"+e.getValue()+"\r\n");
        if(fileField!=null) {
            write(out,"--"+boundary+"\r\nContent-Disposition: form-data; name=\""+fileField+"\"; filename=\""+filename+"\"\r\nContent-Type: "+mime+"\r\n\r\n");
            out.write(bytes);write(out,"\r\n");
        }
        write(out,"--"+boundary+"--\r\n");
        return c.send(HttpRequest.newBuilder(URI.create(BASE+path)).header("Content-Type","multipart/form-data; boundary="+boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(out.toByteArray())).build(),HttpResponse.BodyHandlers.ofString());
    }

    private static void write(ByteArrayOutputStream out,String text)throws IOException {out.write(text.getBytes(StandardCharsets.UTF_8));}
    private static HttpClient login(String email,String role)throws Exception {
        HttpClient c=client();String html=get(c,"/index.xhtml").body();String f=form(html,"loginForm");
        Map<String,String> fields=new LinkedHashMap<>();fields.put("loginForm","loginForm");
        fields.put("loginForm:correo",email);fields.put("loginForm:clave",PASSWORD);
        fields.put("jakarta.faces.ViewState",viewState(f));fields.put(lastSubmitName(f),lastSubmitValue(f));
        postForm(c,"/index.xhtml",fields);
        assertEquals(200,get(c,"admin".equals(role)?"/admin/dashboard.xhtml":"/cliente/perfil.xhtml").statusCode());
        return c;
    }
    private static HttpClient client(){return HttpClient.newBuilder().cookieHandler(new CookieManager(null,CookiePolicy.ACCEPT_ALL)).followRedirects(HttpClient.Redirect.NEVER).build();}
    private static HttpResponse<String> get(HttpClient c,String path)throws Exception{return c.send(HttpRequest.newBuilder(URI.create(BASE+path)).GET().build(),HttpResponse.BodyHandlers.ofString());}
    private static HttpResponse<byte[]> getBytes(HttpClient c,String path)throws Exception{return c.send(HttpRequest.newBuilder(URI.create(BASE+path)).GET().build(),HttpResponse.BodyHandlers.ofByteArray());}

    private static String form(String html,String id) {
        Matcher m=Pattern.compile("(?is)<form[^>]*id=\""+Pattern.quote(id)+"\"[^>]*>.*?</form>").matcher(html);
        assertTrue(m.find(),"form JSF "+id);return m.group();
    }
    private static String viewState(String html){return attr(html,"name=\"jakarta.faces.ViewState\"[^>]*value=\"([^\"]+)\"");}
    private static String lastSubmitName(String html){return lastSubmit(html,1);}
    private static String lastSubmitValue(String html){return lastSubmit(html,2);}
    private static String lastSubmit(String html,int n) {
        Matcher m=Pattern.compile("<input[^>]*type=\"submit\"[^>]*name=\"([^\"]+)\"[^>]*value=\"([^\"]*)\"").matcher(html);
        String value=null;while(m.find())value=m.group(n);assertNotNull(value,"h:commandButton");return value;
    }
    private static String tagById(String html,String id) {
        Matcher m=Pattern.compile("(?is)<input[^>]*id=\""+Pattern.quote(id)+"\"[^>]*>").matcher(html);
        assertTrue(m.find(),"input "+id);return m.group();
    }
    private static String attr(String html,String regex) {
        Matcher m=Pattern.compile(regex,Pattern.CASE_INSENSITIVE|Pattern.DOTALL).matcher(html);
        assertTrue(m.find(),"HTML attribute "+regex);return m.group(1);
    }
    private static String row(String html,String number) {
        int at=html.indexOf(number);assertTrue(at>=0,"order "+number);
        int a=html.lastIndexOf("<tr",at),b=html.indexOf("</tr>",at);assertTrue(a>=0&&b>a);
        return html.substring(a,b+5);
    }
    private static boolean hasFxOrApiError(String html) {
        if(html.contains("1 USD = S/"))return true;
        for(ApiException.Kind kind:ApiException.Kind.values())
            if(html.contains(ES.getString("api.error."+kind.name().toLowerCase(Locale.ROOT))))return true;
        return false;
    }
    private static String encode(Map<String,String> fields){return fields.entrySet().stream().map(e->enc(e.getKey())+"="+enc(e.getValue())).reduce((a,b)->a+"&"+b).orElse("");}
    private static String enc(String v){return URLEncoder.encode(v,StandardCharsets.UTF_8);}
    private static byte[] png(int color)throws IOException {
        BufferedImage image=new BufferedImage(3,3,BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0,0,0xFF000000|(color&0xFFFFFF));image.setRGB(1,1,0xFF22AA55);
        ByteArrayOutputStream out=new ByteArrayOutputStream();ImageIO.write(image,"png",out);return out.toByteArray();
    }

    private record PaymentSnapshot(boolean enabled,String holder,String phone,String account,String cci,String qr,
                                   String legacyQr,String instructions,boolean demo,Integer actor,java.sql.Timestamp updated) { }
    private static PaymentSnapshot snapshotYape()throws SQLException {
        try(Connection c=ConnectionPostgresSQL.getInstancia().getConexion();
            PreparedStatement ps=c.prepareStatement("SELECT habilitado,titular,telefono,cuenta_bancaria,cci,qr_path,ruta_qr,instrucciones,modo_prueba,actualizado_por,actualizado_en FROM configuracion_pago WHERE metodo_pago='yape'");
            ResultSet rs=ps.executeQuery()){
            assertTrue(rs.next());int actor=rs.getInt("actualizado_por");Integer nullable=rs.wasNull()?null:actor;
            return new PaymentSnapshot(rs.getBoolean(1),rs.getString(2),rs.getString(3),rs.getString(4),rs.getString(5),
                    rs.getString(6),rs.getString(7),rs.getString(8),rs.getBoolean(9),nullable,rs.getTimestamp(11));
        }
    }
    private static void restoreYape(PaymentSnapshot s)throws SQLException {
        try(Connection c=ConnectionPostgresSQL.getInstancia().getConexion();
            PreparedStatement ps=c.prepareStatement("UPDATE configuracion_pago SET habilitado=?,titular=?,telefono=?,cuenta_bancaria=?,cci=?,qr_path=?,ruta_qr=?,instrucciones=?,modo_prueba=?,actualizado_por=?,actualizado_en=? WHERE metodo_pago='yape'")){
            ps.setBoolean(1,s.enabled());ps.setString(2,s.holder());ps.setString(3,s.phone());ps.setString(4,s.account());
            ps.setString(5,s.cci());ps.setString(6,s.qr());ps.setString(7,s.legacyQr());ps.setString(8,s.instructions());ps.setBoolean(9,s.demo());
            if(s.actor()==null)ps.setNull(10,java.sql.Types.INTEGER);else ps.setInt(10,s.actor());ps.setTimestamp(11,s.updated());ps.executeUpdate();
        }
    }

    private static ProductEntity product(String name,int category,int type,int actor) {
        ProductEntity p=new ProductEntity();p.setIdCategory(category);p.setIdProductType(type);p.setName(name);
        p.setDescription("Recarga ficticia de prueba del flujo de compra.");
        p.setAdminNotes("QA ficticio. Sin proveedor ni inventario comercial.");
        p.setUrlImage("/resources/images/products/dh-01.svg");p.setDivision("GAMING_TOPUP");p.setDuration("Atención manual");
        p.setPurchaseRequirements("ID de jugador y región ficticios.");p.setPrice(10);p.setProductStatus(ProductStatus.borrador);
        p.setAllowsMiltiplePurchases(true);p.setMinimumQuantity(1);p.setMacximumQuantity(10);p.setCreatedBy(actor);
        p.setDemoOnly(true);p.setSaleVerified(false);p.setReferencePrice(false);p.setFeatured(true);p.setStockAvailable(0);return p;
    }

    private static void cleanup(int client,int admin,int product,int coupon,int campaign,String qr)throws Exception {
        if(client>0)cleanSales(client);
        if(coupon>0)try(Connection c=ConnectionPostgresSQL.getInstancia().getConexion();PreparedStatement ps=c.prepareStatement("DELETE FROM cupon WHERE id_cupon=?")){ps.setInt(1,coupon);ps.executeUpdate();}
        if(campaign>0)try(Connection c=ConnectionPostgresSQL.getInstancia().getConexion();PreparedStatement ps=c.prepareStatement("DELETE FROM campania_descuento WHERE id_campania=?")){ps.setInt(1,campaign);ps.executeUpdate();}
        if(product>0){
            try(Connection c=ConnectionPostgresSQL.getInstancia().getConexion()){
                try(PreparedStatement ps=c.prepareStatement("DELETE FROM inventario_movimiento WHERE id_producto=?")){ps.setInt(1,product);ps.executeUpdate();}
                try(PreparedStatement ps=c.prepareStatement("UPDATE inventario SET cantidad_disponible=0,cantidad_reservada=0 WHERE id_producto=?")){ps.setInt(1,product);ps.executeUpdate();}
            }
            new CatalogDAO().deleteOrPauseProduct(product);
        }
        if(client>0){
            try(Connection c=ConnectionPostgresSQL.getInstancia().getConexion();PreparedStatement ps=c.prepareStatement("DELETE FROM usuario_rol WHERE id_usuario=?")){ps.setInt(1,client);ps.executeUpdate();}
            try(Connection c=ConnectionPostgresSQL.getInstancia().getConexion();PreparedStatement ps=c.prepareStatement("DELETE FROM usuario WHERE id_usuario=?")){ps.setInt(1,client);ps.executeUpdate();}
            Path dir=AppConfig.uploadsDir();
            if(Files.isDirectory(dir))try(var files=Files.list(dir)){files.filter(f->f.getFileName().toString().startsWith("voucher_"+client+"_")).forEach(f->{try{Files.deleteIfExists(f);}catch(IOException ignored){}});}
        }
        if(admin>0)try(Connection c=ConnectionPostgresSQL.getInstancia().getConexion();PreparedStatement ps=c.prepareStatement("DELETE FROM usuario WHERE id_usuario=?")){ps.setInt(1,admin);ps.executeUpdate();}
        if(qr!=null&&qr.matches("/payment-qr/[0-9a-f-]{36}\\.(png|jpg)"))
            Files.deleteIfExists(AppConfig.uploadsDir().resolve("payment-qr").resolve(qr.substring(qr.lastIndexOf('/')+1)));
    }

    private static void cleanSales(int client)throws SQLException {
        String sales="SELECT id_venta FROM venta WHERE id_cliente=?";
        String details="SELECT id_detalle FROM detalle_venta WHERE id_venta IN ("+sales+")";
        String payments="SELECT id_pago FROM pago WHERE id_venta IN ("+sales+")";
        try(Connection c=ConnectionPostgresSQL.getInstancia().getConexion()){
            c.setAutoCommit(false);
            String[] sql={
                "DELETE FROM inventario_movimiento WHERE id_venta IN ("+sales+") OR id_detalle IN ("+details+")",
                "DELETE FROM entrega_unidad_digital WHERE id_detalle IN ("+details+")",
                "UPDATE inventario_unidad_digital SET estado='disponible',id_detalle=NULL WHERE id_detalle IN ("+details+")",
                "DELETE FROM asignacion_producto WHERE id_detalle IN ("+details+")",
                "DELETE FROM solicitud_servicio WHERE id_detalle IN ("+details+")",
                "DELETE FROM historial_estado_venta WHERE id_venta IN ("+sales+")",
                "DELETE FROM validacion_pago WHERE id_pago IN ("+payments+")",
                "DELETE FROM comprobante_pago WHERE id_pago IN ("+payments+")",
                "DELETE FROM pago WHERE id_venta IN ("+sales+")",
                "DELETE FROM detalle_venta WHERE id_venta IN ("+sales+")",
                "DELETE FROM venta WHERE id_cliente=?"
            };
            for(String q:sql)try(PreparedStatement ps=c.prepareStatement(q)){
                int parameters=(int)q.chars().filter(ch->ch=='?').count();
                for(int i=1;i<=parameters;i++)ps.setInt(i,client);
                ps.executeUpdate();
            }
            c.commit();
        }
    }

    private static int insertUserWithRole(String email,String role)throws SQLException {
        int id;
        try(Connection c=ConnectionPostgresSQL.getInstancia().getConexion();PreparedStatement ps=c.prepareStatement(
                "INSERT INTO usuario(nombres,apellidos,correo,password_hash,estado,fecha_registro,ultimo_acceso) VALUES('QA Stage 3','Ficticio',?,?,'activo',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP) RETURNING id_usuario")){
            ps.setString(1,email);ps.setString(2,PasswordUtil.hash(PASSWORD));try(ResultSet rs=ps.executeQuery()){assertTrue(rs.next());id=rs.getInt(1);}
        }
        try(Connection c=ConnectionPostgresSQL.getInstancia().getConexion();PreparedStatement ps=c.prepareStatement(
                "INSERT INTO usuario_rol(id_usuario,id_rol) SELECT ?,id_rol FROM rol WHERE nombre=?")){
            ps.setInt(1,id);ps.setString(2,role);assertEquals(1,ps.executeUpdate());
        }
        return id;
    }
    private static String scalar(String sql)throws SQLException {
        try(Connection c=ConnectionPostgresSQL.getInstancia().getConexion();PreparedStatement ps=c.prepareStatement(sql);ResultSet rs=ps.executeQuery()){assertTrue(rs.next());return rs.getString(1);}
    }
    private static int intScalar(String sql,Object...args)throws SQLException {
        try(Connection c=ConnectionPostgresSQL.getInstancia().getConexion();PreparedStatement ps=c.prepareStatement(sql)){
            for(int i=0;i<args.length;i++)ps.setObject(i+1,args[i]);try(ResultSet rs=ps.executeQuery()){assertTrue(rs.next(),sql);return rs.getInt(1);}
        }
    }
    private static long longScalar(String sql,Object...args)throws SQLException {
        try(Connection c=ConnectionPostgresSQL.getInstancia().getConexion();PreparedStatement ps=c.prepareStatement(sql)){
            for(int i=0;i<args.length;i++)ps.setObject(i+1,args[i]);try(ResultSet rs=ps.executeQuery()){assertTrue(rs.next(),sql);return rs.getLong(1);}
        }
    }
    private static String stringScalar(String sql,Object...args)throws SQLException {
        try(Connection c=ConnectionPostgresSQL.getInstancia().getConexion();PreparedStatement ps=c.prepareStatement(sql)){
            for(int i=0;i<args.length;i++)ps.setObject(i+1,args[i]);try(ResultSet rs=ps.executeQuery()){assertTrue(rs.next(),sql);return rs.getString(1);}
        }
    }
    private static double doubleScalar(String sql,Object...args)throws SQLException {
        try(Connection c=ConnectionPostgresSQL.getInstancia().getConexion();PreparedStatement ps=c.prepareStatement(sql)){
            for(int i=0;i<args.length;i++)ps.setObject(i+1,args[i]);try(ResultSet rs=ps.executeQuery()){assertTrue(rs.next(),sql);return rs.getDouble(1);}
        }
    }
    private static int stock(int product)throws SQLException{return intScalar("SELECT cantidad_disponible FROM inventario WHERE id_producto=?",product);}
    private static String orderNumber(int sale)throws SQLException{return stringScalar("SELECT numero_venta FROM venta WHERE id_venta=?",sale);}
    private static int latestSale(int client,int product)throws SQLException{return intScalar(
            "SELECT v.id_venta FROM venta v JOIN detalle_venta d ON d.id_venta=v.id_venta WHERE v.id_cliente=? AND d.id_producto=? ORDER BY v.id_venta DESC LIMIT 1",client,product);}
    private static String shortText(String s){return s==null?"":s.substring(0,Math.min(2200,s.length()));}
}

