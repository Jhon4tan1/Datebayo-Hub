package com.utp.web.bean;

import com.utp.model.dto.ClienteDTO;
import com.utp.util.enums.UserStatus;
import com.utp.web.util.Facades;
import com.utp.web.util.Faces;
import jakarta.annotation.PostConstruct;
import jakarta.faces.view.ViewScoped;
import jakarta.inject.Named;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Gestión de clientes (ADMIN): listar, buscar, editar y bloquear. */
@Named
@ViewScoped
public class ClientAdminBean implements Serializable {

    private List<ClienteDTO> clients = new ArrayList<>();
    private String search = "";

    private int editId;
    private String nombres;
    private String apellidos;
    private String correo;
    private String telefono;
    private String estado = "activo";

    @PostConstruct
    public void init() {
        reload();
    }

    private void reload() {
        try {
            clients = Facades.admin().listarClientes();
        } catch (RuntimeException e) {
            Faces.error("clients.error.save");
        }
    }

    public List<ClienteDTO> getFiltered() {
        String q = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return clients;
        List<ClienteDTO> out = new ArrayList<>();
        for (ClienteDTO c : clients) {
            String hay = (c.getNombres() + " " + c.getApellidos() + " " + c.getCorreo()).toLowerCase(Locale.ROOT);
            if (hay.contains(q)) out.add(c);
        }
        return out;
    }

    public String edit(ClienteDTO c) {
        editId = c.getIdUsuario();
        nombres = c.getNombres();
        apellidos = c.getApellidos();
        correo = c.getCorreo();
        telefono = c.getTelefono();
        estado = c.getEstado();
        return null;
    }

    public String save() {
        if (nombres == null || apellidos == null || !nombres.trim().matches("^[\\p{L}\\p{M}][\\p{L}\\p{M} .’'-]{1,59}$")
                || !apellidos.trim().matches("^[\\p{L}\\p{M}][\\p{L}\\p{M} .’'-]{1,59}$")
                || correo == null || !correo.trim().matches("^[^\\s@]{1,64}@[^\\s@.]{1,63}(?:\\.[^\\s@.]{2,24})+$")
                || (telefono != null && !telefono.isBlank() && !telefono.matches("^[+0-9 ()-]{7,20}$"))) {
            Faces.error("clients.error.fields"); return null;
        }
        if (Facades.admin().editarCliente(editId, nombres.trim(), apellidos.trim(), correo.trim(), telefono, estado)) {
            Faces.info("clients.updated", nombres);
            cancel();
            reload();
        } else {
            Faces.error("clients.error.save");
        }
        return null;
    }

    public String block(ClienteDTO c) {
        if (Facades.admin().bloquearCliente(c.getIdUsuario())) {
            Faces.info("clients.blocked", c.getNombres());
            reload();
        } else {
            Faces.error("clients.error.save");
        }
        return null;
    }

    public String toggleStatus(ClienteDTO c) {
        String next = "activo".equals(c.getEstado()) ? "bloqueado" : "activo";
        if (Facades.admin().editarCliente(c.getIdUsuario(), c.getNombres(), c.getApellidos(), c.getCorreo(), c.getTelefono(), next)) {
            Faces.info("activo".equals(next) ? "clients.activated" : "clients.blocked", c.getNombres()); reload();
        } else Faces.error("clients.error.save");
        return null;
    }

    public String remove(ClienteDTO c) {
        String result = Facades.admin().deleteOrDeactivateClient(c.getIdUsuario());
        if ("deleted".equals(result)) Faces.info("clients.deleted", c.getNombres());
        else if ("deactivated".equals(result)) Faces.info("clients.deactivated", c.getNombres());
        else Faces.error("clients.error.save");
        reload(); return null;
    }

    public String cancel() {
        editId = 0;
        return null;
    }

    public boolean isEditing() { return editId > 0; }
    public UserStatus[] getStatuses() { return new UserStatus[]{UserStatus.activo, UserStatus.bloqueado, UserStatus.pendiente, UserStatus.inactivo}; }

    public String getSearch() { return search; }
    public void setSearch(String search) { this.search = search; }
    public String getNombres() { return nombres; }
    public void setNombres(String nombres) { this.nombres = nombres; }
    public String getApellidos() { return apellidos; }
    public void setApellidos(String apellidos) { this.apellidos = apellidos; }
    public String getCorreo() { return correo; }
    public void setCorreo(String correo) { this.correo = correo; }
    public String getTelefono() { return telefono; }
    public void setTelefono(String telefono) { this.telefono = telefono; }
    public String getEstado() { return estado; }
    public void setEstado(String estado) { this.estado = estado; }
}
