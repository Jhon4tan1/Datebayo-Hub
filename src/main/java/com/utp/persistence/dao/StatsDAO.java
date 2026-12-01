package com.utp.persistence.dao;

import com.utp.config.ConnectionPostgresSQL;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;

/** Consultas agregadas para los paneles (dashboard) y la API REST interna. */
public class StatsDAO {

    public Map<String, Object> employeeDashboard(int userId) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("pedidosPendientes", 0L);
        result.put("ventasEntregadas", 0L);
        try (Connection c = ConnectionPostgresSQL.getInstancia().getConexion()) {
            result.put("pedidosPendientes", count(c, "SELECT COUNT(*) FROM venta WHERE estado='pago_en_revision'"));
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT COUNT(*) FROM venta v JOIN empleado e ON e.id_empleado=v.id_empleado_responsable "
                            + "WHERE e.id_usuario=? AND v.estado='entregada'")) {
                ps.setInt(1, userId);
                try (ResultSet rs = ps.executeQuery()) { if (rs.next()) result.put("ventasEntregadas", rs.getLong(1)); }
            }
        } catch (SQLException | IllegalStateException e) { e.printStackTrace(); }
        return result;
    }

    private long count(Connection c, String sql) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getLong(1) : 0L;
        }
    }

    public Map<String, Object> dashboard() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("pedidosPendientes", 0L);
        m.put("ventasEntregadas", 0L);
        m.put("ingresos", 0.0);
        m.put("productosPublicados", 0L);
        m.put("productosSinStock", 0L);
        m.put("clientes", 0L);
        m.put("empleados", 0L);
        m.put("cuponesActivos", 0L);
        try (Connection c = ConnectionPostgresSQL.getInstancia().getConexion()) {
            m.put("pedidosPendientes", count(c, "SELECT COUNT(*) FROM venta WHERE estado = 'pago_en_revision'"));
            m.put("ventasEntregadas", count(c, "SELECT COUNT(*) FROM venta WHERE estado = 'entregada'"));
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT COALESCE(SUM(total),0) FROM venta WHERE estado = 'entregada'");
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next()) m.put("ingresos", rs.getDouble(1));
            }
            m.put("productosPublicados", count(c, "SELECT COUNT(*) FROM producto WHERE estado = 'publicado'"));
            m.put("productosSinStock", count(c,
                    "SELECT COUNT(*) FROM producto p LEFT JOIN inventario i ON i.id_producto = p.id_producto " +
                    "WHERE p.estado = 'publicado' AND COALESCE(i.cantidad_disponible,0) = 0"));
            m.put("clientes", count(c,
                    "SELECT COUNT(*) FROM usuario_rol ur JOIN rol r ON r.id_rol = ur.id_rol WHERE r.nombre = 'CLIENTE'"));
            m.put("empleados", count(c, "SELECT COUNT(*) FROM empleado WHERE estado_laboral = 'activo'"));
            m.put("cuponesActivos", count(c,
                    "SELECT COUNT(*) FROM cupon cp JOIN campania_descuento cd ON cd.id_campania=cp.id_campania " +
                    "WHERE cp.estado='activo' AND cd.estado='activa' " +
                    "AND cd.fecha_inicio<=CURRENT_TIMESTAMP AND cd.fecha_fin>CURRENT_TIMESTAMP"));
        } catch (SQLException | IllegalStateException e) {
            e.printStackTrace();
        }
        return m;
    }

    public Map<String, Integer> salesByStatus() {
        Map<String, Integer> m = new LinkedHashMap<>();
        try (Connection c = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = c.prepareStatement(
                     "SELECT estado, COUNT(*) FROM venta GROUP BY estado ORDER BY estado");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) m.put(rs.getString(1), rs.getInt(2));
        } catch (SQLException | IllegalStateException e) {
            e.printStackTrace();
        }
        return m;
    }
}
