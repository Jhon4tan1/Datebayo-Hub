package com.utp.web.filter;

import com.utp.model.dto.UserSesionDTO;
import com.utp.persistence.dao.UserDAO;
import com.utp.web.bean.AuthBean;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.io.IOException;

/**
 * Seguridad por URL (RN03):
 *   /admin/*        solo ADMIN
 *   /empleado/*     solo EMPLEADO
 *   /cliente/carrito.xhtml y /cliente/perfil.xhtml solo CLIENTE
 *   tienda y ficha de producto son públicas
 *   /comprobantes/* solo ADMIN o EMPLEADO (imágenes de pago)
 * Sin sesión -> redirige al login (también en peticiones AJAX de JSF).
 */
public class AuthFilter implements Filter {
    private final UserDAO userDAO = new UserDAO();

    @Override
    public void doFilter(ServletRequest req, ServletResponse res, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest request = (HttpServletRequest) req;
        HttpServletResponse response = (HttpServletResponse) res;
        String ctx = request.getContextPath();
        String path = request.getRequestURI().substring(ctx.length());

        HttpSession session = request.getSession(false);
        UserSesionDTO user = session == null ? null : (UserSesionDTO) session.getAttribute(AuthBean.SESSION_KEY);

        // Esta rama se ejecuta en el ERROR dispatch configurado en web.xml,
        // independientemente de qué URI exponga el contenedor durante el forward.
        if (request.getDispatcherType() == DispatcherType.ERROR) {
            if (user != null && hasRole(user, "EMPLEADO") && !userDAO.isEmployeeActive(user.getIdUser())) {
                if (session != null) session.invalidate();
                redirectToLogin(request, response, ctx);
                return;
            }
            if (user != null) {
                redirectToPage(request, response, recoveryTarget(request, user, ctx));
            } else {
                chain.doFilter(req, res);
            }
            return;
        }

        if (path.equals("/index.xhtml")) {
            // Una sesión autenticada nunca debe renderizar el formulario de acceso.
            if (user != null) {
                redirectToPage(request, response, recoveryTarget(request, user, ctx));
                return;
            }
            chain.doFilter(req, res);
            return;
        }

        // El catálogo y sus fichas son públicos. Comprar o consultar historial sí exige CLIENTE.
        if (path.equals("/cliente/tienda.xhtml") || path.equals("/cliente/producto.xhtml")) {
            chain.doFilter(req, res);
            return;
        }

        if (user == null) {
            redirectToLogin(request, response, ctx);
            return;
        }

        boolean admin = hasRole(user, "ADMIN");
        boolean employee = hasRole(user, "EMPLEADO");
        if (employee && path.startsWith("/empleado/") && !userDAO.isEmployeeActive(user.getIdUser())) {
            if (session != null) session.invalidate();
            redirectToLogin(request, response, ctx);
            return;
        }
        boolean allowed;
        if (path.startsWith("/admin/")) allowed = admin;
        else if (path.startsWith("/empleado/")) allowed = employee;
        else if (path.startsWith("/comprobantes/")) allowed = admin || employee;
        else allowed = hasRole(user, "CLIENTE");

        if (!allowed) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        // páginas privadas: que el botón "Atrás" no las muestre tras cerrar sesión
        response.setHeader("Cache-Control", "no-store, no-cache, must-revalidate");
        response.setHeader("Pragma", "no-cache");
        response.setDateHeader("Expires", 0);
        chain.doFilter(req, res);
    }

    private static boolean hasRole(UserSesionDTO u, String role) {
        return u.getRolesUser() != null && u.getRolesUser().contains(role);
    }

    private static String home(UserSesionDTO u) {
        if (hasRole(u, "ADMIN")) return "/admin/dashboard";
        if (hasRole(u, "EMPLEADO")) return "/empleado/dashboard";
        return "/cliente/tienda";
    }

    private static String recoveryTarget(HttpServletRequest request, UserSesionDTO user, String ctx) {
        if (request.getDispatcherType() != DispatcherType.ERROR) {
            return ctx + home(user) + ".xhtml";
        }

        Object errorUri = request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI);
        if (!(errorUri instanceof String original) || !original.startsWith(ctx + "/")) {
            return ctx + home(user) + ".xhtml";
        }

        String path = original.substring(ctx.length());
        boolean canReturn = (path.startsWith("/admin/") && hasRole(user, "ADMIN"))
                || (path.startsWith("/empleado/") && hasRole(user, "EMPLEADO"))
                || (path.startsWith("/cliente/") && hasRole(user, "CLIENTE"))
                || (path.startsWith("/comprobantes/")
                    && (hasRole(user, "ADMIN") || hasRole(user, "EMPLEADO")));
        return canReturn ? original : ctx + home(user) + ".xhtml";
    }

    private void redirectToPage(HttpServletRequest request, HttpServletResponse response,
                                String destination) throws IOException {
        String target = response.encodeRedirectURL(destination);
        if ("partial/ajax".equals(request.getHeader("Faces-Request"))) {
            response.setContentType("text/xml;charset=UTF-8");
            response.getWriter().printf(
                    "<?xml version=\"1.0\" encoding=\"UTF-8\"?><partial-response><redirect url=\"%s\"/></partial-response>",
                    xmlEscape(target));
        } else {
            response.sendRedirect(target);
        }
    }

    private static String xmlEscape(String value) {
        return value.replace("&", "&amp;").replace("\"", "&quot;")
                .replace("<", "&lt;").replace(">", "&gt;");
    }

    private void redirectToLogin(HttpServletRequest request, HttpServletResponse response, String ctx)
            throws IOException {
        // petición AJAX de JSF: responder con XML de redirección parcial.
        redirectToPage(request, response, ctx + "/index.xhtml");
    }
}
