package com.utp.web.bean;

import com.utp.model.dto.UserSesionDTO;
import com.utp.web.util.Faces;
import jakarta.enterprise.context.SessionScoped;
import jakarta.inject.Named;
import jakarta.servlet.http.HttpServletRequest;

import java.io.Serializable;

/**
 * Usuario autenticado de la sesión (scope de sesión). El formulario de login
 * vive en LoginBean (request) para no guardar la contraseña en la sesión.
 */
@Named
@SessionScoped
public class AuthBean implements Serializable {

    /** Atributo de sesión que lee el AuthFilter. */
    public static final String SESSION_KEY = "usuarioLogueado";

    private UserSesionDTO user;

    /** RN03: se llama tras un login correcto. */
    public void start(UserSesionDTO u) {
        HttpServletRequest req = Faces.request();
        req.changeSessionId(); // evita la fijación de sesión
        this.user = u;
        Faces.external().getSessionMap().put(SESSION_KEY, u);
    }

    public String logout() {
        Faces.external().invalidateSession();
        return Faces.redirect("/index");
    }

    public UserSesionDTO getUser() { return user; }

    public boolean isLoggedIn() { return user != null; }

    public boolean isAdmin() { return hasRole("ADMIN"); }

    public boolean isEmployee() { return hasRole("EMPLEADO"); }

    public boolean isClient() { return hasRole("CLIENTE") && !isAdmin() && !isEmployee(); }

    private boolean hasRole(String role) {
        return user != null && user.getRolesUser() != null && user.getRolesUser().contains(role);
    }

    public int getUserId() { return user == null ? 0 : user.getIdUser(); }

    public String getFullName() { return user == null ? "" : user.getNameUser(); }

    /** Inicial para el avatar del menú. */
    public String getInitial() {
        String n = getFullName();
        return n.isBlank() ? "?" : n.substring(0, 1).toUpperCase();
    }

    public String getEmail() { return user == null ? "" : user.getEmailUser(); }

    /** Clave del bundle con el nombre del rol principal. */
    public String getRoleKey() {
        if (isAdmin()) return "role.admin";
        if (isEmployee()) return "role.employee";
        return "role.client";
    }

    /** RN03: pantalla de inicio según el rol. */
    public String getHomeOutcome() {
        if (isAdmin()) return "/admin/dashboard";
        if (isEmployee()) return "/empleado/dashboard";
        return "/cliente/tienda";
    }
}
