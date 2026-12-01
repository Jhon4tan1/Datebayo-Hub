package com.utp.web.bean;

import com.utp.model.dto.UserSesionDTO;
import com.utp.web.util.Facades;
import com.utp.web.util.Faces;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;

/** Formulario de inicio de sesión (scope de petición: la contraseña no se conserva). */
@Named
@RequestScoped
public class LoginBean {

    @Inject
    private AuthBean auth;

    private String correo;
    private String clave;

    public String login() {
        UserSesionDTO user;
        try {
            user = Facades.auth().login(correo, clave);
        } catch (RuntimeException e) {
            Faces.error("login.error.server");
            return null;
        }
        if (user == null) {
            Faces.error("login.error.credentials");
            return null;
        }
        auth.start(user);
        return Faces.redirect(auth.getHomeOutcome());
    }

    public String getCorreo() { return correo; }
    public void setCorreo(String correo) { this.correo = correo; }
    public String getClave() { return clave; }
    public void setClave(String clave) { this.clave = clave; }
}
