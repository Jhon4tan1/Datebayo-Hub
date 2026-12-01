package com.utp;

import com.utp.config.ConnectionPostgresSQL;
import com.utp.model.dto.CartDTO;
import com.utp.model.dto.ShoppingCartItemDTO;
import com.utp.model.entity.DigitalAccountEntity;
import com.utp.model.entity.DigitalProfileEntity;
import com.utp.model.entity.EmployeeEntity;
import com.utp.model.entity.PayEntity;
import com.utp.model.entity.ProductEntity;
import com.utp.model.entity.UserEntity;
import com.utp.model.entity.VoucherPayEntity;
import com.utp.persistence.dao.CatalogDAO;
import com.utp.persistence.dao.DispatchDAO;
import com.utp.persistence.dao.PaymentReviewDAO;
import com.utp.persistence.dao.SaleDAO;
import com.utp.persistence.dao.InventoryDAO;
import com.utp.persistence.dao.PurchaseDAO;
import com.utp.persistence.dao.UserDAO;
import com.utp.util.PasswordUtil;
import com.utp.util.SecretVault;
import com.utp.util.CompleteAccountCredential;
import com.utp.util.enums.DigitalAccountStatus;
import com.utp.util.enums.DigitalProfileStatus;
import com.utp.util.enums.EmployementStatus;
import com.utp.util.enums.ProductStatus;
import com.utp.util.enums.UserStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Assumptions;

import java.io.IOException;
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
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Aceptación manual repetible de la etapa 2. Se activa de forma explícita y
 * rechaza cualquier URL/base distinta de datebayo_hub_v3_prueba.
 * Ejecutar con DATEBAYO_RUN_DB_TESTS=1 y DATEBAYO_DB_URL apuntando a la BD autorizada.
 */
class Stage2DatabaseAcceptanceTest {
    private static final String BASE = "http://localhost:8082/datebayo";
    private static final String PASSWORD = "Stage2-Fake-Only-2026!";

    @Test
    void inventoryCouponsUsersAndHttpRoles() throws Exception {
        Assumptions.assumeTrue("1".equals(System.getenv("DATEBAYO_RUN_DB_TESTS")),
                "Prueba PostgreSQL solo si se habilita expresamente");
        assertEquals("jdbc:postgresql://localhost:5432/datebayo_hub_v3_prueba",
                System.getenv("DATEBAYO_DB_URL"), "La prueba se niega a usar otra base");
        assertEquals("datebayo_hub_v3_prueba", scalar("SELECT current_database()"));
        assertTrue(scalar("SELECT version() LIKE 'PostgreSQL 18.%'").equals("t"), "PostgreSQL 18 requerido");
        assertEquals("inventario_movimiento", scalar("SELECT to_regclass('public.inventario_movimiento')::text"));
        assertEquals("inventario_unidad_digital", scalar("SELECT to_regclass('public.inventario_unidad_digital')::text"));
        assertEquals("entrega_unidad_digital", scalar("SELECT to_regclass('public.entrega_unidad_digital')::text"));
        assertEquals("configuracion_app", scalar("SELECT to_regclass('public.configuracion_app')::text"));

        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 10).toLowerCase();
        String tag = "S2" + suffix;
        String emailRoot = "codex.stage2." + suffix;
        String adminEmail = emailRoot + ".admin@example.invalid";
        String employeeEmail = emailRoot + ".employee@example.invalid";
        String clientEmail = emailRoot + ".client@example.invalid";
        String campaignName = "Codex " + tag + " fake campaign";
        String couponCode = tag.toUpperCase();
        int adminId = 0;
        int employeeId = 0;
        int employeeUserId = 0;
        int clientId = 0;
        int campaignId = 0;
        List<Integer> productIds = new ArrayList<>();
        UserDAO users = new UserDAO();
        CatalogDAO catalog = new CatalogDAO();
        InventoryDAO inventory = new InventoryDAO();
        boolean employeesWereEnabled = users.areEmployeesEnabled();

        try {
            adminId = insertUserWithRole(adminEmail, "ADMIN");
            assertNotNull(users.login(adminEmail, PASSWORD), "login DAO admin");

            assertTrue(users.setEmployeesEnabled(!employeesWereEnabled, adminId));
            assertEquals(!employeesWereEnabled, users.areEmployeesEnabled());
            assertTrue(users.setEmployeesEnabled(employeesWereEnabled, adminId));
            assertEquals(employeesWereEnabled, users.areEmployeesEnabled());
            if (!employeesWereEnabled) assertTrue(users.setEmployeesEnabled(true, adminId));
            UserEntity client = newUser(clientEmail, "Cliente", "Ficticio");
            assertTrue(users.registerClient(client), "alta cliente con PBKDF2");
            clientId = intScalar("SELECT id_usuario FROM usuario WHERE correo=?", clientEmail);
            assertNotNull(users.login(clientEmail, PASSWORD), "login DAO cliente");

            UserEntity employee = newUser(employeeEmail, "Empleado", "Ficticio");
            EmployeeEntity employeeRecord = new EmployeeEntity();
            employeeRecord.setDateOfEntry(new java.util.Date());
            employeeRecord.setEmployementStatus(EmployementStatus.activo);
            employeeRecord.setEmployeeCode(null);
            assertTrue(users.registerEmployee(employee, employeeRecord, adminId), "alta de empleado y código EMP");
            employeeId = intScalar("SELECT id_empleado FROM empleado e JOIN usuario u ON u.id_usuario=e.id_usuario WHERE u.correo=?", employeeEmail);
            employeeUserId = intScalar("SELECT id_usuario FROM empleado WHERE id_empleado=?", employeeId);
            String employeeCode = stringScalar("SELECT codigo_empleado FROM empleado WHERE id_empleado=?", employeeId);
            assertTrue(employeeCode.matches("EMP-[0-9]{3,}"), "código generado: " + employeeCode);
            assertNotNull(users.login(employeeEmail, PASSWORD), "login DAO empleado");

            verifyHttpRoles(adminEmail, employeeEmail, clientEmail);

            // Inicializa una vez la clave local solo después de comprobar la ausencia de ciphertext previo.
            boolean encryptedBefore = inventory.hasEncryptedCredentials();
            if (!SecretVault.isConfigured()) {
                assertFalse(encryptedBefore, "No se puede rotar/generar una clave con credenciales cifradas existentes");
                SecretVault.initializeIfAbsent(false);
            }
            assertTrue(SecretVault.isConfigured());

            int categoryId = intScalar("SELECT id_categoria FROM categoria ORDER BY id_categoria LIMIT 1");
            int refillType = typeId("RECARGA");
            int profileType = typeId("CUENTA_PERFIL");
            int completeType = typeId("CUENTA_COMPLETA");
            int subscriptionType = typeId("SUSCRIPCION");
            int licenseType = typeId("LICENCIA_DIGITAL");
            int cardType = typeId("TARJETA_DIGITAL");

            ProductEntity refill = product(tag + " refill", categoryId, refillType, adminId, true);
            refill.setProductStatus(ProductStatus.publicado);
            refill.setSaleVerified(true);
            assertTrue(catalog.createProduct(refill), "CRUD alta de recarga");
            int refillId = productId(tag + " refill"); productIds.add(refillId);
            assertEquals(0, stock(refillId));
            assertTrue(inventory.adjustStock(refillId, "entrada", 3, "prueba ficticia entrada " + tag, adminId));
            assertTrue(inventory.adjustStock(refillId, "salida", 1, "prueba ficticia salida " + tag, adminId));
            assertFalse(inventory.adjustStock(refillId, "salida", 99, "sobreventa ficticia " + tag, adminId),
                    "la salida no debe dejar stock negativo");
            assertEquals(2, stock(refillId));
            ProductEntity edit = catalog.getAllProductsForAdmin().stream()
                    .filter(p -> p.getIdProduct() == refillId).findFirst().orElseThrow();
            assertEquals(1, edit.getMinimumQuantity());
            assertEquals(Integer.valueOf(10), edit.getMacximumQuantity());
            edit.setPrice(2.35);
            edit.setName(tag + " refill edited");
            assertTrue(catalog.updateProduct(edit), "edición comercial del producto");
            assertEquals(2, stock(refillId), "editar precio/nombre conserva el inventario");
            List<Map<String,Object>> movements = inventory.listStockMovements(refillId, 10);
            assertEquals(2, movements.size());
            assertTrue(movements.stream().anyMatch(m -> String.valueOf(m.get("responsable")).contains("Admin")));
            assertTrue(movements.stream().anyMatch(m -> String.valueOf(m.get("motivo")).contains(tag)));


            // Una unidad por cuenta completa/código y huella única, cifrado autenticado y stock derivado.
            int fullId = digitalProduct(catalog, tag + " full", categoryId, completeType, adminId); productIds.add(fullId);
            String fullSecret = "FAKE-FULL-" + tag;
            assertTrue(inventory.registerDigitalUnit(fullId, "cuenta_completa", fullSecret, adminId));
            assertFalse(inventory.registerDigitalUnit(fullId, "cuenta_completa", fullSecret, adminId), "no duplica asignaciones/códigos");
            assertEquals(fullSecret, decryptUnit(fullId, fullSecret));
            assertEquals(1, stock(fullId));
            assertTrue(inventory.adjustStock(fullId, "salida", 1, "prueba ficticia bloqueo " + tag, adminId));
            assertEquals(0, stock(fullId));
            assertEquals(1, intScalar("SELECT count(*) FROM inventario_unidad_digital WHERE id_producto=? AND estado='bloqueada'", fullId));

            int licenseId = digitalProduct(catalog, tag + " license", categoryId, licenseType, adminId); productIds.add(licenseId);
            String licenseSecret = "FAKE-LICENSE-" + tag;
            assertTrue(inventory.registerDigitalUnit(licenseId, "licencia", licenseSecret, adminId));
            assertTrue(inventory.registerDigitalUnit(licenseId, "licencia", "FAKE-LICENSE-SECOND-" + tag, adminId));
            assertEquals(2, stock(licenseId));
            assertEquals(licenseSecret, decryptUnit(licenseId, licenseSecret));

            int cardId = digitalProduct(catalog, tag + " card", categoryId, cardType, adminId); productIds.add(cardId);
            String cardSecret = "FAKE-CARD-" + tag;
            assertTrue(inventory.registerDigitalUnit(cardId, "tarjeta", cardSecret, adminId));
            assertEquals(1, stock(cardId));
            assertEquals(cardSecret, decryptUnit(cardId, cardSecret));

            int profilesId = digitalProduct(catalog, tag + " profiles", categoryId, profileType, adminId); productIds.add(profilesId);
            DigitalAccountEntity account = new DigitalAccountEntity();
            account.setIdProduct(profilesId);
            account.setAccountEmail("fake." + suffix + "@example.invalid");
            account.setPaswordHash("FAKE-PASS-" + tag);
            account.setProfileCapacity(2);
            account.setStatus(DigitalAccountStatus.disponible);
            account.setCreatedBy(adminId);
            List<DigitalProfileEntity> profiles = new ArrayList<>();
            for (int i = 1; i <= 2; i++) {
                DigitalProfileEntity profile = new DigitalProfileEntity();
                profile.setProfileName("Fake " + tag + " " + i);
                profile.setEncryptedPasswordProfile("FAKE-PIN-" + tag + "-" + i);
                profile.setDigitalProfileStatus(DigitalProfileStatus.disponible);
                profiles.add(profile);
            }
            assertTrue(inventory.registerDigitalAccount(account, profiles));
            int accountId = intScalar("SELECT id_cuenta FROM cuenta_digital WHERE correo_cuenta=?", account.getAccountEmail());
            assertEquals(2, stock(profilesId), "cada perfil disponible suma una unidad");
            assertCiphertext("SELECT contrasena_cifrada FROM cuenta_digital WHERE id_cuenta=?", accountId, account.getPaswordHash());
            assertCiphertext("SELECT contrasena_perfil_cifrada FROM perfil_digital WHERE id_cuenta=? ORDER BY id_perfil LIMIT 1", accountId, "FAKE-PIN-" + tag + "-1");

            account.setIdDigitalAcount(accountId);
            account.setStatus(DigitalAccountStatus.suspendida);
            assertTrue(inventory.updateDigitalAccount(account), "suspender una cuenta debe retirarla de disponibilidad");
            assertEquals(0, stock(profilesId));
            ProductEntity publishProfiles = catalog.getAllProductsForAdmin().stream()
                    .filter(p -> p.getIdProduct() == profilesId).findFirst().orElseThrow();
            publishProfiles.setProductStatus(ProductStatus.publicado);
            publishProfiles.setSaleVerified(true);
            assertTrue(catalog.updateProduct(publishProfiles));
            assertEquals(0, stock(profilesId), "publicar la cuenta suspendida no repone stock");
            assertFalse(attemptFakePurchase(profilesId, clientId, null), "la cuenta suspendida no se puede vender");
            account.setStatus(DigitalAccountStatus.disponible);
            assertTrue(inventory.updateDigitalAccount(account), "reactivación reconstituye stock desde perfiles disponibles");
            assertEquals(2, stock(profilesId));
            assertTrue(inventory.adjustStock(profilesId, "salida", 1, "bloqueo de perfil ficticio " + tag, adminId));
            assertEquals(1, stock(profilesId));
            assertEquals(1, intScalar("SELECT count(*) FROM perfil_digital WHERE id_cuenta=? AND estado='bloqueado'", accountId));
            assertFalse(inventory.adjustStock(profilesId, "salida", 2, "salida excesiva " + tag, adminId));
            assertEquals(1, stock(profilesId));

            // Campaña/cupón real en BD: estados y límites detienen la compra antes de crear venta/pago.
            assertTrue(catalog.saveCampaign(campaignName, "porcentaje", 10d,
                    LocalDate.now().minusDays(1), LocalDate.now().plusDays(2), "activa", adminId, null));
            campaignId = intScalar("SELECT id_campania FROM campania_descuento WHERE nombre=?", campaignName);
            String fixedCampaign = campaignName + " fixed amount";
            assertTrue(catalog.saveCampaign(fixedCampaign, "monto_fijo", 1.25d,
                    LocalDate.now().minusDays(1), LocalDate.now().plusDays(2), "activa", adminId, null));
            int fixedCampaignId = intScalar("SELECT id_campania FROM campania_descuento WHERE nombre=?", fixedCampaign);
            assertEquals("monto_fijo", stringScalar("SELECT tipo_descuento FROM campania_descuento WHERE id_campania=?", fixedCampaignId));
            assertEquals(1.25d, doubleScalar("SELECT monto_descuento FROM campania_descuento WHERE id_campania=?", fixedCampaignId), 0.001d);
            assertEquals("deleted", catalog.deleteOrDeactivateCampaign(fixedCampaignId, adminId), "campaña sin cupones se elimina de forma segura");
            assertEquals(0, maybeIntScalar("SELECT id_campania FROM campania_descuento WHERE id_campania=?", fixedCampaignId));
            assertTrue(catalog.generarCupon(campaignId, couponCode, 2, 1, adminId));
            int couponId = intScalar("SELECT id_cupon FROM cupon WHERE codigo=?", couponCode);
            assertTrue(catalog.setCampaignState(campaignId, "inactiva", adminId));
            assertFalse(attemptFakePurchase(refillId, clientId, couponId), "una campaña inactiva no admite el cupón");
            assertTrue(catalog.setCampaignState(campaignId, "activa", adminId));
            String disposableCouponCode = couponCode + "DEL";
            assertTrue(catalog.generarCupon(campaignId, disposableCouponCode, 1, 1, adminId));
            int disposableCouponId = intScalar("SELECT id_cupon FROM cupon WHERE codigo=?", disposableCouponCode);
            assertEquals("deleted", catalog.deleteOrDeactivateCoupon(disposableCouponId, adminId), "cupón sin ventas se elimina de forma segura");
            assertEquals(0, maybeIntScalar("SELECT id_cupon FROM cupon WHERE id_cupon=?", disposableCouponId));
            String unusedCampaign = campaignName + " no coupon";
            assertTrue(catalog.saveCampaign(unusedCampaign, "porcentaje", 15d,
                    LocalDate.now().minusDays(1), LocalDate.now().plusDays(2), "activa", adminId, null));
            int unusedCampaignId = intScalar("SELECT id_campania FROM campania_descuento WHERE nombre=?", unusedCampaign);
            assertEquals("deleted", catalog.deleteOrDeactivateCampaign(unusedCampaignId, adminId), "campaña sin cupones se elimina de forma segura");
            assertEquals(0, maybeIntScalar("SELECT id_campania FROM campania_descuento WHERE id_campania=?", unusedCampaignId));
            assertTrue(catalog.editarCupon(couponId, couponCode, 2, 2, "activo", adminId));
            assertTrue(attemptFakePurchase(refillId, clientId, couponId), "un cupón activo y vigente se acepta");
            int couponSale = intScalar("SELECT v.id_venta FROM venta v JOIN detalle_venta d ON d.id_venta=v.id_venta WHERE v.id_cliente=? AND d.id_producto=? AND v.estado='pago_en_revision' ORDER BY v.id_venta DESC LIMIT 1", clientId, refillId);
            int couponPayment = intScalar("SELECT id_pago FROM pago WHERE id_venta=?", couponSale);
            assertEquals(0.24d, doubleScalar("SELECT descuento_total FROM venta WHERE id_venta=?", couponSale), 0.001d, "10% de S/ 2.35 redondeado a céntimos");
            assertEquals(1, stock(refillId));
            assertTrue(new PaymentReviewDAO().validate(couponPayment, couponSale, adminId, "rechazado"));
            assertEquals(2, stock(refillId), "rechazar la compra libera el stock reservado");
            assertTrue(catalog.editarCupon(couponId, couponCode, 1, 1, "activo", adminId));
            insertFakeCouponUse(tag, clientId, couponId);
            assertFalse(attemptFakePurchase(refillId, clientId, couponId), "se aplica el límite global de usos");
            assertTrue(catalog.editarCupon(couponId, couponCode, 5, 1, "activo", adminId));
            assertFalse(attemptFakePurchase(refillId, clientId, couponId), "se aplica el límite por cliente");
            assertEquals(1, intScalar("SELECT count(*) FROM venta WHERE numero_venta=?", "FAKE-" + tag));
            assertEquals("archived", catalog.deleteOrDeactivateCoupon(couponId, adminId), "el cupón con ventas se archiva");
            assertEquals("inactivo", stringScalar("SELECT estado FROM cupon WHERE id_cupon=?", couponId));
            assertTrue(intScalar("SELECT count(*) FROM venta WHERE id_cupon=?", couponId) >= 1, "se conserva el historial de ventas del cupón");
            assertEquals("archived", catalog.deleteOrDeactivateCampaign(campaignId, adminId), "la campaña con cupón se archiva");
            assertEquals("inactiva", stringScalar("SELECT estado FROM campania_descuento WHERE id_campania=?", campaignId));

            // Compra ficticia en modo test: reserva una unidad, se entrega y una segunda reserva rechazada se libera.
            ProductEntity publishLicense = catalog.getAllProductsForAdmin().stream()
                    .filter(p -> p.getIdProduct() == licenseId).findFirst().orElseThrow();
            publishLicense.setProductStatus(ProductStatus.publicado);
            publishLicense.setSaleVerified(true);
            assertTrue(catalog.updateProduct(publishLicense));
            assertTrue(attemptFakePurchase(licenseId, clientId, null), "compra fake en modo de prueba");
            int deliveredSale = intScalar("SELECT v.id_venta FROM venta v JOIN detalle_venta d ON d.id_venta=v.id_venta WHERE v.id_cliente=? AND d.id_producto=? AND v.estado='pago_en_revision' ORDER BY v.id_venta DESC LIMIT 1", clientId, licenseId);
            int deliveredPayment = intScalar("SELECT id_pago FROM pago WHERE id_venta=?", deliveredSale);
            assertEquals(1, stock(licenseId));
            assertEquals(1, intScalar("SELECT cantidad_reservada FROM inventario WHERE id_producto=?", licenseId));
            assertEquals(1, intScalar("SELECT count(*) FROM inventario_unidad_digital WHERE id_producto=? AND estado='reservada'", licenseId));
            assertTrue(new PaymentReviewDAO().validate(deliveredPayment, deliveredSale, employeeUserId, "aprobado"));
            assertTrue(new DispatchDAO().assignAutomaticProfileToSale(deliveredSale, employeeUserId));
            assertTrue(new SaleDAO().markFulfilledSale(deliveredSale, employeeUserId));
            assertEquals("entregada", stringScalar("SELECT estado FROM venta WHERE id_venta=?", deliveredSale));
            assertEquals("entregada", stringScalar("SELECT estado FROM entrega_unidad_digital WHERE id_detalle=(SELECT id_detalle FROM detalle_venta WHERE id_venta=?)", deliveredSale));
            assertEquals(0, intScalar("SELECT cantidad_reservada FROM inventario WHERE id_producto=?", licenseId));
            assertEquals(licenseSecret, new DispatchDAO().getCredentialForSale(deliveredSale, clientId).get(0).getContrasenaCuenta());

            assertTrue(attemptFakePurchase(licenseId, clientId, null), "segunda compra fake para probar rechazo");
            int rejectedSale = intScalar("SELECT v.id_venta FROM venta v JOIN detalle_venta d ON d.id_venta=v.id_venta WHERE v.id_cliente=? AND d.id_producto=? AND v.estado='pago_en_revision' ORDER BY v.id_venta DESC LIMIT 1", clientId, licenseId);
            int rejectedPayment = intScalar("SELECT id_pago FROM pago WHERE id_venta=?", rejectedSale);
            assertEquals(0, stock(licenseId));
            assertEquals(1, intScalar("SELECT cantidad_reservada FROM inventario WHERE id_producto=?", licenseId));
            assertTrue(new PaymentReviewDAO().validate(rejectedPayment, rejectedSale, employeeUserId, "rechazado"));
            assertEquals("cancelada", stringScalar("SELECT estado FROM venta WHERE id_venta=?", rejectedSale));
            assertEquals(1, stock(licenseId), "el rechazo libera nuevamente la unidad digital");
            assertEquals(0, intScalar("SELECT cantidad_reservada FROM inventario WHERE id_producto=?", licenseId));
            assertEquals(1, intScalar("SELECT count(*) FROM inventario_unidad_digital WHERE id_producto=? AND estado='disponible'", licenseId));

            // Una suscripción con cuenta completa usa la misma reserva y entrega segura que una cuenta dedicada.
            String subscriptionName = tag + " subscription account";
            int subscriptionId = digitalProduct(catalog, subscriptionName, categoryId, subscriptionType, adminId);
            productIds.add(subscriptionId);
            String subscriptionEmail = "fake.subscription." + suffix + "@example.invalid";
            String subscriptionPassword = "FAKE-SUBSCRIPTION-PASS-" + tag;
            String packedSubscription = CompleteAccountCredential.pack(subscriptionEmail, subscriptionPassword);
            assertTrue(inventory.registerDigitalUnit(subscriptionId, "cuenta_completa", packedSubscription, adminId));
            ProductEntity publishSubscription = catalog.getAllProductsForAdmin().stream()
                    .filter(p -> p.getIdProduct() == subscriptionId).findFirst().orElseThrow();
            publishSubscription.setProductStatus(ProductStatus.publicado);
            publishSubscription.setSaleVerified(true);
            assertTrue(catalog.updateProduct(publishSubscription));
            assertTrue(attemptFakePurchase(subscriptionId, clientId, null), "SUSCRIPCION con cuenta completa se reserva para su entrega");
            int subscriptionSale = intScalar("SELECT v.id_venta FROM venta v JOIN detalle_venta d ON d.id_venta=v.id_venta "
                    + "WHERE v.id_cliente=? AND d.id_producto=? AND v.estado='pago_en_revision' ORDER BY v.id_venta DESC LIMIT 1",
                    clientId, subscriptionId);
            int subscriptionPayment = intScalar("SELECT id_pago FROM pago WHERE id_venta=?", subscriptionSale);
            assertEquals(1, intScalar("SELECT count(*) FROM inventario_unidad_digital WHERE id_producto=? AND estado='reservada'", subscriptionId));
            assertTrue(new PaymentReviewDAO().validate(subscriptionPayment, subscriptionSale, employeeUserId, "aprobado"));
            assertTrue(new DispatchDAO().assignAutomaticProfileToSale(subscriptionSale, employeeUserId));
            assertTrue(new SaleDAO().markFulfilledSale(subscriptionSale, employeeUserId));
            var deliveredSubscription = new DispatchDAO().getCredentialForSale(subscriptionSale, clientId).get(0);
            assertTrue(deliveredSubscription.isCompleteAccount());
            assertEquals(subscriptionEmail, deliveredSubscription.getCorreoCuenta());
            assertEquals(subscriptionPassword, deliveredSubscription.getContrasenaCuenta());
            cleanupTestSales(clientId);
            assertEquals("paused", catalog.deleteOrPauseProduct(refillId), "el historial debe conservar el producto");
            ProductEntity disposable = product(tag + " disposable", categoryId, refillType, adminId, true);
            assertTrue(catalog.createProduct(disposable), "crear producto temporal sin historial");
            int disposableId = productId(tag + " disposable");
            assertEquals("deleted", catalog.deleteOrPauseProduct(disposableId), "baja segura sin referencias");
            assertEquals(0, maybeIntScalar("SELECT id_producto FROM producto WHERE id_producto=?", disposableId));

            // CRUD seguro de cliente y empleado; estado laboral/cuenta quedan sincronizados.
            assertTrue(users.editarCliente(clientId, "Cliente Editado", "Ficticio", clientEmail, null, "bloqueado"));
            assertNull(users.login(clientEmail, PASSWORD), "cliente bloqueado no conserva autenticación nueva");
            assertTrue(users.editarCliente(clientId, "Cliente", "Ficticio", clientEmail, null, "activo"));
            HttpClient employeeSession = login(employeeEmail);
            assertTrue(users.updateEmployee(employeeId, "Empleado", "Ficticio", employeeEmail, null,
                    employeeCode, "retirado", "activo"));
            assertEquals("inactivo", stringScalar("SELECT estado FROM usuario WHERE id_usuario=?", employeeUserId));
            HttpResponse<String> revoked = get(employeeSession, "/empleado/dashboard.xhtml");
            assertEquals(302, revoked.statusCode(), "la sesión del empleado se invalida al desactivarlo");
            assertTrue(revoked.headers().firstValue("Location").orElse("").contains("/index.xhtml"));
            assertTrue(users.updateEmployee(employeeId, "Empleado", "Ficticio", employeeEmail, null,
                    employeeCode, "activo", "activo"));
            assertTrue(users.deleteEmployee(employeeId)); employeeId = 0;
            cleanupTestSales(clientId);
            assertEquals("deleted", users.deleteOrDeactivateClient(clientId)); clientId = 0;

        } finally {
            if (employeeId > 0) {
                try { users.deleteEmployee(employeeId); } catch (Exception ignored) { }
            }
            if (clientId > 0) {
                try { cleanupTestSales(clientId); } catch (Exception ignored) { }
                try { users.deleteOrDeactivateClient(clientId); } catch (Exception ignored) { }
            }
            if (!employeesWereEnabled && adminId > 0) users.setEmployeesEnabled(false, adminId);
            cleanup(tag, emailRoot, couponCode, campaignName);
            if (adminId > 0) deleteUser(adminId);
        }
    }

    private static void verifyHttpRoles(String adminEmail, String employeeEmail, String clientEmail) throws Exception {
        HttpClient anonymous = client();
        assertEquals(200, get(anonymous, "/index.xhtml").statusCode());
        assertEquals(401, get(anonymous, "/api/v1/admin/estadisticas").statusCode());

        HttpClient admin = login(adminEmail);
        for (String path : List.of("/admin/dashboard.xhtml", "/admin/catalogo.xhtml", "/admin/inventario.xhtml", "/admin/metodos-pago.xhtml",
                "/admin/cupones.xhtml", "/admin/empleados.xhtml", "/admin/clientes.xhtml")) {
            HttpResponse<String> page = get(admin, path);
            assertEquals(200, page.statusCode(), path);
            assertTrue(page.body().contains("Datebayo Hub"), path + " debe renderizar la plantilla JSF");
        }
        assertEquals(200, get(admin, "/api/v1/admin/estadisticas").statusCode());

        HttpClient employee = login(employeeEmail);
        assertEquals(200, get(employee, "/empleado/dashboard.xhtml").statusCode());
        assertEquals(200, get(employee, "/empleado/pedidos.xhtml").statusCode());
        assertEquals(403, get(employee, "/admin/dashboard.xhtml").statusCode());
        assertEquals(403, get(employee, "/api/v1/admin/estadisticas").statusCode());

        HttpClient client = login(clientEmail);
        assertEquals(200, get(client, "/cliente/perfil.xhtml").statusCode());
        assertEquals(200, get(client, "/cliente/carrito.xhtml").statusCode());
        assertEquals(403, get(client, "/admin/dashboard.xhtml").statusCode());
        assertEquals(403, get(client, "/empleado/dashboard.xhtml").statusCode());
        assertEquals(403, get(client, "/api/v1/admin/estadisticas").statusCode());
        HttpResponse<String> catalog = get(anonymous, "/api/v1/productos");
        assertEquals(200, catalog.statusCode());
        Matcher imageMatcher = Pattern.compile("\\\"imagen\\\":\\\"([^\\\"]+)\\\"").matcher(catalog.body());
        int imageCount = 0;
        while (imageMatcher.find()) {
            String source = imageMatcher.group(1);
            String imageUrl = source.startsWith("http://") || source.startsWith("https://")
                    ? source : BASE + (source.startsWith("/") ? source : "/" + source);
            assertEquals(200, get(anonymous, URI.create(imageUrl).getRawPath().replace("/datebayo", "")
                    + (URI.create(imageUrl).getRawQuery() == null ? "" : "?" + URI.create(imageUrl).getRawQuery())).statusCode(), source);
            imageCount++;
        }
        int expectedPublished = new CatalogDAO().showProductsInTheCatalog().size();
        assertEquals(expectedPublished, imageCount, "el API entrega una imagen por cada producto actualmente publicado en PostgreSQL");
        assertEquals(404, get(anonymous, "/api/v1/productos/2147483647").statusCode());
        verifyLocales();
    }

    private static void verifyLocales() throws Exception {
        HttpClient browser = client();
        Map<String,String> expected = Map.of("es", "Ingresar", "en", "Sign in", "pt", "Entrar", "fr", "Connexion", "it", "Accedi");
        for (String language : List.of("es", "en", "pt", "fr", "it")) {
            HttpResponse<String> page = get(browser, "/index.xhtml");
            Matcher langForm = Pattern.compile("(?is)<form[^>]*id=\\\"langForm\\\".*?</form>").matcher(page.body());
            assertTrue(langForm.find(), "form de idioma JSF");
            String markup = langForm.group();
            String state = attribute(markup, "name=\\\"jakarta.faces.ViewState\\\"[^>]*value=\\\"([^\\\"]+)\\\"");
            Matcher link = Pattern.compile("(?is)<a id=\\\"([^\\\"]+)\\\"[^>]*>" + language.toUpperCase() + "</a>").matcher(markup);
            assertTrue(link.find(), "selector de idioma " + language);
            Map<String,String> fields = new LinkedHashMap<>();
            fields.put("langForm", "langForm"); fields.put(link.group(1), link.group(1));
            fields.put("jakarta.faces.ViewState", state);
            String body = fields.entrySet().stream().map(e -> enc(e.getKey()) + "=" + enc(e.getValue()))
                    .reduce((a,b) -> a + "&" + b).orElse("");
            HttpResponse<String> changed = browser.send(HttpRequest.newBuilder(URI.create(BASE + "/index.xhtml"))
                    .header("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
            assertTrue(changed.statusCode() == 302 || changed.statusCode() == 303 || changed.statusCode() == 200,
                    "POST idioma " + language + " status=" + changed.statusCode());
            HttpResponse<String> translated = get(browser, "/index.xhtml");
            assertEquals(200, translated.statusCode());
            assertTrue(translated.body().contains("<title>" + expected.get(language) + " · Datebayo Hub</title>"), language);
        }
    }

    private static HttpClient login(String email) throws Exception {
        HttpClient client = client();
        HttpResponse<String> page = get(client, "/index.xhtml");
        assertEquals(200, page.statusCode());
        String html = page.body();
        Matcher form = Pattern.compile("(?is)<form[^>]*id=\"loginForm\".*?</form>").matcher(html);
        assertTrue(form.find(), "formulario JSF de login");
        String formHtml = form.group();
        String viewState = attribute(formHtml, "name=\"jakarta.faces.ViewState\"[^>]*value=\"([^\"]+)\"");
        String buttonName = attribute(formHtml, "<input[^>]*type=\"submit\"[^>]*name=\"([^\"]+)\"");
        String buttonValue = attribute(formHtml, "<input[^>]*type=\"submit\"[^>]*value=\"([^\"]*)\"");
        Map<String,String> fields = new LinkedHashMap<>();
        fields.put("loginForm", "loginForm");
        fields.put("loginForm:correo", email);
        fields.put("loginForm:clave", PASSWORD);
        fields.put("jakarta.faces.ViewState", viewState);
        fields.put(buttonName, buttonValue);
        String body = fields.entrySet().stream().map(e -> enc(e.getKey()) + "=" + enc(e.getValue()))
                .reduce((a,b) -> a + "&" + b).orElse("");
        HttpResponse<String> response = client.send(HttpRequest.newBuilder(URI.create(BASE + "/index.xhtml"))
                .header("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
        assertTrue(response.statusCode() == 302 || response.statusCode() == 303 || response.statusCode() == 200,
                "POST JSF login status=" + response.statusCode());
        HttpResponse<String> follow = get(client, "/admin/dashboard.xhtml");
        if (email.contains(".employee@")) follow = get(client, "/empleado/dashboard.xhtml");
        if (email.contains(".client@")) follow = get(client, "/cliente/perfil.xhtml");
        assertEquals(200, follow.statusCode(), "sesión JSF para " + email);
        assertTrue(follow.body().contains("Datebayo Hub"));
        return client;
    }

    private static HttpClient client() {
        CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        return HttpClient.newBuilder().cookieHandler(cookies).followRedirects(HttpClient.Redirect.NEVER).build();
    }

    private static HttpResponse<String> get(HttpClient client, String path) throws IOException, InterruptedException {
        return client.send(HttpRequest.newBuilder(URI.create(BASE + path)).GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String attribute(String html, String expression) {
        Matcher m = Pattern.compile(expression, Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(html);
        assertTrue(m.find(), "Falta atributo de formulario: " + expression);
        return m.group(1);
    }

    private static String enc(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }

    private static UserEntity newUser(String email, String first, String last) {
        UserEntity u = new UserEntity(); u.setName(first); u.setLastname(last); u.setEmail(email);
        u.setPasswordHash(PasswordUtil.hash(PASSWORD)); u.setUserStatus(UserStatus.activo); return u;
    }

    private static int insertUserWithRole(String email, String role) throws SQLException {
        int userId;
        try (Connection c = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = c.prepareStatement("INSERT INTO usuario(nombres,apellidos,correo,password_hash,estado,fecha_registro,ultimo_acceso) VALUES(?,?,?,?, 'activo',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP) RETURNING id_usuario")) {
            ps.setString(1, "Admin Ficticio"); ps.setString(2, "Codex Test"); ps.setString(3, email);
            ps.setString(4, PasswordUtil.hash(PASSWORD));
            try (ResultSet rs = ps.executeQuery()) { assertTrue(rs.next()); userId = rs.getInt(1); }
        }
        try (Connection c = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = c.prepareStatement("INSERT INTO usuario_rol(id_usuario,id_rol) SELECT ?,id_rol FROM rol WHERE nombre=?")) {
            ps.setInt(1,userId); ps.setString(2,role); assertEquals(1,ps.executeUpdate());
        }
        return userId;
    }

    private static ProductEntity product(String name, int categoryId, int typeId, int adminId, boolean demo) {
        ProductEntity p = new ProductEntity(); p.setIdCategory(categoryId); p.setIdProductType(typeId);
        p.setName(name); p.setDescription("Descripción ficticia para aceptación automatizada " + name);
        p.setAdminNotes("Dato de prueba; no es inventario comercial"); p.setUrlImage("/resources/images/products/netflix.svg");
        p.setDivision("TECH_SOFTWARE"); p.setDuration("Prueba"); p.setPurchaseRequirements("Datos ficticios de QA");
        p.setPrice(3.5); p.setProductStatus(ProductStatus.borrador); p.setAllowsMiltiplePurchases(true);
        p.setMinimumQuantity(1); p.setMacximumQuantity(10); p.setCreatedBy(adminId); p.setDemoOnly(demo);
        p.setSaleVerified(false); p.setReferencePrice(true); p.setStockAvailable(0); return p;
    }

    private static int digitalProduct(CatalogDAO dao, String name, int category, int type, int adminId) throws Exception {
        assertTrue(dao.createProduct(product(name, category, type, adminId, true)), "crear producto ficticio " + name);
        return productId(name);
    }

    private static int productId(String name) throws SQLException { return intScalar("SELECT id_producto FROM producto WHERE nombre=?", name); }
    private static int typeId(String code) throws SQLException { return intScalar("SELECT id_tipo_producto FROM tipo_producto WHERE codigo=?", code); }
    private static int stock(int id) throws SQLException { return intScalar("SELECT cantidad_disponible FROM inventario WHERE id_producto=?", id); }

    private static String decryptUnit(int productId, String expected) throws Exception {
        String stored;
        try (Connection c=ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps=c.prepareStatement("SELECT credencial_cifrada FROM inventario_unidad_digital WHERE id_producto=?")) {
            ps.setInt(1,productId); try(ResultSet rs=ps.executeQuery()){assertTrue(rs.next()); stored=rs.getString(1);}
        }
        assertTrue(stored.startsWith("enc:v1:")); assertFalse(stored.contains(expected));
        return SecretVault.decrypt(stored);
    }

    private static void assertCiphertext(String sql, int id, String plaintext) throws Exception {
        try(Connection c=ConnectionPostgresSQL.getInstancia().getConexion(); PreparedStatement ps=c.prepareStatement(sql)) {
            ps.setInt(1,id); try(ResultSet rs=ps.executeQuery()) {
                assertTrue(rs.next()); String value=rs.getString(1);
                assertTrue(value.startsWith("enc:v1:")); assertFalse(value.contains(plaintext));
                assertEquals(plaintext, SecretVault.decrypt(value));
            }
        }
    }

    private record PaymentSnapshot(boolean enabled, String holder, String phone, String qrPath,
                                   String legacyQr, String instructions, boolean demo) { }

    private static boolean attemptFakePurchase(int productId, int clientId, Integer couponId) {
        PaymentSnapshot before;
        try (Connection c = ConnectionPostgresSQL.getInstancia().getConexion()) {
            try (PreparedStatement read = c.prepareStatement(
                    "SELECT habilitado,titular,telefono,qr_path,ruta_qr,instrucciones,modo_prueba "
                            + "FROM configuracion_pago WHERE metodo_pago='yape'")) {
                try (ResultSet rs = read.executeQuery()) {
                    if (!rs.next()) throw new IllegalStateException("Falta la configuración demo de Yape");
                    before = new PaymentSnapshot(rs.getBoolean(1), rs.getString(2), rs.getString(3),
                            rs.getString(4), rs.getString(5), rs.getString(6), rs.getBoolean(7));
                }
            }
            try (PreparedStatement fake = c.prepareStatement(
                    "UPDATE configuracion_pago SET habilitado=TRUE,titular='QA ficticio',telefono='999999999',"
                            + "qr_path=NULL,ruta_qr=NULL,instrucciones='Solo prueba local',modo_prueba=TRUE "
                            + "WHERE metodo_pago='yape'")) {
                if (fake.executeUpdate() != 1) throw new IllegalStateException("No se pudo activar el método demo");
            }
        } catch (SQLException e) { throw new IllegalStateException(e); }

        try {
            String suffix = UUID.randomUUID().toString();
            CartDTO cart = new CartDTO();
            ShoppingCartItemDTO item = new ShoppingCartItemDTO(productId, null, "QA ficticio", 0, 1);
            item.setPlayerId("QA-PLAYER"); item.setGameServer("QA"); cart.addItemShoppingCart(item);
            PayEntity pay = new PayEntity(); pay.setPaymentMethod("yape"); pay.setTransactionReference("FAKE-QA-" + suffix);
            byte[] digestInput = ("fake voucher " + suffix).getBytes(StandardCharsets.UTF_8);
            VoucherPayEntity voucher = new VoucherPayEntity();
            voucher.setFileName("voucher_999_" + suffix + ".png");
            voucher.setFileUrl("/comprobantes/" + voucher.getFileName()); voucher.setMimeType("image/png");
            voucher.setSha256(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(digestInput)));
            return new PurchaseDAO().register(clientId, cart, pay, voucher, couponId);
        } catch (Exception e) { throw new IllegalStateException(e); }
        finally {
            try (Connection c = ConnectionPostgresSQL.getInstancia().getConexion();
                 PreparedStatement restore = c.prepareStatement(
                         "UPDATE configuracion_pago SET habilitado=?,titular=?,telefono=?,qr_path=?,ruta_qr=?,"
                                 + "instrucciones=?,modo_prueba=? WHERE metodo_pago='yape'")) {
                restore.setBoolean(1, before.enabled()); restore.setString(2, before.holder());
                restore.setString(3, before.phone()); restore.setString(4, before.qrPath());
                restore.setString(5, before.legacyQr()); restore.setString(6, before.instructions());
                restore.setBoolean(7, before.demo()); restore.executeUpdate();
            } catch (SQLException e) { throw new IllegalStateException("No se restauró la configuración demo original", e); }
        }
    }
    private static void cleanupTestSales(int clientId) throws SQLException {
        String sales = "SELECT id_venta FROM venta WHERE id_cliente=?";
        String details = "SELECT id_detalle FROM detalle_venta WHERE id_venta IN (" + sales + ")";
        String payments = "SELECT id_pago FROM pago WHERE id_venta IN (" + sales + ")";
        try (Connection c=ConnectionPostgresSQL.getInstancia().getConexion()) {
            c.setAutoCommit(false);
            String[] statements = {
                    "DELETE FROM inventario_movimiento WHERE id_venta IN (" + sales + ") OR id_detalle IN (" + details + ")",
                    "DELETE FROM entrega_unidad_digital WHERE id_detalle IN (" + details + ")",
                    "UPDATE inventario_unidad_digital SET estado='disponible',id_detalle=NULL WHERE id_detalle IN (" + details + ")",
                    "DELETE FROM asignacion_producto WHERE id_detalle IN (" + details + ")",
                    "DELETE FROM solicitud_servicio WHERE id_detalle IN (" + details + ")",
                    "DELETE FROM historial_estado_venta WHERE id_venta IN (" + sales + ")",
                    "DELETE FROM validacion_pago WHERE id_pago IN (" + payments + ")",
                    "DELETE FROM comprobante_pago WHERE id_pago IN (" + payments + ")",
                    "DELETE FROM pago WHERE id_venta IN (" + sales + ")",
                    "DELETE FROM detalle_venta WHERE id_venta IN (" + sales + ")",
                    "DELETE FROM venta WHERE id_cliente=?"
            };
            for (String sql : statements) {
                try (PreparedStatement ps=c.prepareStatement(sql)) {
                    int occurrences = (int) sql.chars().filter(ch -> ch == '?').count();
                    for (int i=1; i<=occurrences; i++) ps.setInt(i,clientId);
                    ps.executeUpdate();
                }
            }
            c.commit();
        }
    }

    private static void deleteFakeCouponUse(String tag) throws SQLException {
        try (Connection c=ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps=c.prepareStatement("DELETE FROM venta WHERE numero_venta=?")) {
            ps.setString(1,"FAKE-"+tag); ps.executeUpdate();
        }
    }
    private static void insertFakeCouponUse(String tag, int clientId, int couponId) throws SQLException {
        try(Connection c=ConnectionPostgresSQL.getInstancia().getConexion(); PreparedStatement ps=c.prepareStatement(
                "INSERT INTO venta(numero_venta,id_cliente,estado,subtotal,descuento_total,total,id_cupon,observaciones) VALUES(?,?,'pago_en_revision',10,1,9,?,'venta ficticia de aceptación')")) {
            ps.setString(1,"FAKE-"+tag); ps.setInt(2,clientId); ps.setInt(3,couponId); assertEquals(1,ps.executeUpdate());
        }
    }

    private static int scalarInt(String sql) throws SQLException { return intScalar(sql); }
    private static String scalar(String sql) throws SQLException {
        try(Connection c=ConnectionPostgresSQL.getInstancia().getConexion(); PreparedStatement ps=c.prepareStatement(sql); ResultSet rs=ps.executeQuery()) {
            assertTrue(rs.next(),sql); return rs.getString(1);
        }
    }
    private static int intScalar(String sql, Object... args) throws SQLException {
        try(Connection c=ConnectionPostgresSQL.getInstancia().getConexion(); PreparedStatement ps=c.prepareStatement(sql)) {
            for(int i=0;i<args.length;i++) ps.setObject(i+1,args[i]);
            try(ResultSet rs=ps.executeQuery()){assertTrue(rs.next(),"Sin fila para SQL: "+sql);return rs.getInt(1);}
        }
    }
    private static double doubleScalar(String sql, Object... args) throws SQLException {
        try(Connection c=ConnectionPostgresSQL.getInstancia().getConexion(); PreparedStatement ps=c.prepareStatement(sql)) {
            for(int i=0;i<args.length;i++) ps.setObject(i+1,args[i]);
            try(ResultSet rs=ps.executeQuery()){assertTrue(rs.next(),"Sin fila para SQL: "+sql);return rs.getDouble(1);}
        }
    }

    private static int maybeIntScalar(String sql, Object... args) throws SQLException {
        try(Connection c=ConnectionPostgresSQL.getInstancia().getConexion(); PreparedStatement ps=c.prepareStatement(sql)) {
            for(int i=0;i<args.length;i++) ps.setObject(i+1,args[i]);
            try(ResultSet rs=ps.executeQuery()){return rs.next()?rs.getInt(1):0;}
        }
    }

    private static String stringScalar(String sql, Object... args) throws SQLException {
        try(Connection c=ConnectionPostgresSQL.getInstancia().getConexion(); PreparedStatement ps=c.prepareStatement(sql)) {
            for(int i=0;i<args.length;i++) ps.setObject(i+1,args[i]);
            try(ResultSet rs=ps.executeQuery()){assertTrue(rs.next(),"Sin fila para SQL: "+sql);return rs.getString(1);}
        }
    }

    private static void deleteUser(int id) {
        try(Connection c=ConnectionPostgresSQL.getInstancia().getConexion()) {
            try(PreparedStatement ps=c.prepareStatement("DELETE FROM usuario_rol WHERE id_usuario=?")){ps.setInt(1,id);ps.executeUpdate();}
            try(PreparedStatement ps=c.prepareStatement("DELETE FROM usuario WHERE id_usuario=?")){ps.setInt(1,id);ps.executeUpdate();}
        } catch(SQLException ignored) { }
    }

    private static void cleanup(String tag, String emailRoot, String couponCode, String campaignName) {
        try {
            int client = maybeIntScalar("SELECT id_usuario FROM usuario WHERE correo=?", emailRoot + ".client@example.invalid");
            if (client > 0) cleanupTestSales(client);
        } catch (SQLException cleanupFailure) {
            throw new IllegalStateException("No se pudieron limpiar ventas ficticias", cleanupFailure);
        }
        try(Connection c=ConnectionPostgresSQL.getInstancia().getConexion()) {
            c.setAutoCommit(false);
            int testClient=0;
            try(PreparedStatement ps=c.prepareStatement("SELECT id_usuario FROM usuario WHERE correo=?")) {
                ps.setString(1,emailRoot+".client@example.invalid"); try(ResultSet rs=ps.executeQuery()){if(rs.next())testClient=rs.getInt(1);}
            }
            try(PreparedStatement ps=c.prepareStatement("DELETE FROM venta WHERE numero_venta=?")){ps.setString(1,"FAKE-"+tag);ps.executeUpdate();}
            try(PreparedStatement ps=c.prepareStatement("DELETE FROM cupon WHERE codigo=?")){ps.setString(1,couponCode);ps.executeUpdate();}
            try(PreparedStatement ps=c.prepareStatement("DELETE FROM campania_descuento WHERE nombre=?")){ps.setString(1,campaignName);ps.executeUpdate();}
            try(PreparedStatement ps=c.prepareStatement("DELETE FROM inventario_movimiento WHERE id_producto IN (SELECT id_producto FROM producto WHERE nombre LIKE ?)")){ps.setString(1,tag+"%");ps.executeUpdate();}
            try(PreparedStatement ps=c.prepareStatement("DELETE FROM inventario_unidad_digital WHERE id_producto IN (SELECT id_producto FROM producto WHERE nombre LIKE ?)")){ps.setString(1,tag+"%");ps.executeUpdate();}
            try(PreparedStatement ps=c.prepareStatement("DELETE FROM perfil_digital WHERE id_cuenta IN (SELECT id_cuenta FROM cuenta_digital WHERE id_producto IN (SELECT id_producto FROM producto WHERE nombre LIKE ?))")){ps.setString(1,tag+"%");ps.executeUpdate();}
            try(PreparedStatement ps=c.prepareStatement("DELETE FROM cuenta_digital WHERE id_producto IN (SELECT id_producto FROM producto WHERE nombre LIKE ?)")){ps.setString(1,tag+"%");ps.executeUpdate();}
            try(PreparedStatement ps=c.prepareStatement("DELETE FROM inventario WHERE id_producto IN (SELECT id_producto FROM producto WHERE nombre LIKE ?)")){ps.setString(1,tag+"%");ps.executeUpdate();}
            try(PreparedStatement ps=c.prepareStatement("DELETE FROM producto_variante WHERE id_producto IN (SELECT id_producto FROM producto WHERE nombre LIKE ?)")){ps.setString(1,tag+"%");ps.executeUpdate();}
            try(PreparedStatement ps=c.prepareStatement("DELETE FROM producto WHERE nombre LIKE ?")){ps.setString(1,tag+"%");ps.executeUpdate();}
            if(testClient>0) try(PreparedStatement ps=c.prepareStatement("DELETE FROM usuario_rol WHERE id_usuario=?")){ps.setInt(1,testClient);ps.executeUpdate();}
            try(PreparedStatement ps=c.prepareStatement("DELETE FROM usuario WHERE correo LIKE ?")){ps.setString(1,emailRoot+".%@example.invalid");ps.executeUpdate();}
            c.commit();
        } catch(SQLException e) { throw new IllegalStateException("No se pudieron limpiar solo las filas ficticias Stage 2 " + tag, e); }
    }
}












