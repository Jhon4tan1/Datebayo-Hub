package com.utp.web.filter;

import com.utp.model.dto.UserSesionDTO;
import com.utp.web.bean.AuthBean;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.FilterChain;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class AuthFilterRecoveryTest {
    @Test
    void expiredAdminViewReturnsToOriginalPageWithFreshGet() throws Exception {
        UserSesionDTO admin = new UserSesionDTO(7, "Admin", "admin@example.test", List.of("ADMIN"));
        AtomicReference<String> redirect = new AtomicReference<>();
        AtomicReference<Boolean> chainCalled = new AtomicReference<>(false);
        HttpServletRequest request = request(admin, DispatcherType.ERROR,
                "/datebayo/admin/catalogo.xhtml");
        HttpServletResponse response = response(redirect);
        FilterChain chain = (req, res) -> chainCalled.set(true);

        new AuthFilter().doFilter(request, response, chain);

        assertEquals("/datebayo/admin/catalogo.xhtml", redirect.get());
        assertFalse(chainCalled.get());
    }

    @Test
    void authenticatedPostToLoginRouteNeverRendersLoginForm() throws Exception {
        UserSesionDTO admin = new UserSesionDTO(7, "Admin", "admin@example.test", List.of("ADMIN"));
        AtomicReference<String> redirect = new AtomicReference<>();
        AtomicReference<Boolean> chainCalled = new AtomicReference<>(false);
        HttpServletRequest request = request(admin, DispatcherType.REQUEST, null);
        HttpServletResponse response = response(redirect);
        FilterChain chain = (req, res) -> chainCalled.set(true);

        new AuthFilter().doFilter(request, response, chain);

        assertEquals("/datebayo/admin/dashboard.xhtml", redirect.get());
        assertFalse(chainCalled.get());
    }

    private static HttpServletRequest request(UserSesionDTO user, DispatcherType dispatcher, String errorUri) {
        HttpSession session = proxy(HttpSession.class, (proxy, method, args) ->
                "getAttribute".equals(method.getName()) && AuthBean.SESSION_KEY.equals(args[0]) ? user : null);
        return proxy(HttpServletRequest.class, (proxy, method, args) -> switch (method.getName()) {
            case "getContextPath" -> "/datebayo";
            case "getRequestURI" -> "/datebayo/index.xhtml";
            case "getSession" -> session;
            case "getDispatcherType" -> dispatcher;
            case "getAttribute" -> RequestDispatcher.ERROR_REQUEST_URI.equals(args[0]) ? errorUri : null;
            case "getMethod" -> "POST";
            default -> null;
        });
    }

    private static HttpServletResponse response(AtomicReference<String> redirect) {
        return proxy(HttpServletResponse.class, (proxy, method, args) -> switch (method.getName()) {
            case "encodeRedirectURL" -> args[0];
            case "sendRedirect" -> { redirect.set((String) args[0]); yield null; }
            default -> null;
        });
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, java.lang.reflect.InvocationHandler handler) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler);
    }
}
