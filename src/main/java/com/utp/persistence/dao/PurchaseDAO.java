package com.utp.persistence.dao;

import com.utp.config.ConnectionPostgresSQL;
import com.utp.persistence.dao.CatalogDAO;
import com.utp.model.dto.CartDTO;
import com.utp.model.dto.ShoppingCartItemDTO;
import com.utp.model.entity.PayEntity;
import com.utp.model.entity.VoucherPayEntity;
import com.utp.service.CouponDiscountPolicy;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Registra una compra completa dentro de una sola transacción JDBC.
 * Precio, elegibilidad, cupón, pago y stock se vuelven a validar en el servidor.
 */
public class PurchaseDAO {

    private static final BigDecimal ZERO = new BigDecimal("0.00");

    public boolean register(int clientId, CartDTO cart, PayEntity pay,
                            VoucherPayEntity voucher, Integer couponId) {
        if (clientId <= 0 || cart == null || cart.getItems() == null || cart.getItems().isEmpty()
                || pay == null || !validReference(pay.getTransactionReference()) || voucher == null || !validVoucher(voucher)) return false;

        String method = pay.getPaymentMethod() == null ? "" : pay.getPaymentMethod().trim().toLowerCase(Locale.ROOT);
        if (!List.of("yape", "plin", "transferencia_bbva", "transferencia_bcp").contains(method)) return false;

        Map<Integer, ShoppingCartItemDTO> requested = new LinkedHashMap<>();
        for (ShoppingCartItemDTO item : cart.getItems()) {
            if (item == null || item.getIdProduct() <= 0 || item.getQuantity() <= 0 || item.getQuantity() > 99
                    || item.getIdProductVariant() != null) return false;
            ShoppingCartItemDTO previous = requested.get(item.getIdProduct());
            if (previous == null) requested.put(item.getIdProduct(), item);
            else {
                int combined = previous.getQuantity() + item.getQuantity();
                if (combined > 99) return false;
                previous.setQuantity(combined);
            }
        }

        List<ShoppingCartItemDTO> lockedItems = new ArrayList<>(requested.values());
        lockedItems.sort(Comparator.comparingInt(ShoppingCartItemDTO::getIdProduct));
        String saleNumber = "DH-" + UUID.randomUUID().toString().substring(0, 12).toUpperCase(Locale.ROOT);

        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion()) {
            conn.setAutoCommit(false);
            try {
                ensureTestPaymentMethod(conn, method);
                BigDecimal subtotal = ZERO;

                String productSql = "SELECT p.nombre,p.precio,p.estado,p.es_demo,p.venta_verificada, "
                        + "p.permite_compra_multiple,p.cantidad_minima,p.cantidad_maxima, "
                        + "tp.codigo,tp.requiere_datos_cliente,COALESCE(i.cantidad_disponible,0) AS stock_fisico, "
                        + CatalogDAO.SELLABLE_STOCK_SQL + " AS stock_venta "
                        + "FROM producto p JOIN tipo_producto tp ON tp.id_tipo_producto=p.id_tipo_producto "
                        + "LEFT JOIN inventario i ON i.id_producto=p.id_producto "
                        + "WHERE p.id_producto=? "
                        + "AND NOT EXISTS (SELECT 1 FROM producto_alias_catalogo_v3 pa WHERE pa.id_producto_alias=p.id_producto) "
                        + "FOR UPDATE OF p";
                try (PreparedStatement psProduct = conn.prepareStatement(productSql)) {
                    for (ShoppingCartItemDTO item : lockedItems) {
                        psProduct.setInt(1, item.getIdProduct());
                        try (ResultSet rs = psProduct.executeQuery()) {
                            if (!rs.next()) throw new SQLException("Producto no disponible");
                            String status = rs.getString("estado");
                            BigDecimal price = rs.getBigDecimal("precio");
                            boolean demoOnly = rs.getBoolean("es_demo");
                            boolean saleVerified = rs.getBoolean("venta_verificada");
                            int sellableStock = rs.getInt("stock_venta");
                            boolean purchasable = "publicado".equals(status) && price != null && price.signum() > 0
                                    && sellableStock > 0;
                            if (!purchasable) throw new SQLException("Producto sin venta verificada");
                            if (item.getQuantity() > sellableStock) throw new SQLException("No hay unidades disponibles para la cantidad solicitada");
                            if (!rs.getBoolean("permite_compra_multiple") && item.getQuantity() > 1)
                                throw new SQLException("La cantidad solicitada no está permitida");
                            int minimum = rs.getInt("cantidad_minima");
                            int maximum = rs.getInt("cantidad_maxima");
                            boolean maxIsNull = rs.wasNull();
                            if (item.getQuantity() < Math.max(1, minimum) || (!maxIsNull && item.getQuantity() > maximum))
                                throw new SQLException("La cantidad solicitada está fuera del límite");

                            String type = rs.getString("codigo");
                            boolean requiresData = rs.getBoolean("requiere_datos_cliente");
                            validateServiceData(item, type, requiresData);
                            item.setName(rs.getString("nombre"));
                            item.setUnitPrice(price.doubleValue());
                            item.setProductTypeCode(type);
                            item.setRequiresCustomerData(requiresData);
                            item.setDemoInventorySale(!demoOnly && !saleVerified);
                            subtotal = subtotal.add(price.multiply(BigDecimal.valueOf(item.getQuantity())));
                        }
                    }
                }

                if (subtotal.signum() <= 0 || subtotal.compareTo(new BigDecimal("99999999.99")) > 0)
                    throw new SQLException("Total fuera del rango permitido");
                subtotal = subtotal.setScale(2, RoundingMode.HALF_UP);

                BigDecimal discount = ZERO;
                if (couponId != null) discount = couponDiscount(conn, couponId, clientId, subtotal);
                BigDecimal total = subtotal.subtract(discount).setScale(2, RoundingMode.HALF_UP);
                if (total.signum() <= 0) throw new SQLException("El total debe ser mayor a cero");

                int saleId = insertSale(conn, saleNumber, clientId, subtotal, discount, total, couponId,
                        cart.getObservation());
                insertDetailsAndReserveStock(conn, saleId, lockedItems, clientId);
                int paymentId = insertPaymentAndVoucher(conn, saleId, method, total, pay.getTransactionReference(), voucher);
                if (paymentId <= 0) throw new SQLException("No se guardó el comprobante del pago");
                recordSaleState(conn, saleId, "pago_en_revision", clientId, "Compra y comprobante recibidos");
                conn.commit();
                return true;
            } catch (Exception e) {
                conn.rollback();
                System.err.println("Compra revertida: " + e.getMessage());
                return false;
            }
        } catch (SQLException | IllegalStateException e) {
            System.err.println("No se pudo registrar la compra: " + e.getMessage());
            return false;
        }
    }

    private static void ensureTestPaymentMethod(Connection conn, String method) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT habilitado,modo_prueba,titular,telefono,cuenta_bancaria,cci,qr_path,ruta_qr FROM configuracion_pago WHERE metodo_pago=?")) {
            ps.setString(1, method);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next() || !rs.getBoolean("habilitado") || !rs.getBoolean("modo_prueba")
                        || rs.getString("titular") == null || rs.getString("titular").isBlank()) {
                    throw new SQLException("El método solo se acepta si está activo, configurado y en modo de prueba");
                }
                String qr = rs.getString("qr_path");
                if (qr == null || qr.isBlank()) qr = rs.getString("ruta_qr");
                boolean ready = method.startsWith("transferencia_")
                        ? rs.getString("cuenta_bancaria") != null
                            && rs.getString("cci") != null && rs.getString("cci").matches("[0-9]{20}")
                        : (rs.getString("telefono") != null && !rs.getString("telefono").isBlank())
                            || (qr != null && !qr.isBlank());
                if (!ready) throw new SQLException("El destino de pago no está listo");
            }
        }
    }
    private static void validateServiceData(ShoppingCartItemDTO item, String type, boolean required) throws SQLException {
        if (!required) return;
        if ("RECARGA".equalsIgnoreCase(type)) {
            if (item.getPlayerId() == null || !item.getPlayerId().matches("[A-Za-z0-9_-]{3,40}")
                    || item.getGameServer() == null || item.getGameServer().isBlank()
                    || item.getGameServer().length() > 80)
                throw new SQLException("Faltan los datos mínimos de la recarga");
        } else if (item.getServiceData() == null || item.getServiceData().isBlank()
                || item.getServiceData().length() > 250) {
            throw new SQLException("Faltan los datos mínimos del servicio");
        }
    }

    private static BigDecimal couponDiscount(Connection conn, int couponId, int clientId,
                                             BigDecimal subtotal) throws SQLException {
        String sql = "SELECT c.limite_usos,c.usos_por_cliente,c.requiere_asignacion, "
                + "cd.porcentaje_descuento,cd.tipo_descuento,cd.monto_descuento,cd.monto_minimo,cd.descuento_maximo "
                + "FROM cupon c JOIN campania_descuento cd ON cd.id_campania=c.id_campania "
                + "WHERE c.id_cupon=? AND c.estado='activo' AND cd.estado='activa' "
                + "AND CURRENT_TIMESTAMP BETWEEN cd.fecha_inicio AND cd.fecha_fin FOR UPDATE OF c,cd";
        int limit;
        int perCustomerLimit;
        boolean requireAssignment;
        BigDecimal percentage;
        String discountType;
        BigDecimal fixedAmount;
        BigDecimal minimum;
        BigDecimal maximum;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, couponId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new SQLException("Cupón vencido o inactivo");
                limit = rs.getInt("limite_usos");
                if (rs.wasNull()) limit = -1;
                perCustomerLimit = rs.getInt("usos_por_cliente");
                if (rs.wasNull()) perCustomerLimit = -1;
                requireAssignment = rs.getBoolean("requiere_asignacion");
                percentage = rs.getBigDecimal("porcentaje_descuento");
                discountType = rs.getString("tipo_descuento");
                fixedAmount = rs.getBigDecimal("monto_descuento");
                minimum = rs.getBigDecimal("monto_minimo");
                maximum = rs.getBigDecimal("descuento_maximo");
            }
        }
        if (requireAssignment) {
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT 1 FROM cupon_asignado WHERE id_cupon=? AND id_cliente=?")) {
                ps.setInt(1, couponId);
                ps.setInt(2, clientId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) throw new SQLException("El cupón no pertenece a este cliente");
                }
            }
        }
        long uses = countUses(conn, couponId, null);
        if (limit >= 0 && uses >= limit) throw new SQLException("Cupón agotado");
        if (perCustomerLimit >= 0 && countUses(conn, couponId, clientId) >= perCustomerLimit)
            throw new SQLException("El cliente ya usó este cupón");
        try {
            BigDecimal min = minimum == null ? ZERO : minimum;
            BigDecimal cap = maximum != null && maximum.signum() > 0 ? maximum : null;
            return "monto_fijo".equals(discountType)
                    ? CouponDiscountPolicy.calculateFixed(subtotal, fixedAmount, min, cap)
                    : CouponDiscountPolicy.calculate(subtotal, percentage, min, cap);
        } catch (IllegalArgumentException e) {
            throw new SQLException(e.getMessage(), e);
        }
    }

    private static long countUses(Connection conn, int couponId, Integer clientId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM venta WHERE id_cupon=? AND estado NOT IN ('cancelada','reembolsada')"
                + (clientId == null ? "" : " AND id_cliente=?");
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, couponId);
            if (clientId != null) ps.setInt(2, clientId);
            try (ResultSet rs = ps.executeQuery()) { rs.next(); return rs.getLong(1); }
        }
    }

    private static int insertSale(Connection conn, String number, int clientId, BigDecimal subtotal,
                                  BigDecimal discount, BigDecimal total, Integer couponId,
                                  String observation) throws SQLException {
        String sql = "INSERT INTO venta(numero_venta,id_cliente,estado,subtotal,descuento_total,total,id_cupon,observaciones) "
                + "VALUES(?,?,'pago_en_revision',?,?,?,?,?) RETURNING id_venta";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, number);
            ps.setInt(2, clientId);
            ps.setBigDecimal(3, subtotal);
            ps.setBigDecimal(4, discount);
            ps.setBigDecimal(5, total);
            if (couponId == null) ps.setNull(6, Types.INTEGER); else ps.setInt(6, couponId);
            String cleanObservation = observation == null ? "" : observation.trim();
            ps.setString(7, cleanObservation.length() > 2000 ? cleanObservation.substring(0, 2000) : cleanObservation);
            try (ResultSet rs = ps.executeQuery()) { return rs.next() ? rs.getInt(1) : -1; }
        }
    }

    private static void insertDetailsAndReserveStock(Connection conn, int saleId,
                                                     List<ShoppingCartItemDTO> items, int responsibleId) throws SQLException {
        String detailSql = "INSERT INTO detalle_venta(id_venta,id_producto,nombre_producto_snapshot,precio_unitario,"
                + "cantidad,subtotal,descuento,total_linea,solo_inventario_demo) VALUES(?,?,?,?,?,?,0,?,?) RETURNING id_detalle";
        String requestSql = "INSERT INTO solicitud_servicio(id_detalle,tipo_solicitud,datos_solicitud) VALUES(?,?,?)";
        String stockSql = "UPDATE inventario SET cantidad_disponible=cantidad_disponible-?, "
                + "cantidad_reservada=COALESCE(cantidad_reservada,0)+? WHERE id_producto=? AND cantidad_disponible>=?";
        try (PreparedStatement detail = conn.prepareStatement(detailSql);
             PreparedStatement request = conn.prepareStatement(requestSql);
             PreparedStatement stock = conn.prepareStatement(stockSql)) {
            for (ShoppingCartItemDTO item : items) {
                BigDecimal line = BigDecimal.valueOf(item.getUnitPrice()).multiply(BigDecimal.valueOf(item.getQuantity()))
                        .setScale(2, RoundingMode.HALF_UP);
                detail.setInt(1, saleId);
                detail.setInt(2, item.getIdProduct());
                detail.setString(3, item.getName());
                detail.setBigDecimal(4, BigDecimal.valueOf(item.getUnitPrice()).setScale(2, RoundingMode.HALF_UP));
                detail.setInt(5, item.getQuantity());
                detail.setBigDecimal(6, line);
                detail.setBigDecimal(7, line);
                detail.setBoolean(8, item.isDemoInventorySale());
                int detailId;
                try (ResultSet rs = detail.executeQuery()) {
                    if (!rs.next()) throw new SQLException("No se pudo crear la línea de venta");
                    detailId = rs.getInt(1);
                }
                if (item.isRequiresCustomerData()) {
                    String data = "RECARGA".equalsIgnoreCase(item.getProductTypeCode())
                            ? "ID jugador: " + item.getPlayerId().trim() + " | Región: " + item.getGameServer().trim()
                            : item.getServiceData().trim();
                    request.setInt(1, detailId);
                    request.setString(2, item.getProductTypeCode());
                    request.setString(3, data);
                    request.executeUpdate();
                }
                if ("CUENTA_PERFIL".equalsIgnoreCase(item.getProductTypeCode())) {
                    int profilesAvailable;
                    int stockReserved;
                    try (PreparedStatement check = conn.prepareStatement(
                            "SELECT COUNT(*) FROM perfil_digital d JOIN cuenta_digital c ON c.id_cuenta=d.id_cuenta "
                                    + "WHERE c.id_producto=? AND c.estado='disponible' AND d.estado='disponible' "
                                    + "AND (?=FALSE OR c.observaciones LIKE 'DEMO_DATA:%')")) {
                        check.setInt(1, item.getIdProduct());
                        check.setBoolean(2, item.isDemoInventorySale());
                        try (ResultSet rs = check.executeQuery()) { rs.next(); profilesAvailable = rs.getInt(1); }
                    }
                    try (PreparedStatement check = conn.prepareStatement(
                            "SELECT COALESCE(cantidad_reservada,0) FROM inventario WHERE id_producto=?")) {
                        check.setInt(1, item.getIdProduct());
                        try (ResultSet rs = check.executeQuery()) { rs.next(); stockReserved = rs.getInt(1); }
                    }
                    if (profilesAvailable < stockReserved + item.getQuantity())
                        throw new SQLException("No hay perfiles disponibles en cuentas activas");
                }
                stock.setInt(1, item.getQuantity());
                stock.setInt(2, item.getQuantity());
                stock.setInt(3, item.getIdProduct());
                stock.setInt(4, item.getQuantity());
                if (stock.executeUpdate() != 1) throw new SQLException("Producto agotado durante el checkout");

                if (List.of("CUENTA_COMPLETA", "SUSCRIPCION", "LICENCIA_DIGITAL", "TARJETA_DIGITAL")
                        .contains(item.getProductTypeCode().toUpperCase(Locale.ROOT))) {
                    String reserveUnits = "WITH unidades AS (SELECT id_unidad FROM inventario_unidad_digital "
                            + "WHERE id_producto=? AND estado='disponible' AND (?=FALSE OR es_demo=TRUE) ORDER BY id_unidad "
                            + "FOR UPDATE SKIP LOCKED LIMIT ?) UPDATE inventario_unidad_digital u "
                            + "SET estado='reservada',id_detalle=? FROM unidades WHERE u.id_unidad=unidades.id_unidad";
                    try (PreparedStatement reserve = conn.prepareStatement(reserveUnits)) {
                        reserve.setInt(1, item.getIdProduct()); reserve.setBoolean(2, item.isDemoInventorySale());
                        reserve.setInt(3, item.getQuantity()); reserve.setInt(4, detailId);
                        if (reserve.executeUpdate() != item.getQuantity()) throw new SQLException("No hay unidades digitales suficientes");
                    }
                }
                try (PreparedStatement movement = conn.prepareStatement(
                        "INSERT INTO inventario_movimiento(id_producto,tipo,cantidad,motivo,id_responsable,id_venta,id_detalle) "
                                + "VALUES(?,'reserva',?,?,?, ?,?)")) {
                    movement.setInt(1, item.getIdProduct()); movement.setInt(2, item.getQuantity());
                    movement.setString(3, "Reserva asociada a la venta " + saleId); movement.setInt(4, responsibleId);
                    movement.setInt(5, saleId); movement.setInt(6, detailId); movement.executeUpdate();
                }
            }
        }
    }

    private static int insertPaymentAndVoucher(Connection conn, int saleId, String method,
                                                BigDecimal total, String reference,
                                                VoucherPayEntity voucher) throws SQLException {
        String cleanReference = reference == null ? "" : reference.trim();
        if (!validReference(cleanReference)) throw new SQLException("Número de operación inválido");
        String paymentSql = "INSERT INTO pago(id_venta,metodo_pago,monto,estado,referencia_transaccion) "
                + "VALUES(?,?,?,'en_revision',?) RETURNING id_pago";
        int paymentId;
        try (PreparedStatement ps = conn.prepareStatement(paymentSql)) {
            ps.setInt(1, saleId);
            ps.setString(2, method);
            ps.setBigDecimal(3, total);
            ps.setString(4, cleanReference);
            try (ResultSet rs = ps.executeQuery()) { if (!rs.next()) return -1; paymentId = rs.getInt(1); }
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO comprobante_pago(id_pago,url_archivo,nombre_archivo,tipo_mime,sha256) VALUES(?,?,?,?,?)")) {
            ps.setInt(1, paymentId);
            ps.setString(2, voucher.getFileUrl());
            ps.setString(3, voucher.getFileName());
            ps.setString(4, voucher.getMimeType());
            ps.setString(5, voucher.getSha256());
            ps.executeUpdate();
        }
        return paymentId;
    }
    private static void recordSaleState(Connection conn, int saleId, String state,
                                        int actorId, String note) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO historial_estado_venta(id_venta,estado_anterior,estado_nuevo,id_actor,nota) "
                        + "VALUES(?,NULL,?,?,?)")) {
            ps.setInt(1, saleId);
            ps.setString(2, state);
            ps.setInt(3, actorId);
            ps.setString(4, note);
            ps.executeUpdate();
        }
    }

    private static boolean validReference(String ref) { return ref != null && ref.trim().matches("[A-Za-z0-9._/-]{3,80}"); }

    private static boolean validVoucher(VoucherPayEntity voucher) {
        if (voucher.getFileName() == null || voucher.getFileUrl() == null || voucher.getMimeType() == null || voucher.getSha256()==null || !voucher.getSha256().matches("[0-9a-f]{64}")) return false;
        String name = voucher.getFileName();
        if (!name.matches("voucher_[0-9]+_[0-9a-f-]{36}\\.(jpg|png)")) return false;
        String mime = voucher.getMimeType().toLowerCase(Locale.ROOT);
        return voucher.getFileUrl().equals("/comprobantes/" + name)
                && List.of("image/jpeg", "image/png").contains(mime);
    }
}
