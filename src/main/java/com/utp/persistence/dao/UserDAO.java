package com.utp.persistence.dao;

import com.utp.config.ConnectionPostgresSQL;
import com.utp.model.dto.ClienteDTO;
import com.utp.model.dto.UserSesionDTO;
import com.utp.model.entity.EmployeeEntity;
import com.utp.model.entity.UserEntity;
import com.utp.util.PasswordUtil;
import com.utp.util.mappers.UserMapper;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.*;

public class UserDAO {
    /** Inserta usuario + rol CLIENTE en una sola transacción. La contraseña ya llega hasheada. */
    public boolean registerClient(UserEntity entity) throws SQLException {
        if (entity == null || !validPersonName(entity.getName()) || !validPersonName(entity.getLastname())
                || entity.getEmail() == null || !entity.getEmail().trim().matches("^[^\\s@]{1,64}@[^\\s@.]{1,63}(?:\\.[^\\s@.]{2,24})+$")
                || !isValidPasswordHash(entity.getPasswordHash())
                || (entity.getCellphone() != null && !entity.getCellphone().isBlank() && !entity.getCellphone().matches("^[+0-9 ()-]{7,20}$"))
                || (entity.getDni() != null && !entity.getDni().isBlank() && !entity.getDni().matches("^[0-9]{8}$"))) return false;
        String sqlUser = "INSERT INTO usuario (nombres, apellidos, correo, password_hash, telefono, dni, estado, fecha_registro, ultimo_acceso) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
        String sqlRole = "INSERT INTO usuario_rol (id_usuario, id_rol) " +
                "VALUES (?, (SELECT id_rol FROM rol WHERE nombre = 'CLIENTE'))";

        try (Connection con = ConnectionPostgresSQL.getInstancia().getConexion()) {
            con.setAutoCommit(false);
            try (PreparedStatement psUser = con.prepareStatement(sqlUser, new String[]{"id_usuario"})) {
                fillUser(psUser, entity);
                if (psUser.executeUpdate() > 0) {
                    try (ResultSet rs = psUser.getGeneratedKeys()) {
                        if (rs.next()) {
                            try (PreparedStatement psRol = con.prepareStatement(sqlRole)) {
                                psRol.setInt(1, rs.getInt(1));
                                psRol.executeUpdate();
                            }
                        }
                    }
                }
                con.commit();
                return true;
            } catch (SQLException e) {
                con.rollback();
                throw e;
            }
        }
    }

    private void fillUser(PreparedStatement ps, UserEntity u) throws SQLException {
        java.sql.Timestamp now = new java.sql.Timestamp(System.currentTimeMillis());
        ps.setString(1, u.getName());
        ps.setString(2, u.getLastname());
        ps.setString(3, u.getEmail().trim().toLowerCase(Locale.ROOT));
        ps.setString(4, u.getPasswordHash());
        ps.setString(5, u.getCellphone());
        if (u.getDni() == null || u.getDni().isBlank()) ps.setNull(6, java.sql.Types.VARCHAR);
        else ps.setString(6, u.getDni().trim());
        ps.setString(7, u.getUserStatus().name());
        ps.setTimestamp(8, now);
        ps.setTimestamp(9, now);
    }

    /**
     * RN02: solo usuarios activos inician sesión.
     * La contraseña se verifica con PBKDF2; si estaba en texto plano (APF2) se
     * acepta una vez y se re-guarda con hash automáticamente.
     */
    public UserSesionDTO login(String email, String password) throws SQLException {
        String sql = "SELECT u.id_usuario, u.nombres, u.correo, u.password_hash, " +
                "STRING_AGG(r.nombre, ',') AS roles_asignados " +
                "FROM usuario u " +
                "INNER JOIN usuario_rol ur ON u.id_usuario = ur.id_usuario " +
                "INNER JOIN rol r ON ur.id_rol = r.id_rol " +
                "WHERE LOWER(u.correo) = LOWER(?) AND u.estado = 'activo' " +
                "AND (NOT EXISTS (SELECT 1 FROM usuario_rol x JOIN rol rx ON rx.id_rol=x.id_rol " +
                "WHERE x.id_usuario=u.id_usuario AND rx.nombre='EMPLEADO') OR EXISTS " +
                "(SELECT 1 FROM empleado e JOIN configuracion_app a ON a.clave='empleados_habilitados' " +
                "AND a.valor='true' WHERE e.id_usuario=u.id_usuario AND e.estado_laboral='activo')) " +
                "GROUP BY u.id_usuario, u.nombres, u.correo, u.password_hash";

        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, email == null ? "" : email.trim());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next() && PasswordUtil.verify(password, rs.getString("password_hash"))) {
                    UserSesionDTO dto = UserMapper.toDTO(rs);
                    String stored = rs.getString("password_hash");
                    try (PreparedStatement up = conn.prepareStatement(
                            "UPDATE usuario SET ultimo_acceso = CURRENT_TIMESTAMP" +
                            (PasswordUtil.isLegacy(stored) ? ", password_hash = ?" : "") +
                            " WHERE id_usuario = ?")) {
                        int idx = 1;
                        if (PasswordUtil.isLegacy(stored)) up.setString(idx++, PasswordUtil.hash(password));
                        up.setInt(idx, dto.getIdUser());
                        up.executeUpdate();
                    }
                    return dto;
                }
            }
        }
        return null;
    }

    public boolean existsByDni(String dni) throws SQLException {
        if (dni == null || dni.isBlank()) return false;
        try (Connection con = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = con.prepareStatement("SELECT 1 FROM usuario WHERE dni = ?")) {
            ps.setString(1, dni.trim());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    /** Alta de empleado: usuario + rol EMPLEADO + ficha de empleado, todo atómico. */
    public boolean registerEmployee(UserEntity userEntity, EmployeeEntity employeeEntity, int idAdminCreator) throws SQLException {
        if (userEntity == null || employeeEntity == null || idAdminCreator < 1
                || !validPersonName(userEntity.getName()) || !validPersonName(userEntity.getLastname())
                || userEntity.getEmail() == null || !userEntity.getEmail().trim().matches("^[^\\s@]{1,64}@[^\\s@.]{1,63}(?:\\.[^\\s@.]{2,24})+$")
                || (userEntity.getCellphone() != null && !userEntity.getCellphone().isBlank()
                && !userEntity.getCellphone().matches("^[+0-9 ()-]{7,20}$"))) return false;
        String sqlUser = "INSERT INTO usuario (nombres, apellidos, correo, password_hash, telefono, dni, estado, fecha_registro, ultimo_acceso) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
        String sqlRole = "INSERT INTO usuario_rol (id_usuario, id_rol) " +
                "VALUES (?, (SELECT id_rol FROM rol WHERE nombre = 'EMPLEADO'))";
        String sqlEmployee = "INSERT INTO empleado (id_usuario, codigo_empleado, fecha_ingreso, estado_laboral, creado_por) " +
                "VALUES (?, ?, ?, ?, ?)";

        try (Connection con = ConnectionPostgresSQL.getInstancia().getConexion()) {
            con.setAutoCommit(false);
            if (!employeesEnabled(con)) { con.rollback(); return false; }
            if (employeeEntity.getEmployeeCode() == null || employeeEntity.getEmployeeCode().isBlank())
                employeeEntity.setEmployeeCode(nextEmployeeCode(con));
            try (PreparedStatement psUser = con.prepareStatement(sqlUser, new String[]{"id_usuario"})) {
                fillUser(psUser, userEntity);
                if (psUser.executeUpdate() > 0) {
                    try (ResultSet rs = psUser.getGeneratedKeys()) {
                        if (rs.next()) {
                            int idUsuario = rs.getInt(1);
                            try (PreparedStatement psRol = con.prepareStatement(sqlRole)) {
                                psRol.setInt(1, idUsuario);
                                psRol.executeUpdate();
                            }
                            try (PreparedStatement psEmp = con.prepareStatement(sqlEmployee)) {
                                psEmp.setInt(1, idUsuario);
                                psEmp.setString(2, employeeEntity.getEmployeeCode());
                                if (employeeEntity.getDateOfEntry() != null) {
                                    psEmp.setDate(3, new java.sql.Date(employeeEntity.getDateOfEntry().getTime()));
                                } else {
                                    psEmp.setNull(3, java.sql.Types.DATE);
                                }
                                psEmp.setString(4, employeeEntity.getEmployementStatus().name());
                                psEmp.setInt(5, idAdminCreator);
                                psEmp.executeUpdate();
                            }
                        }
                    }
                }
                con.commit();
                return true;
            } catch (SQLException e) {
                con.rollback();
                throw e;
            }
        }
    }

    public UserEntity findByEmail(String email) throws SQLException {

        String sql = "SELECT id_usuario, nombres, apellidos, correo, " +
                "password_hash, telefono, estado " +
                "FROM usuario WHERE LOWER(correo) = LOWER(?)";

        try (Connection con = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = con.prepareStatement(sql)) {

            ps.setString(1, email.trim());

            try (ResultSet rs = ps.executeQuery()) {

                if (rs.next()) {
                    UserEntity usuario = new UserEntity();

                    usuario.setIdUser(rs.getInt("id_usuario"));
                    usuario.setName(rs.getString("nombres"));
                    usuario.setLastname(rs.getString("apellidos"));
                    usuario.setEmail(rs.getString("correo"));
                    usuario.setPasswordHash(rs.getString("password_hash"));
                    usuario.setCellphone(rs.getString("telefono"));

                    String estado = rs.getString("estado");

                    if (estado != null) {
                        usuario.setUserStatus(
                                com.utp.util.enums.UserStatus.valueOf(
                                        estado.toLowerCase(java.util.Locale.ROOT)
                                )
                        );
                    }

                    return usuario;
                }
            }
        }

        return null;
    }

    public List<Map<String,Object>> listEmployees() throws SQLException {
        List<Map<String,Object>> out = new ArrayList<>();
        String sql = "SELECT e.id_empleado, e.id_usuario, e.codigo_empleado, e.fecha_ingreso, e.estado_laboral, u.nombres, u.apellidos, u.correo, u.telefono, u.estado AS estado_usuario FROM empleado e JOIN usuario u ON u.id_usuario=e.id_usuario ORDER BY e.id_empleado DESC";
        try (Connection c=ConnectionPostgresSQL.getInstancia().getConexion(); PreparedStatement ps=c.prepareStatement(sql); ResultSet rs=ps.executeQuery()) {
            while(rs.next()) { Map<String,Object> m=new LinkedHashMap<>();
                m.put("idEmpleado",rs.getInt("id_empleado")); m.put("idUsuario",rs.getInt("id_usuario")); m.put("codigo",rs.getString("codigo_empleado")); m.put("fechaIngreso",rs.getDate("fecha_ingreso")); m.put("estadoLaboral",rs.getString("estado_laboral")); m.put("nombres",rs.getString("nombres")); m.put("apellidos",rs.getString("apellidos")); m.put("correo",rs.getString("correo")); m.put("telefono",rs.getString("telefono")); m.put("estadoUsuario",rs.getString("estado_usuario")); out.add(m); }
        } return out;
    }

    public boolean updateEmployee(int idEmpleado, String nombres, String apellidos, String correo,
                                  String telefono, String codigo, String estadoLaboral, String estadoUsuario) throws SQLException {
        if (idEmpleado < 1 || !validPersonName(nombres) || !validPersonName(apellidos)
                || correo == null || !correo.trim().matches("^[^\\s@]{1,64}@[^\\s@.]{1,63}(?:\\.[^\\s@.]{2,24})+$")
                || (telefono != null && !telefono.isBlank() && !telefono.matches("^[+0-9 ()-]{7,20}$"))
                || !Set.of("activo", "suspendido", "retirado").contains(estadoLaboral)
                || !Set.of("activo", "bloqueado", "inactivo").contains(estadoUsuario)) return false;

        String labor = estadoLaboral;
        String account = estadoUsuario;
        if (!"activo".equals(account) && "activo".equals(labor)) labor = "suspendido";
        if (!"activo".equals(labor) && "activo".equals(account)) account = "inactivo";
        if ("retirado".equals(labor)) account = "inactivo";
        String userSql = "UPDATE usuario u SET nombres=?,apellidos=?,correo=?,telefono=?,estado=? FROM empleado e "
                + "WHERE e.id_empleado=? AND e.id_usuario=u.id_usuario";
        try (Connection c = ConnectionPostgresSQL.getInstancia().getConexion()) {
            c.setAutoCommit(false);
            try {
                int userId;
                try (PreparedStatement find = c.prepareStatement("SELECT id_usuario FROM empleado WHERE id_empleado=? FOR UPDATE")) {
                    find.setInt(1, idEmpleado);
                    try (ResultSet rs = find.executeQuery()) { if (!rs.next()) { c.rollback(); return false; } userId = rs.getInt(1); }
                }
                try (PreparedStatement ps = c.prepareStatement(userSql)) {
                    ps.setString(1, nombres.trim()); ps.setString(2, apellidos.trim());
                    ps.setString(3, correo.trim().toLowerCase(Locale.ROOT));
                    ps.setString(4, telefono == null || telefono.isBlank() ? null : telefono.trim());
                    ps.setString(5, account); ps.setInt(6, idEmpleado);
                    if (ps.executeUpdate() != 1) throw new SQLException("No se encontró el usuario del empleado");
                }
                try (PreparedStatement ps = c.prepareStatement("UPDATE empleado SET estado_laboral=? WHERE id_empleado=?")) {
                    ps.setString(1, labor); ps.setInt(2, idEmpleado);
                    if (ps.executeUpdate() != 1) throw new SQLException("No se actualizó el estado laboral");
                }
                c.commit();
                return true;
            } catch (SQLException ex) { c.rollback(); throw ex; }
        }
    }

    /** Elimina solo sin referencias históricas; en los demás casos conserva y desactiva. */
    public boolean deleteEmployee(int idEmpleado) throws SQLException {
        String historySql = "SELECT u.id_usuario, EXISTS ("
                + "SELECT 1 FROM venta v WHERE v.id_empleado_responsable=e.id_empleado "
                + "UNION ALL SELECT 1 FROM pago p WHERE p.validado_por=u.id_usuario "
                + "UNION ALL SELECT 1 FROM validacion_pago v WHERE v.id_usuario_validador=u.id_usuario "
                + "UNION ALL SELECT 1 FROM historial_estado_venta h WHERE h.id_actor=u.id_usuario "
                + "UNION ALL SELECT 1 FROM inventario_movimiento m WHERE m.id_responsable=u.id_usuario "
                + "UNION ALL SELECT 1 FROM producto p WHERE p.creado_por=u.id_usuario "
                + "UNION ALL SELECT 1 FROM campania_descuento c WHERE c.creado_por=u.id_usuario "
                + "UNION ALL SELECT 1 FROM cupon c WHERE c.creado_por=u.id_usuario "
                + "UNION ALL SELECT 1 FROM empleado e2 WHERE e2.creado_por=u.id_usuario "
                + "UNION ALL SELECT 1 FROM configuracion_app a WHERE a.actualizado_por=u.id_usuario) has_history "
                + "FROM empleado e JOIN usuario u ON u.id_usuario=e.id_usuario WHERE e.id_empleado=? FOR UPDATE OF e,u";
        int userId; boolean hasHistory;
        try (Connection c = ConnectionPostgresSQL.getInstancia().getConexion()) {
            c.setAutoCommit(false);
            try (PreparedStatement ps = c.prepareStatement(historySql)) {
                ps.setInt(1, idEmpleado);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) { c.rollback(); return false; }
                    userId = rs.getInt("id_usuario"); hasHistory = rs.getBoolean("has_history");
                }
            }
            if (hasHistory) {
                deactivateEmployee(c, idEmpleado, userId);
                c.commit(); return true;
            }
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM usuario WHERE id_usuario=?")) {
                ps.setInt(1, userId);
                if (ps.executeUpdate() != 1) { c.rollback(); return false; }
            }
            c.commit(); return true;
        } catch (SQLException ex) {
            // Una FK histórica que no esté en el detector es una señal para conservar y desactivar.
            try (Connection c = ConnectionPostgresSQL.getInstancia().getConexion()) {
                c.setAutoCommit(false);
                try {
                    try (PreparedStatement ps = c.prepareStatement("SELECT id_usuario FROM empleado WHERE id_empleado=?")) {
                        ps.setInt(1, idEmpleado);
                        try (ResultSet rs = ps.executeQuery()) { if (!rs.next()) { c.rollback(); return false; } userId = rs.getInt(1); }
                    }
                    deactivateEmployee(c, idEmpleado, userId); c.commit(); return true;
                } catch (SQLException retry) { c.rollback(); throw retry; }
            }
        }
    }

    private static void deactivateEmployee(Connection c, int employeeId, int userId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("UPDATE empleado SET estado_laboral='retirado' WHERE id_empleado=?")) {
            ps.setInt(1, employeeId); if (ps.executeUpdate() != 1) throw new SQLException("No se desactivó el empleado");
        }
        try (PreparedStatement ps = c.prepareStatement("UPDATE usuario SET estado='inactivo' WHERE id_usuario=?")) {
            ps.setInt(1, userId); if (ps.executeUpdate() != 1) throw new SQLException("No se desactivó la cuenta");
        }
    }

    private static boolean isValidPasswordHash(String value) {
        return value != null && value.length() <= 255
                && value.matches("^pbkdf2\\$[0-9]{5,9}\\$[A-Za-z0-9+/]+={0,2}\\$[A-Za-z0-9+/]+={0,2}$");
    }
    private static boolean validPersonName(String value) {
        return value != null && value.trim().length() >= 2 && value.trim().length() <= 60
                && value.trim().matches("^[\\p{L}\\p{M}][\\p{L}\\p{M} .’'-]*$");
    }

    private static String nextEmployeeCode(Connection c) throws SQLException {
        for (int attempt = 0; attempt < 1000; attempt++) {
            long number;
            try (PreparedStatement ps = c.prepareStatement("SELECT nextval('empleado_codigo_seq')"); ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new SQLException("No se pudo generar el código de empleado");
                number = rs.getLong(1);
            }
            String code = String.format(Locale.ROOT, "EMP-%03d", number);
            try (PreparedStatement ps = c.prepareStatement("SELECT 1 FROM empleado WHERE codigo_empleado=?")) {
                ps.setString(1, code); try (ResultSet rs = ps.executeQuery()) { if (!rs.next()) return code; }
            }
        }
        throw new SQLException("No se pudo crear un código de empleado único");
    }

    private static boolean employeesEnabled(Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT valor='true' FROM configuracion_app WHERE clave='empleados_habilitados'");
             ResultSet rs = ps.executeQuery()) { return rs.next() && rs.getBoolean(1); }
    }

    public boolean areEmployeesEnabled() {
        try (Connection c = ConnectionPostgresSQL.getInstancia().getConexion()) { return employeesEnabled(c); }
        catch (SQLException | IllegalStateException e) { return false; }
    }

    public boolean setEmployeesEnabled(boolean enabled, int adminId) {
        String sql = "INSERT INTO configuracion_app(clave,valor,actualizado_en,actualizado_por) VALUES('empleados_habilitados',?,CURRENT_TIMESTAMP,?) "
                + "ON CONFLICT(clave) DO UPDATE SET valor=EXCLUDED.valor,actualizado_en=CURRENT_TIMESTAMP,actualizado_por=EXCLUDED.actualizado_por";
        try (Connection c = ConnectionPostgresSQL.getInstancia().getConexion(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, Boolean.toString(enabled)); ps.setInt(2, adminId); return ps.executeUpdate() == 1;
        } catch (SQLException e) { return false; }
    }

    public boolean isEmployeeActive(int userId) {
        try (Connection c = ConnectionPostgresSQL.getInstancia().getConexion(); PreparedStatement ps = c.prepareStatement(
                "SELECT EXISTS(SELECT 1 FROM empleado e JOIN usuario u ON u.id_usuario=e.id_usuario "
                        + "WHERE u.id_usuario=? AND e.estado_laboral='activo' AND u.estado='activo') AND "
                        + "EXISTS(SELECT 1 FROM configuracion_app WHERE clave='empleados_habilitados' AND valor='true')")) {
            ps.setInt(1,userId); try(ResultSet rs=ps.executeQuery()){return rs.next()&&rs.getBoolean(1);}
        } catch(SQLException | IllegalStateException e) { return false; }
    }

    public java.util.Map<String,Object> getEmployee(int idEmpleado) throws SQLException {
        for(Map<String,Object> m:listEmployees()) if(((Number)m.get("idEmpleado")).intValue()==idEmpleado) return m;
        return null;
    }

    public List<ClienteDTO> listarClientes() {
        List<ClienteDTO> lista = new ArrayList<>();
        // Unimos con usuario_rol y rol para filtrar solo los que tengan rol 'CLIENTE'
        String sql = "SELECT u.id_usuario, u.nombres, u.apellidos, u.correo, u.telefono, u.estado, u.fecha_registro, u.ultimo_acceso " +
                "FROM usuario u " +
                "INNER JOIN usuario_rol ur ON u.id_usuario = ur.id_usuario " +
                "INNER JOIN rol r ON ur.id_rol = r.id_rol " +
                "WHERE r.nombre = 'CLIENTE' " +
                "ORDER BY u.id_usuario DESC";

        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                ClienteDTO c = new ClienteDTO();
                c.setIdUsuario(rs.getInt("id_usuario"));
                c.setNombres(rs.getString("nombres"));
                c.setApellidos(rs.getString("apellidos"));
                c.setCorreo(rs.getString("correo"));
                c.setTelefono(rs.getString("telefono"));
                c.setEstado(rs.getString("estado"));
                c.setFechaRegistro(rs.getTimestamp("fecha_registro"));
                c.setUltimoAcceso(rs.getTimestamp("ultimo_acceso"));
                lista.add(c);
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return lista;
    }

    public boolean editarCliente(int idUsuario, String nombres, String apellidos, String correo, String telefono, String estado) {
        if (idUsuario < 1 || !validPersonName(nombres) || !validPersonName(apellidos)
                || correo == null || !correo.trim().matches("^[^\\s@]{1,64}@[^\\s@.]{1,63}(?:\\.[^\\s@.]{2,24})+$")
                || (telefono != null && !telefono.isBlank() && !telefono.matches("^[+0-9 ()-]{7,20}$"))
                || !Set.of("activo", "bloqueado", "pendiente", "inactivo").contains(estado)) return false;
        String sql = "UPDATE usuario u SET nombres=?,apellidos=?,correo=?,telefono=?,estado=? WHERE id_usuario=? "
                + "AND EXISTS(SELECT 1 FROM usuario_rol ur JOIN rol r ON r.id_rol=ur.id_rol WHERE ur.id_usuario=u.id_usuario AND r.nombre='CLIENTE')";
        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, nombres.trim());
            ps.setString(2, apellidos.trim());
            ps.setString(3, correo.trim().toLowerCase(Locale.ROOT));
            ps.setString(4, telefono == null || telefono.isBlank() ? null : telefono.trim());
            ps.setString(5, estado);
            ps.setInt(6, idUsuario);

            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            e.printStackTrace();
            return false;
        }
    }

    public boolean bloquearCliente(int idUsuario) {
        String sql = "UPDATE usuario u SET estado='bloqueado' WHERE id_usuario=? "
                + "AND EXISTS(SELECT 1 FROM usuario_rol ur JOIN rol r ON r.id_rol=ur.id_rol WHERE ur.id_usuario=u.id_usuario AND r.nombre='CLIENTE')";
        try (Connection conn = ConnectionPostgresSQL.getInstancia().getConexion();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, idUsuario);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            e.printStackTrace();
            return false;
        }
    }

    public String deleteOrDeactivateClient(int idUsuario) {
        String history = "SELECT EXISTS(SELECT 1 FROM venta WHERE id_cliente=?) OR "
                + "EXISTS(SELECT 1 FROM cupon_asignado WHERE id_cliente=?)";
        try (Connection c = ConnectionPostgresSQL.getInstancia().getConexion()) {
            c.setAutoCommit(false);
            boolean used;
            try (PreparedStatement ps = c.prepareStatement(history)) {
                ps.setInt(1,idUsuario); ps.setInt(2,idUsuario);
                try (ResultSet rs=ps.executeQuery()) { rs.next(); used=rs.getBoolean(1); }
            }
            if (!used) {
                try (PreparedStatement ps = c.prepareStatement(
                        "DELETE FROM usuario u WHERE u.id_usuario=? AND EXISTS(SELECT 1 FROM usuario_rol ur JOIN rol r ON r.id_rol=ur.id_rol WHERE ur.id_usuario=u.id_usuario AND r.nombre='CLIENTE')")) {
                    ps.setInt(1,idUsuario);
                    if (ps.executeUpdate()==1) { c.commit(); return "deleted"; }
                }
            }
            try (PreparedStatement ps=c.prepareStatement("UPDATE usuario u SET estado='inactivo' WHERE id_usuario=? AND EXISTS "
                    + "(SELECT 1 FROM usuario_rol ur JOIN rol r ON r.id_rol=ur.id_rol WHERE ur.id_usuario=u.id_usuario AND r.nombre='CLIENTE')")) {
                ps.setInt(1,idUsuario); if(ps.executeUpdate()!=1) throw new SQLException("No se pudo desactivar el cliente");
            }
            c.commit(); return "deactivated";
        } catch (SQLException e) {
            try(Connection c=ConnectionPostgresSQL.getInstancia().getConexion(); PreparedStatement ps=c.prepareStatement("UPDATE usuario u SET estado='inactivo' WHERE id_usuario=? AND EXISTS "
                    + "(SELECT 1 FROM usuario_rol ur JOIN rol r ON r.id_rol=ur.id_rol WHERE ur.id_usuario=u.id_usuario AND r.nombre='CLIENTE')")) {
                ps.setInt(1,idUsuario); return ps.executeUpdate()==1 ? "deactivated" : "failed";
            } catch(SQLException retry){ return "failed"; }
        }
    }
}
