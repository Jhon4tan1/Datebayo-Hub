package com.utp.persistence.dao;

import com.utp.config.ConnectionPostgresSQL;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;
import java.util.TreeMap;

/** Valida pago y cambia el estado de la venta dentro de una sola transacción. */
public class PaymentReviewDAO {

    public boolean validate(int paymentId, int saleId, int actorUserId, String result) {
        if (paymentId <= 0 || saleId <= 0 || actorUserId <= 0
                || !("aprobado".equals(result) || "rechazado".equals(result))) return false;

        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion()) {
            conn.setAutoCommit(false);
            try {
                String saleState = null;
                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT id_venta,estado FROM venta WHERE id_venta=? FOR UPDATE")) {
                    ps.setInt(1, saleId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) throw new SQLException("Venta no encontrada");
                        saleState = rs.getString("estado");
                    }
                }
                if (!"pago_en_revision".equals(saleState)) throw new SQLException("La venta ya no está pendiente");

                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT 1 FROM pago WHERE id_pago=? AND id_venta=? AND estado='en_revision' FOR UPDATE")) {
                    ps.setInt(1, paymentId);
                    ps.setInt(2, saleId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) throw new SQLException("Pago no encontrado o ya validado");
                    }
                }

                try (PreparedStatement ps = conn.prepareStatement(
                        "UPDATE pago SET estado=?,validado_por=?,fecha_validacion=CURRENT_TIMESTAMP "
                                + "WHERE id_pago=? AND id_venta=? AND estado='en_revision'")) {
                    ps.setString(1, result);
                    ps.setInt(2, actorUserId);
                    ps.setInt(3, paymentId);
                    ps.setInt(4, saleId);
                    if (ps.executeUpdate() != 1) throw new SQLException("El pago cambió durante la validación");
                }

                String nextState = "aprobado".equals(result) ? "en_proceso" : "cancelada";
                try (PreparedStatement ps = conn.prepareStatement(
                        "UPDATE venta SET estado=?,id_empleado_responsable=(SELECT id_empleado FROM empleado WHERE id_usuario=?), "
                                + "fecha_confirmacion=CASE WHEN ?='en_proceso' THEN CURRENT_TIMESTAMP ELSE fecha_confirmacion END "
                                + "WHERE id_venta=? AND estado='pago_en_revision'")) {
                    ps.setString(1, nextState);
                    ps.setInt(2, actorUserId);
                    ps.setString(3, nextState);
                    ps.setInt(4, saleId);
                    if (ps.executeUpdate() != 1) throw new SQLException("No se pudo cambiar el estado de la venta");
                }

                if ("rechazado".equals(result)) {
                    restoreReservedInventory(conn, saleId, actorUserId);
                    try (PreparedStatement ps = conn.prepareStatement(
                            "UPDATE solicitud_servicio SET estado='cancelada',fecha_actualizacion=CURRENT_TIMESTAMP "
                                    + "WHERE id_detalle IN (SELECT id_detalle FROM detalle_venta WHERE id_venta=?) "
                                    + "AND estado IN ('pendiente','en_proceso')")) {
                        ps.setInt(1, saleId);
                        ps.executeUpdate();
                    }
                } else {
                    try (PreparedStatement ps = conn.prepareStatement(
                            "UPDATE solicitud_servicio SET estado='en_proceso',fecha_actualizacion=CURRENT_TIMESTAMP "
                                    + "WHERE id_detalle IN (SELECT id_detalle FROM detalle_venta WHERE id_venta=?) "
                                    + "AND estado='pendiente'")) {
                        ps.setInt(1, saleId);
                        ps.executeUpdate();
                    }
                }

                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO validacion_pago(id_pago,id_usuario_validador,resultado) VALUES(?,?,?)")) {
                    ps.setInt(1, paymentId);
                    ps.setInt(2, actorUserId);
                    ps.setString(3, result);
                    ps.executeUpdate();
                }
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO historial_estado_venta(id_venta,estado_anterior,estado_nuevo,id_actor,nota) VALUES(?,?,?,?,?)")) {
                    ps.setInt(1, saleId);
                    ps.setString(2, saleState);
                    ps.setString(3, nextState);
                    ps.setInt(4, actorUserId);
                    ps.setString(5, "Pago " + result + " por el personal");
                    ps.executeUpdate();
                }
                conn.commit();
                return true;
            } catch (SQLException e) {
                conn.rollback();
                System.err.println("No se pudo validar el pago: " + e.getMessage());
                return false;
            }
        } catch (SQLException | IllegalStateException e) {
            System.err.println("No se pudo abrir la transacción de pago: " + e.getMessage());
            return false;
        }
    }

    static void restoreReservedInventory(Connection conn, int saleId, int actorUserId) throws SQLException {
        restoreReservedInventory(conn, saleId, actorUserId, "Liberación por rechazo del pago");
    }

    static void restoreReservedInventory(Connection conn, int saleId, int actorUserId, String reason) throws SQLException {
        Map<Integer, Integer> quantities = new TreeMap<>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT id_producto,SUM(cantidad) cantidad FROM detalle_venta WHERE id_venta=? GROUP BY id_producto")) {
            ps.setInt(1, saleId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) quantities.put(rs.getInt("id_producto"), rs.getInt("cantidad"));
            }
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE inventario_unidad_digital SET estado='disponible',id_detalle=NULL "
                        + "WHERE estado='reservada' AND id_detalle IN "
                        + "(SELECT id_detalle FROM detalle_venta WHERE id_venta=?)")) {
            ps.setInt(1, saleId); ps.executeUpdate();
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO inventario_movimiento(id_producto,tipo,cantidad,motivo,id_responsable,id_venta,id_detalle) "
                        + "SELECT id_producto,'liberacion',cantidad,?, ?,id_venta,id_detalle "
                        + "FROM detalle_venta WHERE id_venta=?")) {
            ps.setString(1, reason); ps.setInt(2, actorUserId); ps.setInt(3, saleId); ps.executeUpdate();
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE inventario SET cantidad_disponible=cantidad_disponible+?, "
                        + "cantidad_reservada=GREATEST(0,COALESCE(cantidad_reservada,0)-?) WHERE id_producto=?")) {
            for (Map.Entry<Integer, Integer> e : quantities.entrySet()) {
                ps.setInt(1, e.getValue());
                ps.setInt(2, e.getValue());
                ps.setInt(3, e.getKey());
                if (ps.executeUpdate() != 1) throw new SQLException("No se pudo restaurar el inventario");
            }
        }
    }
}