package com.utp.rest;

import com.utp.model.dto.UserSesionDTO;
import com.utp.web.bean.AuthBean;
import com.utp.web.util.Facades;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Indicadores del panel en JSON. Solo ADMIN (usa la sesión del navegador).
 * El dashboard los consume con fetch() para dibujar el gráfico de ventas.
 */
@Path("/admin/estadisticas")
@Produces(MediaType.APPLICATION_JSON)
public class StatsResource {

    @Context
    private HttpServletRequest request;

    @GET
    public Response stats() {
        HttpSession session = request.getSession(false);
        UserSesionDTO user = session == null ? null : (UserSesionDTO) session.getAttribute(AuthBean.SESSION_KEY);
        if (user == null) return CatalogResource.error(Response.Status.UNAUTHORIZED, "Inicia sesión");
        if (!user.getRolesUser().contains("ADMIN")) return CatalogResource.error(Response.Status.FORBIDDEN, "Solo administradores");

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("kpis", Facades.admin().getDashboardStats());
        out.put("ventasPorEstado", Facades.admin().getSalesByStatus());
        return Response.ok(out).build();
    }
}
