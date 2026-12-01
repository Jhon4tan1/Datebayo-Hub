package com.utp.web.bean;

import com.utp.model.entity.UserEntity;
import com.utp.util.enums.UserStatus;
import com.utp.web.util.Facades;
import com.utp.web.util.Faces;
import jakarta.faces.view.ViewScoped;
import jakarta.inject.Named;

import java.io.Serializable;

/** Registro de clientes con ingreso manual y validación local del formato del DNI. */
@Named
@ViewScoped
public class RegisterBean implements Serializable {

    private String dni;
    private String nombres;
    private String apellidos;
    private String correo;
    private String clave;
    private String telefono;
    public String register() {
        if (nombres == null || apellidos == null
                || !nombres.trim().matches("^[\\p{L}\\p{M}][\\p{L}\\p{M} .’'-]{1,59}$")
                || !apellidos.trim().matches("^[\\p{L}\\p{M}][\\p{L}\\p{M} .’'-]{1,59}$")
                || correo == null || !correo.trim().matches("^[^\\s@]{1,64}@[^\\s@.]{1,63}(?:\\.[^\\s@.]{2,24})+$")
                || clave == null || clave.length() < 8 || clave.length() > 60
                || (telefono != null && !telefono.isBlank() && !telefono.matches("^[+0-9 ()-]{7,20}$"))
                || (dni != null && !dni.isBlank() && !dni.matches("^[0-9]{8}$"))) {
            Faces.error("register.error.fields");
            return null;
        }
        UserEntity u = new UserEntity();
        u.setName(nombres.trim());
        u.setLastname(apellidos.trim());
        u.setEmail(correo.trim().toLowerCase(java.util.Locale.ROOT));
        u.setPasswordHash(clave); // la fachada la convierte en hash PBKDF2
        u.setCellphone(telefono);
        u.setDni(dni == null || dni.isBlank() ? null : dni.trim());
        u.setUserStatus(UserStatus.activo);

        boolean ok;
        try {
            ok = Facades.auth().registerClient(u);
        } catch (RuntimeException e) {
            Faces.error("register.error.server");
            return null;
        }
        if (!ok) {
            Faces.error("register.error.duplicate");
            return null;
        }
        Faces.info("register.success");
        Faces.keepMessages();
        return Faces.redirect("/index");
    }

    public String getDni() { return dni; }
    public void setDni(String dni) { this.dni = dni; }
    public String getNombres() { return nombres; }
    public void setNombres(String nombres) { this.nombres = nombres; }
    public String getApellidos() { return apellidos; }
    public void setApellidos(String apellidos) { this.apellidos = apellidos; }
    public String getCorreo() { return correo; }
    public void setCorreo(String correo) { this.correo = correo; }
    public String getClave() { return clave; }
    public void setClave(String clave) { this.clave = clave; }
    public String getTelefono() { return telefono; }
    public void setTelefono(String telefono) { this.telefono = telefono; }
}
