package com.utp.persistence.dao;

import com.utp.config.ConnectionPostgresSQL;
import com.utp.model.dto.CredentialDeliveredDTO;
import com.utp.model.entity.DigitalAccountEntity;
import com.utp.model.entity.DigitalProfileEntity;
import com.utp.model.entity.ProductEntity;
import com.utp.util.SecretVault;
import com.utp.util.enums.DigitalProfileStatus;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.logging.Level;
import java.util.logging.Logger;

public class InventoryDAO {
    private static final Logger LOGGER = Logger.getLogger(InventoryDAO.class.getName());
    /** Consulta solo la existencia de ciphertext; jamás devuelve ni registra credenciales. */
    public boolean hasEncryptedCredentials() {
        String sql = "SELECT EXISTS (SELECT 1 FROM cuenta_digital WHERE contrasena_cifrada LIKE 'enc:v1:%') "
                + "OR EXISTS (SELECT 1 FROM perfil_digital WHERE contrasena_perfil_cifrada LIKE 'enc:v1:%')";
        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            boolean found = rs.next() && rs.getBoolean(1);
            try (PreparedStatement table = conn.prepareStatement("SELECT to_regclass('public.inventario_unidad_digital') IS NOT NULL");
                 ResultSet tableResult = table.executeQuery()) {
                if (tableResult.next() && tableResult.getBoolean(1)) {
                    try (PreparedStatement codes = conn.prepareStatement(
                            "SELECT EXISTS (SELECT 1 FROM inventario_unidad_digital WHERE credencial_cifrada LIKE 'enc:v1:%')");
                         ResultSet codeResult = codes.executeQuery()) {
                        found |= codeResult.next() && codeResult.getBoolean(1);
                    }
                }
            }
            return found;
        } catch (SQLException | IllegalStateException e) {
            // Una falla de conexión/esquema no debe interpretarse como ausencia de datos cifrados.
            throw new IllegalStateException("No se pudo comprobar si ya existen credenciales cifradas", e);
        }
    }

    public boolean registerDigitalAccount(DigitalAccountEntity account, List<DigitalProfileEntity> profiles) {
        if (account == null || account.getIdProduct() < 1 || account.getAccountEmail() == null
                || account.getAccountEmail().isBlank() || account.getPaswordHash() == null
                || account.getPaswordHash().isBlank() || account.getStatus() == null
                || profiles == null || profiles.isEmpty() || profiles.size() > 10
                || account.getProfileCapacity() != profiles.size()) return false;
        Set<String> profileNames = new HashSet<>();
        for (DigitalProfileEntity profile : profiles) {
            if (profile == null || profile.getProfileName() == null || profile.getProfileName().isBlank()
                    || profile.getProfileName().trim().length() > 80 || profile.getDigitalProfileStatus() == null
                    || !profileNames.add(profile.getProfileName().trim().toLowerCase(Locale.ROOT))) return false;
        }
        boolean exito = false;
        String sqlProductType = "SELECT tp.codigo,p.estado FROM producto p "
                + "JOIN tipo_producto tp ON tp.id_tipo_producto=p.id_tipo_producto "
                + "WHERE p.id_producto=? AND NOT EXISTS "
                + "(SELECT 1 FROM producto_alias_catalogo_v3 a WHERE a.id_producto_alias=p.id_producto) FOR UPDATE OF p";
        String sqlCuenta = "INSERT INTO cuenta_digital (id_producto, correo_cuenta, contrasena_cifrada, capacidad_perfiles, estado, creado_por) VALUES (?, ?, ?, ?, ?, ?) RETURNING id_cuenta";
        String sqlPerfil = "INSERT INTO perfil_digital (id_cuenta, nombre_perfil, contrasena_perfil_cifrada, estado) VALUES (?, ?, ?, ?)";

        String sqlCheckInv = "SELECT COUNT(*) FROM inventario WHERE id_producto = ?";
        String sqlInsertInv = "INSERT INTO inventario (id_producto, cantidad_disponible, cantidad_reservada, stock_minimo) VALUES (?, ?, 0, 0)";
        String sqlUpdateInv = "UPDATE inventario SET cantidad_disponible = cantidad_disponible + ? WHERE id_producto = ?";

        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion()) {
            conn.setAutoCommit(false);

            try (PreparedStatement check = conn.prepareStatement(sqlProductType)) {
                check.setInt(1, account.getIdProduct());
                try (ResultSet rs = check.executeQuery()) {
                    if (!rs.next() || !"CUENTA_PERFIL".equals(rs.getString("codigo"))
                            || "borrado".equals(rs.getString("estado"))) {
                        conn.rollback();
                        return false;
                    }
                }
            }

            try (PreparedStatement psCuenta = conn.prepareStatement(sqlCuenta)) {
                psCuenta.setInt(1, account.getIdProduct());
                psCuenta.setString(2, account.getAccountEmail());
                psCuenta.setString(3, SecretVault.encrypt(account.getPaswordHash()));
                psCuenta.setInt(4, account.getProfileCapacity());
                psCuenta.setString(5, account.getStatus().name());
                psCuenta.setInt(6, account.getCreatedBy());

                try (ResultSet rs = psCuenta.executeQuery()) {
                    if (rs.next()) {
                        int idCuentaGenerado = rs.getInt(1);

                        // 1. Insertar Perfiles
                        try (PreparedStatement psPerfil = conn.prepareStatement(sqlPerfil)) {
                            for (DigitalProfileEntity profile : profiles) {
                                psPerfil.setInt(1, idCuentaGenerado);
                                psPerfil.setString(2, profile.getProfileName());
                                psPerfil.setString(3, SecretVault.encrypt(profile.getEncryptedPasswordProfile()));
                                psPerfil.setString(4, profile.getDigitalProfileStatus().name());
                                psPerfil.addBatch();
                            }
                            psPerfil.executeBatch();
                        }

                        // 2. Lógica Inteligente de Inventario (Se repara solo)
                        boolean existeInventario = false;
                        try (PreparedStatement psCheck = conn.prepareStatement(sqlCheckInv)) {
                            psCheck.setInt(1, account.getIdProduct());
                            try (ResultSet rsCheck = psCheck.executeQuery()) {
                                if (rsCheck.next() && rsCheck.getInt(1) > 0) {
                                    existeInventario = true;
                                }
                            }
                        }

                        int unidadesDisponibles = "disponible".equals(account.getStatus().name())
                                ? (int) profiles.stream().filter(p -> p.getDigitalProfileStatus() == DigitalProfileStatus.disponible).count()
                                : 0;
                        if (existeInventario) {
                            // Si ya existe, sumamos el stock
                            try (PreparedStatement psUpdate = conn.prepareStatement(sqlUpdateInv)) {
                                // =================================================
                                // RN10 - STOCK = PERFILES CREADOS
                                // Suma al inventario el numero de perfiles nuevos.
                                // PARA DECIR: "Cada perfil agrega disponibilidad".
                                // =================================================
                                psUpdate.setInt(1, unidadesDisponibles);
                                psUpdate.setInt(2, account.getIdProduct());
                                psUpdate.executeUpdate();
                            }
                        } else {
                            // Si NO existe (productos viejos), lo creamos desde cero con el nuevo stock
                            try (PreparedStatement psInsert = conn.prepareStatement(sqlInsertInv)) {
                                psInsert.setInt(1, account.getIdProduct());
                                // RN10 - Si no existia registro, stock inicial
                                // equivale al numero de perfiles registrados.
                                psInsert.setInt(2, unidadesDisponibles); // Una unidad por perfil disponible
                                psInsert.executeUpdate();
                            }
                        }
                        if (unidadesDisponibles > 0) {
                            registerMovement(conn, account.getIdProduct(), "entrada", unidadesDisponibles,
                                    "Alta de cuenta con perfiles disponibles", account.getCreatedBy());
                        }
                    }
                }
                conn.commit();
                exito = true;
            } catch (SQLException e) {
                conn.rollback();
                LOGGER.log(Level.SEVERE, "No se pudo guardar una cuenta digital. SQLState={0}, producto={1}",
                        new Object[]{e.getSQLState(), account.getIdProduct()});
            }
        } catch (SQLException e) {
            LOGGER.log(Level.SEVERE, "No se pudo abrir la transacción de cuenta digital. SQLState={0}", e.getSQLState());
        }
        return exito;
    }


    /** Resumen agregado del inventario por clase; devuelve cantidades y nunca credenciales. */
    public Map<String, Map<String, Long>> loadInventorySummary() {
        Map<String, Map<String, Long>> summary = new LinkedHashMap<>();
        String sql = """
                WITH profile_stats AS (
                    SELECT
                        COUNT(*) FILTER (WHERE pf.estado='disponible') AS available,
                        COUNT(*) FILTER (WHERE pf.estado='reservado') AS reserved,
                        COUNT(*) FILTER (WHERE pf.estado='asignado' AND NOT EXISTS (
                            SELECT 1 FROM asignacion_producto ap
                            JOIN detalle_venta dv ON dv.id_detalle=ap.id_detalle
                            JOIN venta v ON v.id_venta=dv.id_venta
                            WHERE ap.id_perfil=pf.id_perfil AND v.estado='entregada'
                        )) AS assigned,
                        COUNT(*) FILTER (WHERE pf.estado='asignado' AND EXISTS (
                            SELECT 1 FROM asignacion_producto ap
                            JOIN detalle_venta dv ON dv.id_detalle=ap.id_detalle
                            JOIN venta v ON v.id_venta=dv.id_venta
                            WHERE ap.id_perfil=pf.id_perfil AND v.estado='entregada'
                        )) AS delivered,
                        COUNT(*) FILTER (WHERE pf.estado='bloqueado') AS inactive
                    FROM perfil_digital pf
                    JOIN cuenta_digital c ON c.id_cuenta=pf.id_cuenta
                    JOIN producto p ON p.id_producto=c.id_producto
                    JOIN tipo_producto t ON t.id_tipo_producto=p.id_tipo_producto
                    WHERE t.codigo='CUENTA_PERFIL'
                ),
                digital_stats AS (
                    SELECT
                        COUNT(*) FILTER (WHERE u.estado='disponible') AS available,
                        COUNT(*) FILTER (WHERE u.estado='reservada') AS reserved,
                        COUNT(*) FILTER (WHERE u.estado='asignada' AND NOT EXISTS (
                            SELECT 1 FROM entrega_unidad_digital e
                            WHERE e.id_unidad=u.id_unidad AND e.estado='entregada'
                        )) AS assigned,
                        COUNT(*) FILTER (WHERE u.estado='asignada' AND EXISTS (
                            SELECT 1 FROM entrega_unidad_digital e
                            WHERE e.id_unidad=u.id_unidad AND e.estado='entregada'
                        )) AS delivered,
                        COUNT(*) FILTER (WHERE u.estado='bloqueada') AS inactive
                    FROM inventario_unidad_digital u
                    JOIN producto p ON p.id_producto=u.id_producto
                    JOIN tipo_producto t ON t.id_tipo_producto=p.id_tipo_producto
                ),
                recharge_stats AS (
                    SELECT COALESCE(SUM(i.cantidad_disponible),0) AS available,
                           COALESCE(SUM(i.cantidad_reservada),0) AS reserved
                    FROM inventario i
                    JOIN producto p ON p.id_producto=i.id_producto
                    JOIN tipo_producto t ON t.id_tipo_producto=p.id_tipo_producto
                    WHERE t.codigo='RECARGA'
                ),
                recharge_delivered AS (
                    SELECT COALESCE(SUM(dv.cantidad),0) AS delivered
                    FROM detalle_venta dv
                    JOIN venta v ON v.id_venta=dv.id_venta
                    JOIN producto p ON p.id_producto=dv.id_producto
                    JOIN tipo_producto t ON t.id_tipo_producto=p.id_tipo_producto
                    WHERE t.codigo='RECARGA' AND v.estado='entregada'
                )
                SELECT 'profiles' AS inventory_type, available, reserved, assigned, delivered, inactive FROM profile_stats
                UNION ALL
                SELECT 'digital', available, reserved, assigned, delivered, inactive FROM digital_stats
                UNION ALL
                SELECT 'recharge', rs.available, rs.reserved, 0, rd.delivered, 0
                FROM recharge_stats rs CROSS JOIN recharge_delivered rd
                """;
        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                Map<String, Long> counts = new LinkedHashMap<>();
                counts.put("available", rs.getLong("available"));
                counts.put("reserved", rs.getLong("reserved"));
                counts.put("assigned", rs.getLong("assigned"));
                counts.put("delivered", rs.getLong("delivered"));
                counts.put("inactive", rs.getLong("inactive"));
                summary.put(rs.getString("inventory_type"), counts);
            }
        } catch (SQLException e) {
            LOGGER.log(Level.SEVERE, "No se pudo cargar el resumen del inventario. SQLState={0}", e.getSQLState());
            throw new IllegalStateException("No se pudo cargar el resumen del inventario.", e);
        }
        return summary;
    }

    /** Stock de productos gaming; solo metadatos comerciales y cantidades, sin secretos. */
    public List<Map<String, Object>> listTopUpInventory() {
        List<Map<String, Object>> rows = new ArrayList<>();
        String sql = """
                SELECT p.id_producto, p.nombre AS nombre_producto, p.imagen_url,
                       COALESCE(i.cantidad_disponible,0) AS disponible,
                       COALESCE(i.cantidad_reservada,0) AS reservado,
                       CASE WHEN p.estado='pausado' THEN 'pausado'
                            WHEN COALESCE(i.cantidad_disponible,0)=0 THEN 'agotado'
                            ELSE p.estado END AS estado_inventario
                FROM producto p
                JOIN tipo_producto t ON t.id_tipo_producto=p.id_tipo_producto
                LEFT JOIN inventario i ON i.id_producto=p.id_producto
                WHERE t.codigo='RECARGA'
                ORDER BY p.nombre, p.id_producto
                """;
        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("idProducto", rs.getInt("id_producto"));
                row.put("nombreProducto", rs.getString("nombre_producto"));
                row.put("imagenUrl", rs.getString("imagen_url"));
                row.put("disponible", rs.getInt("disponible"));
                row.put("reservado", rs.getInt("reservado"));
                row.put("estado", rs.getString("estado_inventario"));
                rows.add(row);
            }
        } catch (SQLException e) {
            LOGGER.log(Level.SEVERE, "No se pudo cargar el inventario gaming. SQLState={0}", e.getSQLState());
        }
        return rows;
    }

    public List<Map<String, Object>> listInventoryAccounts() {
        List<Map<String, Object>> lista = new ArrayList<>();
        String sql = "SELECT c.id_cuenta, p.nombre AS nombre_producto, p.imagen_url, c.correo_cuenta, " +
                "c.capacidad_perfiles, c.estado, " +
                "(SELECT COUNT(*) FROM perfil_digital pf WHERE pf.id_cuenta=c.id_cuenta AND pf.estado='disponible') AS perfiles_disponibles " +
                "FROM cuenta_digital c " +
                "INNER JOIN producto p ON c.id_producto = p.id_producto " +
                "ORDER BY c.id_cuenta DESC";

        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                Map<String, Object> cuenta = new LinkedHashMap<>();
                cuenta.put("idCuenta", rs.getInt("id_cuenta"));
                cuenta.put("nombreProducto", rs.getString("nombre_producto"));
                cuenta.put("imagenUrl", rs.getString("imagen_url"));
                cuenta.put("perfilesDisponibles", rs.getInt("perfiles_disponibles"));
                cuenta.put("correoCuenta", rs.getString("correo_cuenta"));
                cuenta.put("capacidadPerfiles", rs.getInt("capacidad_perfiles"));
                cuenta.put("estado", rs.getString("estado"));
                lista.add(cuenta);
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return lista;
    }

    /** Lista solo metadatos de unidades digitales; nunca expone el secreto cifrado. */
    public List<Map<String, Object>> listDigitalUnits() {
        List<Map<String, Object>> units = new ArrayList<>();
        String sql = "SELECT u.id_unidad, p.nombre AS nombre_producto, p.imagen_url, u.clase, u.estado, u.creado_en "
                + "FROM inventario_unidad_digital u JOIN producto p ON p.id_producto=u.id_producto "
                + "ORDER BY u.id_unidad DESC";
        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                Map<String, Object> unit = new LinkedHashMap<>();
                unit.put("idUnidad", rs.getLong("id_unidad"));
                unit.put("nombreProducto", rs.getString("nombre_producto"));
                unit.put("imagenUrl", rs.getString("imagen_url"));
                unit.put("clase", rs.getString("clase"));
                unit.put("estado", rs.getString("estado"));
                unit.put("creadoEn", rs.getTimestamp("creado_en"));
                units.add(unit);
            }
        } catch (SQLException e) {
            LOGGER.log(Level.SEVERE, "No se pudo cargar la lista de unidades digitales. SQLState={0}", e.getSQLState());
        }
        return units;
    }

    public boolean updateDigitalAccount(DigitalAccountEntity account) {
        String sqlAccount = "SELECT c.id_producto,c.estado,COALESCE(i.cantidad_reservada,0) reservas "
                + "FROM cuenta_digital c JOIN inventario i ON i.id_producto=c.id_producto "
                + "WHERE c.id_cuenta=? FOR UPDATE OF c,i";
        String sqlProfiles = "SELECT COUNT(*) FROM perfil_digital WHERE id_cuenta = ? AND estado = 'disponible'";
        int productId = 0;
        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion()) {
            conn.setAutoCommit(false);
            try {
                String oldStatus;
                int reservations;
                try (PreparedStatement ps = conn.prepareStatement(sqlAccount)) {
                    ps.setInt(1, account.getIdDigitalAcount());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) { conn.rollback(); return false; }
                        productId = rs.getInt("id_producto");
                        oldStatus = rs.getString("estado");
                        reservations = rs.getInt("reservas");
                    }
                }
                if ("disponible".equals(oldStatus) && !"disponible".equals(account.getStatus().name())
                        && reservations > 0) {
                    conn.rollback();
                    return false;
                }
                int availableProfiles;
                try (PreparedStatement ps = conn.prepareStatement(sqlProfiles)) {
                    ps.setInt(1, account.getIdDigitalAcount());
                    try (ResultSet rs = ps.executeQuery()) { rs.next(); availableProfiles = rs.getInt(1); }
                }
                StringBuilder sql = new StringBuilder("UPDATE cuenta_digital SET correo_cuenta = ?, estado = ?");
                boolean changePassword = account.getPaswordHash() != null && !account.getPaswordHash().isBlank();
                if (changePassword) sql.append(", contrasena_cifrada = ?");
                sql.append(" WHERE id_cuenta = ?");
                try (PreparedStatement ps = conn.prepareStatement(sql.toString())) {
                    ps.setString(1, account.getAccountEmail());
                    ps.setString(2, account.getStatus().name());
                    int ix = 3;
                    if (changePassword) ps.setString(ix++, SecretVault.encrypt(account.getPaswordHash()));
                    ps.setInt(ix, account.getIdDigitalAcount());
                    if (ps.executeUpdate() != 1) throw new SQLException("No se actualizó la cuenta");
                }
                int oldContribution = "disponible".equals(oldStatus) ? availableProfiles : 0;
                int newContribution = "disponible".equals(account.getStatus().name()) ? availableProfiles : 0;
                int delta = newContribution - oldContribution;
                if (delta != 0) {
                    String updateStock = delta > 0
                            ? "UPDATE inventario SET cantidad_disponible=cantidad_disponible+? WHERE id_producto=?"
                            : "UPDATE inventario SET cantidad_disponible=cantidad_disponible-? WHERE id_producto=? AND cantidad_disponible>=?";
                    try (PreparedStatement ps = conn.prepareStatement(updateStock)) {
                        ps.setInt(1, Math.abs(delta)); ps.setInt(2, productId);
                        if (delta < 0) ps.setInt(3, Math.abs(delta));
                        if (ps.executeUpdate() != 1) throw new SQLException("Stock inconsistente al cambiar estado de cuenta");
                    }
                    registerMovement(conn, productId, delta > 0 ? "entrada" : "salida", Math.abs(delta),
                            "Cambio de disponibilidad de cuenta digital", account.getCreatedBy());
                }
                conn.commit();
                return true;
            } catch (SQLException | RuntimeException e) {
                conn.rollback();
                String state = e instanceof SQLException sqlException ? sqlException.getSQLState() : "runtime";
                LOGGER.log(Level.SEVERE, "No se pudo cambiar la disponibilidad de una cuenta digital. SQLState={0}, producto={1}",
                        new Object[]{state, productId});
                return false;
            }
        } catch (SQLException | IllegalStateException e) {
            String state = e instanceof SQLException sqlException ? sqlException.getSQLState() : "runtime";
            LOGGER.log(Level.SEVERE, "No se pudo abrir la cuenta digital para cambiar su disponibilidad. SQLState={0}, producto={1}",
                    new Object[]{state, productId});
            return false;
        }
    }

    /** Ajusta unidades comerciales y registra quién/cuándo/por qué, en la misma transacción. */
    public boolean adjustStock(int productId, String direction, int quantity, String reason, int responsibleId) {
        if (productId < 1 || quantity < 1 || quantity > 1_000_000 || responsibleId < 1
                || reason == null || reason.isBlank() || reason.trim().length() > 500
                || !("entrada".equals(direction) || "salida".equals(direction))) return false;
        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion()) {
            conn.setAutoCommit(false);
            try {
                int available;
                int reserved;
                String productType;
                try (PreparedStatement lock = conn.prepareStatement(
                        "SELECT i.cantidad_disponible,COALESCE(i.cantidad_reservada,0),tp.codigo FROM inventario i JOIN producto p ON p.id_producto=i.id_producto "
                                + "JOIN tipo_producto tp ON tp.id_tipo_producto=p.id_tipo_producto "
                                + "WHERE i.id_producto=? AND p.estado <> 'borrado' AND NOT EXISTS "
                                + "(SELECT 1 FROM producto_alias_catalogo_v3 a WHERE a.id_producto_alias=p.id_producto) FOR UPDATE OF i")) {
                    lock.setInt(1, productId);
                    try (ResultSet rs = lock.executeQuery()) {
                        if (!rs.next()) { conn.rollback(); return false; }
                        available = rs.getInt(1);
                        reserved = rs.getInt(2);
                        productType = rs.getString(3);
                    }
                }
                boolean manualTopup = "RECARGA".equalsIgnoreCase(productType);
                if ("entrada".equals(direction)) {
                    // Las unidades digitales se agregan con sus datos reales desde Inventario.
                    if (!manualTopup || (long) available + quantity > 1_000_000L) { conn.rollback(); return false; }
                    try (PreparedStatement ps = conn.prepareStatement(
                            "UPDATE inventario SET cantidad_disponible=cantidad_disponible+? WHERE id_producto=?")) {
                        ps.setInt(1, quantity); ps.setInt(2, productId);
                        if (ps.executeUpdate() != 1) throw new SQLException("No se aplicó el ingreso de stock");
                    }
                } else {
                    if (quantity > available) { conn.rollback(); return false; }
                    if (!manualTopup && "CUENTA_PERFIL".equalsIgnoreCase(productType)) {
                        List<Integer> profiles = new ArrayList<>();
                        try (PreparedStatement ps = conn.prepareStatement(
                                "SELECT d.id_perfil FROM perfil_digital d JOIN cuenta_digital c ON c.id_cuenta=d.id_cuenta "
                                        + "WHERE c.id_producto=? AND c.estado='disponible' AND d.estado='disponible' "
                                        + "ORDER BY d.id_perfil LIMIT ? FOR UPDATE OF d SKIP LOCKED")) {
                            ps.setInt(1, productId); ps.setInt(2, quantity);
                            try (ResultSet rs = ps.executeQuery()) { while (rs.next()) profiles.add(rs.getInt(1)); }
                        }
                        if (profiles.size() < reserved + quantity) { conn.rollback(); return false; }
                        try (PreparedStatement ps = conn.prepareStatement(
                                "UPDATE perfil_digital SET estado='bloqueado' WHERE id_perfil=? AND estado='disponible'")) {
                            for (int id : profiles) { ps.setInt(1, id); if (ps.executeUpdate() != 1) throw new SQLException("El perfil dejó de estar disponible"); }
                        }
                    } else if (!manualTopup && List.of("CUENTA_COMPLETA", "SUSCRIPCION", "LICENCIA_DIGITAL", "TARJETA_DIGITAL")
                            .contains(productType.toUpperCase(Locale.ROOT))) {
                        String blockUnits = "WITH unidades AS (SELECT id_unidad FROM inventario_unidad_digital "
                                + "WHERE id_producto=? AND estado='disponible' ORDER BY id_unidad "
                                + "LIMIT ? FOR UPDATE SKIP LOCKED) UPDATE inventario_unidad_digital u "
                                + "SET estado='bloqueada' FROM unidades WHERE u.id_unidad=unidades.id_unidad";
                        try (PreparedStatement ps = conn.prepareStatement(blockUnits)) {
                            ps.setInt(1, productId); ps.setInt(2, quantity);
                            if (ps.executeUpdate() != quantity) { conn.rollback(); return false; }
                        }
                    } else if (!manualTopup) { conn.rollback(); return false; }
                    try (PreparedStatement ps = conn.prepareStatement(
                            "UPDATE inventario SET cantidad_disponible=cantidad_disponible-? "
                                    + "WHERE id_producto=? AND cantidad_disponible>=?")) {
                        ps.setInt(1, quantity); ps.setInt(2, productId); ps.setInt(3, quantity);
                        if (ps.executeUpdate() != 1) throw new SQLException("No se aplicó la salida de stock");
                    }
                }
                registerMovement(conn, productId, direction, quantity, reason.trim(), responsibleId);
                conn.commit();
                return true;
            } catch (SQLException | RuntimeException e) {
                conn.rollback();
                String state = e instanceof SQLException sqlException ? sqlException.getSQLState() : "runtime";
                LOGGER.log(Level.SEVERE, "No se pudo ajustar el stock. SQLState={0}, producto={1}",
                        new Object[]{state, productId});
                return false;
            }
        } catch (SQLException | IllegalStateException e) {
            String state = e instanceof SQLException sqlException ? sqlException.getSQLState() : "runtime";
            LOGGER.log(Level.SEVERE, "No se pudo abrir el inventario para ajustar stock. SQLState={0}, producto={1}",
                    new Object[]{state, productId});
            return false;
        }
    }

    private static void registerMovement(Connection conn, int productId, String type, int quantity,
                                         String reason, int responsibleId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO inventario_movimiento(id_producto,tipo,cantidad,motivo,id_responsable) VALUES(?,?,?,?,?)")) {
            ps.setInt(1, productId); ps.setString(2, type); ps.setInt(3, quantity);
            ps.setString(4, reason); ps.setInt(5, responsibleId); ps.executeUpdate();
        }
    }

    /** Agrega una unidad digital exclusiva; se cifra antes de persistir y evita reingresar códigos. */
    public boolean registerDigitalUnit(int productId, String unitClass, String credential, int responsibleId) {
        if (productId < 1 || responsibleId < 1 || unitClass == null || credential == null || credential.isBlank()
                || credential.length() > 1000 || !List.of("cuenta_completa", "licencia", "tarjeta").contains(unitClass)) return false;
        String encrypted = SecretVault.encrypt(credential.trim());
        String fingerprint = fingerprint(credential.trim());
        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion()) {
            conn.setAutoCommit(false);
            try {
                String type;
                boolean demoUnit;
                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT tp.codigo,p.es_demo FROM producto p JOIN tipo_producto tp ON tp.id_tipo_producto=p.id_tipo_producto "
                                + "WHERE p.id_producto=? AND p.estado <> 'borrado' "
                                + "AND NOT EXISTS (SELECT 1 FROM producto_alias_catalogo_v3 a WHERE a.id_producto_alias=p.id_producto) "
                                + "FOR UPDATE OF p")) {
                    ps.setInt(1, productId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) { conn.rollback(); return false; }
                        type = rs.getString(1);
                        demoUnit = rs.getBoolean(2);
                    }
                }
                String expected = switch (unitClass) {
                    case "cuenta_completa" -> "CUENTA_COMPLETA";
                    case "licencia" -> "LICENCIA_DIGITAL";
                    case "tarjeta" -> "TARJETA_DIGITAL";
                    default -> "";
                };
                boolean accountTypeMatches = "cuenta_completa".equals(unitClass)
                        && ("CUENTA_COMPLETA".equals(type) || "SUSCRIPCION".equals(type));
                if (!(accountTypeMatches || expected.equals(type))) { conn.rollback(); return false; }
                try (PreparedStatement stock = conn.prepareStatement(
                        "SELECT cantidad_disponible FROM inventario WHERE id_producto=? FOR UPDATE")) {
                    stock.setInt(1, productId);
                    try (ResultSet rs = stock.executeQuery()) {
                        if (!rs.next() || rs.getInt(1) >= 1_000_000) { conn.rollback(); return false; }
                    }
                }
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO inventario_unidad_digital(id_producto,clase,credencial_cifrada,huella_unica,creado_por,es_demo) "
                                + "VALUES(?,?,?,?,?,?)")) {
                    ps.setInt(1, productId); ps.setString(2, unitClass); ps.setString(3, encrypted);
                    ps.setString(4, fingerprint); ps.setInt(5, responsibleId); ps.setBoolean(6, demoUnit); ps.executeUpdate();
                }
                try (PreparedStatement ps = conn.prepareStatement(
                        "UPDATE inventario SET cantidad_disponible=cantidad_disponible+1 WHERE id_producto=?")) {
                    ps.setInt(1, productId);
                    if (ps.executeUpdate() != 1) throw new SQLException("No existe la fila de inventario");
                }
                registerMovement(conn, productId, "entrada", 1, "Alta de unidad digital", responsibleId);
                conn.commit();
                return true;
            } catch (SQLException | RuntimeException e) {
                conn.rollback();
                if (e instanceof SQLException sqlException) {
                    Level level = "23505".equals(sqlException.getSQLState()) ? Level.INFO : Level.SEVERE;
                    LOGGER.log(level, "No se registró la unidad digital. SQLState={0}, producto={1}",
                            new Object[]{sqlException.getSQLState(), productId});
                } else {
                    LOGGER.log(Level.SEVERE, "No se registró la unidad digital por un error de persistencia o cifrado. producto={0}", productId);
                }
                return false;
            }
        } catch (SQLException | IllegalStateException e) {
            String state = e instanceof SQLException sqlException ? sqlException.getSQLState() : "runtime";
            LOGGER.log(Level.SEVERE, "No se pudo abrir el inventario para registrar una unidad digital. SQLState={0}", state);
            return false;
        }
    }

    private static String fingerprint(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }

    public List<Map<String, Object>> listStockMovements(int productId, int limit) {
        List<Map<String, Object>> rows = new ArrayList<>();
        if (productId < 1) return rows;
        int safeLimit = Math.max(1, Math.min(limit, 100));
        String sql = "SELECT m.tipo,m.cantidad,m.motivo,m.fecha,u.nombres||' '||u.apellidos responsable "
                + "FROM inventario_movimiento m JOIN usuario u ON u.id_usuario=m.id_responsable "
                + "WHERE m.id_producto=? ORDER BY m.fecha DESC,m.id_movimiento DESC LIMIT ?";
        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, productId); ps.setInt(2, safeLimit);
            try (ResultSet rs = ps.executeQuery()) { while (rs.next()) {
                Map<String,Object> row = new LinkedHashMap<>();
                row.put("tipo",rs.getString("tipo")); row.put("cantidad",rs.getInt("cantidad"));
                row.put("motivo",rs.getString("motivo")); row.put("fecha",rs.getTimestamp("fecha"));
                row.put("responsable",rs.getString("responsable")); rows.add(row);
            }}
        } catch (SQLException e) { e.printStackTrace(); }
        return rows;
    }

    public boolean deleteDigitalAccount(int idCuenta, int responsibleId) {
        boolean exito = false;
        String sqlSelectProducto = "SELECT c.id_producto,c.estado,COALESCE(i.cantidad_reservada,0) reservas "
                + "FROM cuenta_digital c JOIN inventario i ON i.id_producto=c.id_producto "
                + "WHERE c.id_cuenta=? FOR UPDATE OF c,i";
        String sqlCountPerfiles = "SELECT COUNT(*) FROM perfil_digital WHERE id_cuenta = ? AND estado = 'disponible'";
        String sqlDeletePerfiles = "DELETE FROM perfil_digital WHERE id_cuenta = ? AND estado = 'disponible'";
        String sqlRestarInv = "UPDATE inventario SET cantidad_disponible = cantidad_disponible - ? WHERE id_producto = ? AND cantidad_disponible >= ?";
        String sqlHasHistory = "SELECT EXISTS (SELECT 1 FROM perfil_digital p JOIN asignacion_producto a ON a.id_perfil=p.id_perfil WHERE p.id_cuenta=?) "
                + "OR EXISTS (SELECT 1 FROM perfil_digital WHERE id_cuenta=? AND estado<>'disponible')";
        String sqlDeleteCuenta = "DELETE FROM cuenta_digital WHERE id_cuenta = ?";
        String sqlSuspendCuenta = "UPDATE cuenta_digital SET estado = 'suspendida' WHERE id_cuenta = ?";

        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion()) {
            conn.setAutoCommit(false);
            try {
                int idProducto = 0;
                boolean accountAvailable = false;
                int reservedUnits = 0;
                try (PreparedStatement psSel = conn.prepareStatement(sqlSelectProducto)) {
                    psSel.setInt(1, idCuenta);
                    try (ResultSet rs = psSel.executeQuery()) {
                        if (rs.next()) {
                            idProducto = rs.getInt("id_producto");
                            accountAvailable = "disponible".equals(rs.getString("estado"));
                            reservedUnits = rs.getInt("reservas");
                        }
                        else { conn.rollback(); return false; }
                    }
                }
                // Las reservas de perfiles son agregadas por producto; sin una
                // reserva por perfil no se puede identificar una cuenta segura de borrar.
                if (reservedUnits > 0) { conn.rollback(); return false; }

                int perfilesBorrados = 0;
                try (PreparedStatement psCount = conn.prepareStatement(sqlCountPerfiles)) {
                    psCount.setInt(1, idCuenta);
                    try (ResultSet rs = psCount.executeQuery()) {
                        if (rs.next()) perfilesBorrados = rs.getInt(1);
                    }
                }
                boolean hasHistory;
                try (PreparedStatement psHistory = conn.prepareStatement(sqlHasHistory)) {
                    psHistory.setInt(1, idCuenta); psHistory.setInt(2, idCuenta);
                    try (ResultSet rs = psHistory.executeQuery()) { rs.next(); hasHistory = rs.getBoolean(1); }
                }

                int unitsRemoved = accountAvailable ? perfilesBorrados : 0;
                if (perfilesBorrados > 0) {
                    try (PreparedStatement psDelPerf = conn.prepareStatement(sqlDeletePerfiles)) {
                        psDelPerf.setInt(1, idCuenta);
                        psDelPerf.executeUpdate();
                    }
                    if (unitsRemoved > 0) {
                        try (PreparedStatement psRestarInv = conn.prepareStatement(sqlRestarInv)) {
                            psRestarInv.setInt(1, unitsRemoved);
                            psRestarInv.setInt(2, idProducto);
                            psRestarInv.setInt(3, unitsRemoved);
                            if (psRestarInv.executeUpdate() != 1) throw new SQLException("Stock no coincide con las unidades eliminadas");
                        }
                        registerMovement(conn, idProducto, "salida", unitsRemoved,
                                "Retiro de cuenta digital", responsibleId);
                    }
                }

                if (hasHistory) {
                    try (PreparedStatement psSusp = conn.prepareStatement(sqlSuspendCuenta)) {
                        psSusp.setInt(1, idCuenta);
                        if (psSusp.executeUpdate() != 1) throw new SQLException("No se pudo suspender la cuenta con historial");
                    }
                } else {
                    try (PreparedStatement psDelCuenta = conn.prepareStatement(sqlDeleteCuenta)) {
                        psDelCuenta.setInt(1, idCuenta);
                        if (psDelCuenta.executeUpdate() != 1) throw new SQLException("No se pudo eliminar la cuenta");
                    }
                }

                conn.commit();
                exito = true;
            } catch (SQLException e) {
                conn.rollback();
                e.printStackTrace();
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return exito;
    }

    public boolean createProduct(ProductEntity producto) {
        if (producto == null || producto.getProductStatus() == null
                || !(producto.getProductStatus() == com.utp.util.enums.ProductStatus.borrador
                    || producto.getProductStatus() == com.utp.util.enums.ProductStatus.publicado
                    || producto.getProductStatus() == com.utp.util.enums.ProductStatus.pausado)
                || !Double.isFinite(producto.getPrice()) || producto.getPrice() < 0
                || producto.getMinimumQuantity() < 1
                || (producto.getMacximumQuantity() != null
                    && producto.getMacximumQuantity() < producto.getMinimumQuantity())
                || (producto.getProductStatus() == com.utp.util.enums.ProductStatus.publicado
                && (producto.getPrice() <= 0 || (!producto.isDemoOnly() && !producto.isSaleVerified())))) return false;
        boolean exito = false;

        // 1. Insertar el producto y obtener el ID generado
        String sqlProducto = "INSERT INTO producto (sku, id_categoria, id_tipo_producto, nombre, descripcion, notas_admin, imagen_url, precio, estado, creado_por, " +
                "division, duracion, requisitos_compra, es_demo, venta_verificada, precio_referencial, destacado, permite_compra_multiple, cantidad_minima, cantidad_maxima) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id_producto";

        // 2. Insertar el inventario inicial en 0 para ese nuevo ID
        String sqlInventario = "INSERT INTO inventario (id_producto, cantidad_disponible, cantidad_reservada, stock_minimo, es_demo) " +
                "VALUES (?, ?, 0, 0, ?)";

        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion()) {
            // Iniciar transacción
            conn.setAutoCommit(false);

            try (PreparedStatement psProd = conn.prepareStatement(sqlProducto)) {
                psProd.setString(1, "DH-ADM-" + java.util.UUID.randomUUID().toString().substring(0, 8).toUpperCase());
                psProd.setInt(2, producto.getIdCategory());
                psProd.setInt(3, producto.getIdProductType());
                psProd.setString(4, producto.getName());
                psProd.setString(5, producto.getDescription());
                psProd.setString(6, producto.getAdminNotes());
                psProd.setString(7, producto.getUrlImage());
                psProd.setDouble(8, producto.getPrice());
                psProd.setString(9, producto.getProductStatus().name());
                psProd.setInt(10, producto.getCreatedBy());
                psProd.setString(11, producto.getDivision());
                psProd.setString(12, producto.getDuration());
                psProd.setString(13, producto.getPurchaseRequirements());
                psProd.setBoolean(14, producto.isDemoOnly());
                psProd.setBoolean(15, producto.isSaleVerified());
                psProd.setBoolean(16, producto.isReferencePrice());
                psProd.setBoolean(17, producto.isFeatured());
                psProd.setBoolean(18, producto.isAllowsMiltiplePurchases());
                psProd.setInt(19, producto.getMinimumQuantity());
                if (producto.getMacximumQuantity() == null) psProd.setNull(20, java.sql.Types.INTEGER);
                else psProd.setInt(20, producto.getMacximumQuantity());

                try (ResultSet rs = psProd.executeQuery()) {
                    if (rs.next()) {
                        int idProductoGenerado = rs.getInt(1);

                        // Crear el registro de inventario en 0
                        try (PreparedStatement psInv = conn.prepareStatement(sqlInventario)) {
                            psInv.setInt(1, idProductoGenerado);
                            psInv.setInt(2, 0); // unidades iniciales deben registrarse con motivo y responsable
                            psInv.setBoolean(3, producto.isDemoOnly());
                            psInv.executeUpdate();
                        }
                    }
                }

                conn.commit();
                exito = true;

            } catch (SQLException e) {
                // Si falla algo, deshacer los cambios
                conn.rollback();
                e.printStackTrace();
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }

        return exito;
    }

    public List<CredentialDeliveredDTO> getCredentialsByClient(int idClient) {
        List<CredentialDeliveredDTO> lista = new ArrayList<>();
        String sql = "SELECT v.numero_venta, p.nombre AS nombre_producto, " +
                "cd.correo_cuenta, cd.contrasena_cifrada, " + // <-- Usando el nombre exacto de tu BD
                "pd.nombre_perfil, pd.contrasena_perfil_cifrada " +
                "FROM asignacion_producto ap " +
                "INNER JOIN detalle_venta dv ON ap.id_detalle = dv.id_detalle " +
                "INNER JOIN venta v ON dv.id_venta = v.id_venta " +
                "INNER JOIN producto p ON dv.id_producto = p.id_producto " +
                "LEFT JOIN perfil_digital pd ON ap.id_perfil = pd.id_perfil " +
                "LEFT JOIN cuenta_digital cd ON ap.id_cuenta = cd.id_cuenta OR pd.id_cuenta = cd.id_cuenta " +
                "WHERE v.id_cliente = ? AND v.estado = 'entregada' " +
                "AND ap.estado IN ('asignada','entregada')";

        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, idClient);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String accountPassword = SecretVault.decrypt(rs.getString("contrasena_cifrada"));
                    String profilePassword = SecretVault.decrypt(rs.getString("contrasena_perfil_cifrada"));
                    CredentialDeliveredDTO dto = new CredentialDeliveredDTO(
                            rs.getString("numero_venta"),
                            rs.getString("nombre_producto"),
                            accountPassword.isBlank() ? "" : rs.getString("correo_cuenta"),
                            accountPassword,
                            rs.getString("nombre_perfil"),
                            profilePassword
                    );
                    lista.add(dto);
                }
            }
            String digitalSql = "SELECT v.numero_venta,p.nombre AS nombre_producto,u.clase,u.credencial_cifrada "
                    + "FROM entrega_unidad_digital e JOIN inventario_unidad_digital u ON u.id_unidad=e.id_unidad "
                    + "JOIN detalle_venta d ON d.id_detalle=e.id_detalle JOIN venta v ON v.id_venta=d.id_venta "
                    + "JOIN producto p ON p.id_producto=d.id_producto WHERE v.id_cliente=? AND v.estado='entregada' "
                    + "AND e.estado='entregada' ORDER BY e.asignado_en DESC";
            try (PreparedStatement digital = conn.prepareStatement(digitalSql)) {
                digital.setInt(1, idClient);
                try (ResultSet rs = digital.executeQuery()) {
                    while (rs.next()) {
                        lista.add(new CredentialDeliveredDTO(rs.getString("numero_venta"),
                                rs.getString("nombre_producto"), "", SecretVault.decrypt(rs.getString("credencial_cifrada")),
                                rs.getString("clase"), ""));
                    }
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return lista;
    }
}
