package com.utp.web.bean;

import com.utp.model.entity.EmployeeEntity;
import com.utp.model.entity.UserEntity;
import com.utp.util.enums.EmployementStatus;
import com.utp.util.enums.UserStatus;
import com.utp.web.util.Facades;
import com.utp.web.util.Faces;
import jakarta.annotation.PostConstruct;
import jakarta.faces.view.ViewScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;

import java.io.Serializable;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

/** CRUD de empleados (ADMIN). Los datos se capturan manualmente. */
@Named
@ViewScoped
public class EmployeeAdminBean implements Serializable {

    @Inject
    private AuthBean auth;

    private List<Map<String, Object>> employees = new ArrayList<>();

    private int editId;           // id_empleado (0 = alta)
    private String dni;
    private String nombres;
    private String apellidos;
    private String correo;
    private String telefono;
    private String clave;
    private String codigo;
    private String estadoLaboral = "activo";
    private String estadoUsuario = "activo";
    private boolean moduleEnabled;

    @PostConstruct
    public void init() {
        reload();
    }

    private void reload() {
        try {
            employees = Facades.admin().listEmployees();
            moduleEnabled = Facades.admin().areEmployeesEnabled();
        } catch (SQLException | RuntimeException e) {
            Faces.error("employees.error.load");
        }
    }

    public String save() {
        try {
            boolean ok;
            if (editId > 0) {
                ok = Facades.admin().updateEmployee(editId, nombres.trim(), apellidos.trim(), correo.trim(),
                        telefono, codigo.trim(), estadoLaboral, estadoUsuario);
            } else {
                if (!moduleEnabled) { Faces.error("employees.module.disabled"); return null; }
                if (clave == null || clave.length() < 8) {
                    Faces.fieldError("formEmployee:clave", "validation.password");
                    return null;
                }
                UserEntity u = new UserEntity();
                u.setName(nombres.trim());
                u.setLastname(apellidos.trim());
                u.setEmail(correo.trim());
                u.setPasswordHash(clave);
                u.setCellphone(telefono);
                u.setDni(dni == null || dni.isBlank() ? null : dni.trim());
                u.setUserStatus(UserStatus.activo);
                EmployeeEntity e = new EmployeeEntity();
                e.setEmployeeCode(null); // EMP-nnn se reserva dentro de la transacción en PostgreSQL.
                e.setDateOfEntry(new Date());
                e.setEmployementStatus(EmployementStatus.activo);
                ok = Facades.auth().registerEmployee(u, e, auth.getUserId());
            }
            if (ok) {
                Faces.info(editId > 0 ? "employees.updated" : "employees.created", nombres);
                clear();
                reload();
            } else {
                Faces.error("employees.error.save");
            }
        } catch (SQLException | RuntimeException ex) {
            Faces.error("employees.error.duplicate"); // correo, DNI o código repetidos
        }
        return null;
    }

    public String edit(Map<String, Object> row) {
        editId = ((Number) row.get("idEmpleado")).intValue();
        nombres = (String) row.get("nombres");
        apellidos = (String) row.get("apellidos");
        correo = (String) row.get("correo");
        telefono = (String) row.get("telefono");
        codigo = (String) row.get("codigo");
        estadoLaboral = (String) row.get("estadoLaboral");
        estadoUsuario = (String) row.get("estadoUsuario");
        dni = null;
        clave = null;
        return null;
    }

    public String remove(Map<String, Object> row) {
        try {
            if (Facades.admin().deleteEmployee(((Number) row.get("idEmpleado")).intValue())) {
                Faces.info("employees.removed", row.get("nombres"));
                reload();
            } else {
                Faces.error("employees.error.save");
            }
        } catch (SQLException | RuntimeException ex) {
            Faces.error("employees.error.save");
        }
        return null;
    }

    public String toggleModule() {
        boolean next = !moduleEnabled;
        if (Facades.admin().setEmployeesEnabled(next, auth.getUserId())) {
            Faces.info(next ? "employees.module.enabled" : "employees.module.disabled.notice");
            moduleEnabled = next;
        } else Faces.error("employees.error.save");
        return null;
    }

    public String clear() {
        editId = 0; dni = null; nombres = null; apellidos = null; correo = null; telefono = null;
        clave = null; codigo = null; estadoLaboral = "activo"; estadoUsuario = "activo";
        return null;
    }

    public boolean isEditing() { return editId > 0; }
    public boolean isModuleEnabled() { return moduleEnabled; }
    public EmployementStatus[] getWorkStatuses() { return EmployementStatus.values(); }

    public List<Map<String, Object>> getEmployees() { return employees; }
    public String getDni() { return dni; }
    public void setDni(String dni) { this.dni = dni; }
    public String getNombres() { return nombres; }
    public void setNombres(String nombres) { this.nombres = nombres; }
    public String getApellidos() { return apellidos; }
    public void setApellidos(String apellidos) { this.apellidos = apellidos; }
    public String getCorreo() { return correo; }
    public void setCorreo(String correo) { this.correo = correo; }
    public String getTelefono() { return telefono; }
    public void setTelefono(String telefono) { this.telefono = telefono; }
    public String getClave() { return clave; }
    public void setClave(String clave) { this.clave = clave; }
    public String getCodigo() { return codigo; }
    public void setCodigo(String codigo) { this.codigo = codigo; }
    public String getEstadoLaboral() { return estadoLaboral; }
    public void setEstadoLaboral(String estadoLaboral) { this.estadoLaboral = estadoLaboral; }
    public String getEstadoUsuario() { return estadoUsuario; }
    public void setEstadoUsuario(String estadoUsuario) { this.estadoUsuario = estadoUsuario; }
}
