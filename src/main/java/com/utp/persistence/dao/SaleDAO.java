package com.utp.persistence.dao;

import com.utp.config.ConnectionPostgresSQL;
import com.utp.model.dto.SaleDTO;
import com.utp.model.entity.SaleEntity;
import com.utp.util.enums.SalesStatus;
import com.utp.util.mappers.SaleMapper;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * DAO de ventas. Regla RN07: no se vende sin stock; si algo falla se hace
 * ROLLBACK y no queda nada guardado a medias.
 */
public class SaleDAO {

    /** Marca como entregada una venta automática y libera la reserva de inventario. */
    public boolean markFulfilledSale(int saleId, int actorUserId) {
        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion()) {
            conn.setAutoCommit(false);
            try {
                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT estado FROM venta WHERE id_venta=? FOR UPDATE")) {
                    ps.setInt(1, saleId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next() || !"en_proceso".equals(rs.getString(1))) {
                            conn.rollback();
                            return false;
                        }
                    }
                }
                if (hasUnfulfilledWork(conn, saleId)) {
                    conn.rollback();
                    return false;
                }
                try (PreparedStatement delivered = conn.prepareStatement(
                        "UPDATE entrega_unidad_digital SET estado='entregada' WHERE estado='asignada' "
                                + "AND id_detalle IN (SELECT id_detalle FROM detalle_venta WHERE id_venta=?)")) {
                    delivered.setInt(1, saleId); delivered.executeUpdate();
                }
                releaseReservedStock(conn, saleId, actorUserId);
                try (PreparedStatement ps = conn.prepareStatement(
                        "UPDATE venta SET estado='entregada',id_empleado_responsable="
                                + "(SELECT id_empleado FROM empleado WHERE id_usuario=?),fecha_confirmacion=CURRENT_TIMESTAMP "
                                + "WHERE id_venta=? AND estado='en_proceso'")) {
                    ps.setInt(1, actorUserId);
                    ps.setInt(2, saleId);
                    if (ps.executeUpdate() != 1) throw new SQLException("No se pudo cerrar la venta");
                }
                insertStateHistory(conn, saleId, "en_proceso", "entregada", actorUserId,
                        "Entrega automática completada desde inventario autorizado");
                conn.commit();
                return true;
            } catch (SQLException e) {
                conn.rollback();
                return false;
            }
        } catch (SQLException | IllegalStateException e) {
            return false;
        }
    }

    public boolean cancelPendingSale(int saleId, int clientId) {
        if (saleId <= 0 || clientId <= 0) return false;
        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion()) {
            conn.setAutoCommit(false);
            try {
                String oldState;
                try (PreparedStatement sale = conn.prepareStatement("SELECT id_cliente,estado FROM venta WHERE id_venta=? FOR UPDATE")) {
                    sale.setInt(1, saleId);
                    try (ResultSet rs = sale.executeQuery()) {
                        if (!rs.next() || rs.getInt("id_cliente") != clientId || !"pago_en_revision".equals(rs.getString("estado"))) {
                            conn.rollback(); return false;
                        }
                        oldState = rs.getString("estado");
                    }
                }
                try (PreparedStatement payment = conn.prepareStatement("SELECT id_pago FROM pago WHERE id_venta=? AND estado='en_revision' FOR UPDATE")) {
                    payment.setInt(1, saleId);
                    try (ResultSet rs = payment.executeQuery()) { if (!rs.next()) { conn.rollback(); return false; } }
                }
                try (PreparedStatement payment = conn.prepareStatement("UPDATE pago SET estado='cancelado' WHERE id_venta=? AND estado='en_revision'")) {
                    payment.setInt(1, saleId);
                    if (payment.executeUpdate() != 1) { conn.rollback(); return false; }
                }
                try (PreparedStatement sale = conn.prepareStatement("UPDATE venta SET estado='cancelada' WHERE id_venta=? AND id_cliente=? AND estado='pago_en_revision'")) {
                    sale.setInt(1, saleId); sale.setInt(2, clientId);
                    if (sale.executeUpdate() != 1) throw new SQLException("No se pudo cancelar el pedido");
                }
                PaymentReviewDAO.restoreReservedInventory(conn, saleId, clientId, "Liberación por cancelación del cliente");
                try (PreparedStatement requests = conn.prepareStatement("UPDATE solicitud_servicio SET estado='cancelada',fecha_actualizacion=CURRENT_TIMESTAMP WHERE estado IN ('pendiente','en_proceso') AND id_detalle IN (SELECT id_detalle FROM detalle_venta WHERE id_venta=?)")) {
                    requests.setInt(1, saleId); requests.executeUpdate();
                }
                insertStateHistory(conn, saleId, oldState, "cancelada", clientId,
                        "Pedido cancelado por el cliente antes de validar el pago");
                conn.commit(); return true;
            } catch (SQLException e) { conn.rollback(); return false; }
        } catch (SQLException | IllegalStateException e) { return false; }
    }
    static boolean hasUnfulfilledWork(Connection conn, int saleId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT EXISTS (SELECT 1 FROM solicitud_servicio ss JOIN detalle_venta dv ON dv.id_detalle=ss.id_detalle "
                        + "WHERE dv.id_venta=? AND ss.estado IN ('pendiente','en_proceso')) "
                        + "OR EXISTS (SELECT 1 FROM detalle_venta dv JOIN producto p ON p.id_producto=dv.id_producto "
                        + "JOIN tipo_producto tp ON tp.id_tipo_producto=p.id_tipo_producto WHERE dv.id_venta=? "
                        + "AND tp.requiere_asignacion_inventario=TRUE AND dv.cantidad > "
                        + "((SELECT COUNT(*) FROM asignacion_producto ap WHERE ap.id_detalle=dv.id_detalle "
                        + "AND ap.id_perfil IS NOT NULL AND ap.estado IN ('asignada','entregada')) + "
                        + "(SELECT COUNT(*) FROM entrega_unidad_digital ed WHERE ed.id_detalle=dv.id_detalle "
                        + "AND ed.estado IN ('asignada','entregada'))))")) {
            ps.setInt(1, saleId);
            ps.setInt(2, saleId);
            try (ResultSet rs = ps.executeQuery()) { return rs.next() && rs.getBoolean(1); }
        }
    }

    static void releaseReservedStock(Connection conn, int saleId, int actorUserId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE inventario i SET cantidad_reservada=COALESCE(i.cantidad_reservada,0)-q.cantidad "
                        + "FROM (SELECT id_producto,SUM(cantidad)::INT cantidad FROM detalle_venta WHERE id_venta=? GROUP BY id_producto) q "
                        + "WHERE i.id_producto=q.id_producto AND COALESCE(i.cantidad_reservada,0)>=q.cantidad")) {
            ps.setInt(1, saleId);
            int changed = ps.executeUpdate();
            try (PreparedStatement count = conn.prepareStatement(
                    "SELECT COUNT(DISTINCT id_producto) FROM detalle_venta WHERE id_venta=?")) {
                count.setInt(1, saleId);
                try (ResultSet rs = count.executeQuery()) {
                    if (!rs.next() || changed != rs.getInt(1)) throw new SQLException("La reserva de inventario no coincide con el pedido");
                }
            }
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO inventario_movimiento(id_producto,tipo,cantidad,motivo,id_responsable,id_venta,id_detalle) "
                        + "SELECT id_producto,'asignacion',cantidad,'Entrega confirmada de la venta',?,id_venta,id_detalle "
                        + "FROM detalle_venta WHERE id_venta=?")) {
            ps.setInt(1, actorUserId); ps.setInt(2, saleId); ps.executeUpdate();
        }
    }

    static void insertStateHistory(Connection conn, int saleId, String previous, String next,
                                   int actorId, String note) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO historial_estado_venta(id_venta,estado_anterior,estado_nuevo,id_actor,nota) VALUES(?,?,?,?,?)")) {
            ps.setInt(1, saleId);
            ps.setString(2, previous);
            ps.setString(3, next);
            ps.setInt(4, actorId);
            ps.setString(5, note);
            ps.executeUpdate();
        }
    }

    private static final String SELECT_SALES =
            "SELECT v.id_venta, v.numero_venta, u.nombres AS nombres_cliente, u.apellidos AS apellidos_cliente, " +
            "u.correo, v.total, v.estado AS estado_venta, p.id_pago, p.metodo_pago, p.estado AS estado_pago, " +
            "v.fecha_creacion, concat_ws(E'\\n', NULLIF(v.observaciones, ''), sr.service_requests) AS observaciones, " +
            "cp.nombre_archivo AS voucher_file_name " +
            "FROM venta v " +
            "INNER JOIN usuario u ON v.id_cliente = u.id_usuario " +
            "LEFT JOIN pago p ON v.id_venta = p.id_venta " +
            "LEFT JOIN comprobante_pago cp ON p.id_pago = cp.id_pago " +
            "LEFT JOIN LATERAL (SELECT string_agg(dv.nombre_producto_snapshot || ' — ' || ss.datos_solicitud, E'\\n') AS service_requests " +
            "FROM detalle_venta dv JOIN solicitud_servicio ss ON ss.id_detalle = dv.id_detalle " +
            "WHERE dv.id_venta = v.id_venta AND ss.estado IN ('pendiente','en_proceso')) sr ON TRUE ";

    public List<SaleEntity> viewPurchaseHistory(int idClient) throws SQLException {
        List<SaleEntity> history = new ArrayList<>();
        String sql = "SELECT v.id_venta,v.numero_venta,v.id_cliente,v.id_empleado_responsable,v.estado,v.subtotal," +
                "v.descuento_total,v.total,v.fecha_creacion,v.fecha_confirmacion,v.observaciones," +
                "p.estado AS estado_pago,p.metodo_pago,p.referencia_transaccion " +
                "FROM venta v LEFT JOIN pago p ON p.id_venta=v.id_venta WHERE v.id_cliente=? ORDER BY v.fecha_creacion DESC";
        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, idClient);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    SaleEntity sale = new SaleEntity();
                    sale.setIdSale(rs.getInt("id_venta"));
                    sale.setSalesNumber(rs.getString("numero_venta"));
                    sale.setIdClient(rs.getInt("id_cliente"));
                    int idEmpleado = rs.getInt("id_empleado_responsable");
                    sale.setIdEmployee(rs.wasNull() ? null : idEmpleado);
                    String estado = rs.getString("estado");
                    if (estado != null) {
                        sale.setSaleStatus(SalesStatus.valueOf(estado.toLowerCase(Locale.ROOT)));
                    }
                    sale.setSubtotal(rs.getDouble("subtotal"));
                    sale.setTotalDiscount(rs.getDouble("descuento_total"));
                    sale.setTotal(rs.getDouble("total"));
                    sale.setCreationDate(rs.getTimestamp("fecha_creacion").toLocalDateTime());
                    java.sql.Timestamp conf = rs.getTimestamp("fecha_confirmacion");
                    sale.setConfirmationDate(conf != null ? conf.toLocalDateTime() : null);
                    sale.setObservation(rs.getString("observaciones"));
                    sale.setPaymentStatus(rs.getString("estado_pago"));
                    sale.setPaymentMethod(rs.getString("metodo_pago"));
                    sale.setTransactionReference(rs.getString("referencia_transaccion"));
                    history.add(sale);
                }
            }
        }
        return history;
    }

    /** Ventas en un estado concreto (p. ej. 'pago_en_revision' = pendientes de validar). */
    public List<SaleDTO> listGlobalSales(String estate) {
        return query(SELECT_SALES + "WHERE v.estado = ? ORDER BY v.fecha_creacion DESC", estate);
    }

    /** Historial: todo lo que ya NO está pendiente de validación. */
    public List<SaleDTO> listProcessedSales() {
        return query(SELECT_SALES + "WHERE v.estado <> 'pago_en_revision' ORDER BY v.fecha_creacion DESC", null);
    }

    public List<SaleDTO> listSaleByEmployee(int idEmployee) {
        // idEmployee llega como id de usuario (sesión); se traduce al id de empleado
        return query(SELECT_SALES + "WHERE v.id_empleado_responsable = " +
                "(SELECT id_empleado FROM empleado WHERE id_usuario = ?) " +
                "ORDER BY v.fecha_creacion DESC", idEmployee);
    }

    private List<SaleDTO> query(String sql, Object param) {
        List<SaleDTO> list = new ArrayList<>();
        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            if (param instanceof String s) ps.setString(1, s);
            else if (param instanceof Integer i) ps.setInt(1, i);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(SaleMapper.toSaleDTO(rs));
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return list;
    }


}
