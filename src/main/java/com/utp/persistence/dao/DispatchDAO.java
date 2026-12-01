package com.utp.persistence.dao;

import com.utp.config.ConnectionPostgresSQL;
import com.utp.model.dto.CredentialDeliveredDTO;
import com.utp.util.mappers.DispatchMapper;
import com.utp.util.SecretVault;
import com.utp.util.CompleteAccountCredential;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class DispatchDAO {
    public List<CredentialDeliveredDTO> getCredentialForSale(int idSale, int idClient) {
        List<CredentialDeliveredDTO> list = new ArrayList<>();

        String sql = "SELECT v.numero_venta, dv.nombre_producto_snapshot AS nombre_producto, " +
                "cd.correo_cuenta, cd.contrasena_cifrada AS contrasena_cuenta, pd.nombre_perfil, pd.contrasena_perfil_cifrada " +
                "FROM venta v " +
                "INNER JOIN detalle_venta dv ON v.id_venta = dv.id_venta " +
                "INNER JOIN asignacion_producto ap ON dv.id_detalle = ap.id_detalle " +
                "INNER JOIN perfil_digital pd ON ap.id_perfil = pd.id_perfil " +
                "INNER JOIN cuenta_digital cd ON pd.id_cuenta = cd.id_cuenta " +
                "WHERE v.id_venta = ? AND v.id_cliente = ? AND v.estado = 'entregada' " +
                "AND ap.estado IN ('asignada', 'entregada')";

        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, idSale);
            ps.setInt(2, idClient);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    CredentialDeliveredDTO dto = DispatchMapper.toCredentialDeliveredDTO(rs);
                    dto.setContrasenaCuenta(SecretVault.decrypt(rs.getString("contrasena_cuenta")));
                    dto.setPinOContrasenaPerfil(SecretVault.decrypt(rs.getString("contrasena_perfil_cifrada")));
                    list.add(dto);
                }
            }
            String digitalSql = "SELECT v.numero_venta,d.nombre_producto_snapshot AS nombre_producto,u.clase,u.credencial_cifrada "
                    + "FROM entrega_unidad_digital e JOIN inventario_unidad_digital u ON u.id_unidad=e.id_unidad "
                    + "JOIN detalle_venta d ON d.id_detalle=e.id_detalle JOIN venta v ON v.id_venta=d.id_venta "
                    + "WHERE v.id_venta=? AND v.id_cliente=? AND v.estado='entregada' AND e.estado='entregada'";
            try (PreparedStatement digital = conn.prepareStatement(digitalSql)) {
                digital.setInt(1, idSale); digital.setInt(2, idClient);
                try (ResultSet rs = digital.executeQuery()) {
                    while (rs.next()) {
                        String unitClass = rs.getString("clase");
                        String credential = SecretVault.decrypt(rs.getString("credencial_cifrada"));
                        CredentialDeliveredDTO dto;
                        if ("cuenta_completa".equals(unitClass)) {
                            CompleteAccountCredential.Parts parts = CompleteAccountCredential.unpack(credential);
                            if (parts != null) {
                                dto = new CredentialDeliveredDTO(rs.getString("numero_venta"),
                                        rs.getString("nombre_producto"), parts.email(), parts.password(), "", "");
                                dto.setCompleteAccount(true);
                            } else {
                                // Compatibility for legacy complete-account values that were stored as one credential.
                                dto = new CredentialDeliveredDTO(rs.getString("numero_venta"),
                                        rs.getString("nombre_producto"), "", credential, unitClass, "");
                            }
                        } else {
                            dto = new CredentialDeliveredDTO(rs.getString("numero_venta"),
                                    rs.getString("nombre_producto"), "", credential, unitClass, "");
                        }
                        dto.setDigitalUnit(true);
                        list.add(dto);
                    }
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return list;
    }
    public boolean assignAutomaticProfileToSale(int idSale, int idEmployeeValidator) {
        if (idSale <= 0 || idEmployeeValidator <= 0) return false;
        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion()) {
            conn.setAutoCommit(false);
            try {
                try (PreparedStatement lock = conn.prepareStatement(
                        "SELECT 1 FROM venta v JOIN pago p ON p.id_venta=v.id_venta "
                                + "WHERE v.id_venta=? AND v.estado='en_proceso' AND p.estado='aprobado' FOR UPDATE OF v")) {
                    lock.setInt(1, idSale);
                    try (ResultSet row = lock.executeQuery()) {
                        if (!row.next()) { conn.rollback(); return false; }
                    }
                }

                boolean fullyAutomaticallyFulfilled = true;
                String sqlDetails = "SELECT dv.id_detalle,dv.id_producto,dv.cantidad,dv.solo_inventario_demo,"
                        + "tp.requiere_asignacion_inventario,tp.codigo "
                        + "FROM detalle_venta dv JOIN producto p ON p.id_producto=dv.id_producto "
                        + "JOIN tipo_producto tp ON tp.id_tipo_producto=p.id_tipo_producto "
                        + "WHERE dv.id_venta=? ORDER BY dv.id_detalle";
                try (PreparedStatement details = conn.prepareStatement(sqlDetails)) {
                    details.setInt(1, idSale);
                    try (ResultSet rows = details.executeQuery()) {
                        while (rows.next()) {
                            int detailId = rows.getInt("id_detalle");
                            int productId = rows.getInt("id_producto");
                            int quantity = rows.getInt("cantidad");
                            boolean demoInventoryOnly = rows.getBoolean("solo_inventario_demo");
                            String type = rows.getString("codigo");
                            if (!rows.getBoolean("requiere_asignacion_inventario")) {
                                fullyAutomaticallyFulfilled = false;
                                continue;
                            }

                            if ("CUENTA_PERFIL".equalsIgnoreCase(type)) {
                                int assigned = countProfilesAssigned(conn, detailId);
                                for (int i = assigned; i < quantity; i++) {
                                    Integer profileId = findAvailableProfile(conn, productId, demoInventoryOnly);
                                    if (profileId == null) { fullyAutomaticallyFulfilled = false; break; }
                                    try (PreparedStatement update = conn.prepareStatement(
                                            "UPDATE perfil_digital SET estado='asignado',fecha_asignacion=CURRENT_TIMESTAMP "
                                                    + "WHERE id_perfil=? AND estado='disponible'")) {
                                        update.setInt(1, profileId);
                                        if (update.executeUpdate() != 1) { fullyAutomaticallyFulfilled = false; break; }
                                    }
                                    try (PreparedStatement assign = conn.prepareStatement(
                                            "INSERT INTO asignacion_producto(id_detalle,id_perfil,estado) "
                                                    + "VALUES(?,?,'asignada') ON CONFLICT DO NOTHING")) {
                                        assign.setInt(1, detailId); assign.setInt(2, profileId);
                                        if (assign.executeUpdate() != 1) throw new SQLException("El perfil ya fue asignado");
                                    }
                                    try (PreparedStatement account = conn.prepareStatement(
                                            "UPDATE cuenta_digital c SET estado=CASE WHEN EXISTS "
                                                    + "(SELECT 1 FROM perfil_digital p WHERE p.id_cuenta=c.id_cuenta AND p.estado='disponible') "
                                                    + "THEN 'disponible' ELSE 'ocupada' END "
                                                    + "WHERE c.id_cuenta=(SELECT id_cuenta FROM perfil_digital WHERE id_perfil=?) "
                                                    + "AND c.estado<>'suspendida'")) {
                                        account.setInt(1, profileId); account.executeUpdate();
                                    }
                                }
                                if (countProfilesAssigned(conn, detailId) < quantity) fullyAutomaticallyFulfilled = false;
                            } else {
                                int assigned = countDigitalUnitsAssigned(conn, detailId);
                                for (int i = assigned; i < quantity; i++) {
                                    Long unitId = findReservedUnit(conn, productId, detailId);
                                    if (unitId == null) { fullyAutomaticallyFulfilled = false; break; }
                                    try (PreparedStatement mark = conn.prepareStatement(
                                            "UPDATE inventario_unidad_digital SET estado='asignada',asignado_en=CURRENT_TIMESTAMP "
                                                    + "WHERE id_unidad=? AND estado='reservada' AND id_detalle=?")) {
                                        mark.setLong(1, unitId); mark.setInt(2, detailId);
                                        if (mark.executeUpdate() != 1) { fullyAutomaticallyFulfilled = false; break; }
                                    }
                                    try (PreparedStatement delivery = conn.prepareStatement(
                                            "INSERT INTO entrega_unidad_digital(id_unidad,id_detalle,asignado_por) "
                                                    + "VALUES(?,?,?) ON CONFLICT(id_unidad) DO NOTHING")) {
                                        delivery.setLong(1, unitId); delivery.setInt(2, detailId);
                                        delivery.setInt(3, idEmployeeValidator);
                                        if (delivery.executeUpdate() != 1) throw new SQLException("La unidad ya fue asignada");
                                    }
                                }
                                if (countDigitalUnitsAssigned(conn, detailId) < quantity) fullyAutomaticallyFulfilled = false;
                            }
                        }
                    }
                }
                try (PreparedStatement request = conn.prepareStatement(
                        "UPDATE solicitud_servicio SET estado='en_proceso',fecha_actualizacion=CURRENT_TIMESTAMP "
                                + "WHERE id_detalle IN (SELECT id_detalle FROM detalle_venta WHERE id_venta=?) "
                                + "AND estado='pendiente'")) {
                    request.setInt(1, idSale); request.executeUpdate();
                }
                conn.commit();
                return fullyAutomaticallyFulfilled;
            } catch (SQLException e) {
                conn.rollback();
                return false;
            }
        } catch (SQLException | IllegalStateException e) { return false; }
    }

    private static int countProfilesAssigned(Connection conn, int detailId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT COUNT(*) FROM asignacion_producto WHERE id_detalle=? AND id_perfil IS NOT NULL AND estado IN ('asignada','entregada')")) {
            ps.setInt(1, detailId); try (ResultSet rs = ps.executeQuery()) { rs.next(); return rs.getInt(1); }
        }
    }

    private static int countDigitalUnitsAssigned(Connection conn, int detailId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT COUNT(*) FROM entrega_unidad_digital WHERE id_detalle=? AND estado IN ('asignada','entregada')")) {
            ps.setInt(1, detailId); try (ResultSet rs = ps.executeQuery()) { rs.next(); return rs.getInt(1); }
        }
    }

    private static Integer findAvailableProfile(Connection conn, int productId, boolean demoOnly) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT p.id_perfil FROM perfil_digital p JOIN cuenta_digital c ON p.id_cuenta=c.id_cuenta "
                        + "WHERE c.id_producto=? AND c.estado='disponible' AND p.estado='disponible' "
                        + "AND (?=FALSE OR c.observaciones LIKE 'DEMO_DATA:%') "
                        + "ORDER BY p.id_perfil LIMIT 1 FOR UPDATE OF p SKIP LOCKED")) {
            ps.setInt(1, productId); ps.setBoolean(2, demoOnly);
            try (ResultSet rs = ps.executeQuery()) { return rs.next() ? rs.getInt(1) : null; }
        }
    }

    private static Long findReservedUnit(Connection conn, int productId, int detailId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT id_unidad FROM inventario_unidad_digital WHERE id_producto=? AND id_detalle=? "
                        + "AND estado='reservada' ORDER BY id_unidad LIMIT 1 FOR UPDATE SKIP LOCKED")) {
            ps.setInt(1, productId); ps.setInt(2, detailId);
            try (ResultSet rs = ps.executeQuery()) { return rs.next() ? rs.getLong(1) : null; }
        }
    }
    /** Registra que el equipo ya atendió fuera de la plataforma una solicitud de servicio. */
    public boolean completeManualRequests(int idSale, int idEmployee) {
        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion()) {
            conn.setAutoCommit(false);
            String oldState = null;
            try (PreparedStatement ps = conn.prepareStatement("SELECT estado FROM venta WHERE id_venta=? FOR UPDATE")) {
                ps.setInt(1, idSale);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) oldState = rs.getString(1);
                }
            }
            if (!"en_proceso".equals(oldState)) { conn.rollback(); return false; }
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE solicitud_servicio SET estado='completada',fecha_actualizacion=CURRENT_TIMESTAMP "
                            + "WHERE estado='en_proceso' AND id_detalle IN (SELECT id_detalle FROM detalle_venta WHERE id_venta=?)")) {
                ps.setInt(1, idSale);
                if (ps.executeUpdate() == 0) { conn.rollback(); return false; }
            }
            if (!SaleDAO.hasUnfulfilledWork(conn, idSale)) {
                SaleDAO.releaseReservedStock(conn, idSale, idEmployee);
                try (PreparedStatement ps = conn.prepareStatement(
                        "UPDATE venta SET estado='entregada',id_empleado_responsable="
                                + "(SELECT id_empleado FROM empleado WHERE id_usuario=?),fecha_confirmacion=CURRENT_TIMESTAMP "
                                + "WHERE id_venta=? AND estado='en_proceso'")) {
                    ps.setInt(1, idEmployee);
                    ps.setInt(2, idSale);
                    if (ps.executeUpdate() != 1) throw new SQLException("No se pudo cerrar la venta");
                }
                SaleDAO.insertStateHistory(conn, idSale, oldState, "entregada", idEmployee,
                        "Atención manual confirmada por el personal");
            }
            conn.commit();
            return true;
        } catch (SQLException e) {
            return false;
        }
    }
}
