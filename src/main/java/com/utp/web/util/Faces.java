package com.utp.web.util;

import jakarta.faces.application.FacesMessage;
import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;
import jakarta.servlet.http.HttpServletRequest;

import java.text.MessageFormat;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

/**
 * Utilidades JSF: mensajes internacionalizados (Resource Bundle), redirecciones
 * y acceso al contexto. Los managed beans usan SIEMPRE claves del bundle
 * (p. ej. "login.error.credentials"), nunca textos fijos.
 */
public final class Faces {

    public static final String BUNDLE = "i18n.messages";

    private Faces() { }

    public static FacesContext ctx() {
        return FacesContext.getCurrentInstance();
    }

    /** Idioma activo de la vista (el que eligió el usuario entre los locales disponibles). */
    public static Locale locale() {
        FacesContext c = ctx();
        if (c != null && c.getViewRoot() != null && c.getViewRoot().getLocale() != null) {
            return c.getViewRoot().getLocale();
        }
        return c != null ? c.getExternalContext().getRequestLocale() : Locale.getDefault();
    }

    /** Texto del Resource Bundle en el idioma actual, con parámetros {0}, {1}... opcionales. */
    public static String msg(String key, Object... args) {
        String text;
        try {
            text = ResourceBundle.getBundle(BUNDLE, locale()).getString(key);
        } catch (MissingResourceException e) {
            return "???" + key + "???";
        }
        return (args == null || args.length == 0) ? text : new MessageFormat(text, locale()).format(args);
    }

    public static void info(String key, Object... args) {
        add(FacesMessage.SEVERITY_INFO, null, msg(key, args));
    }

    public static void warn(String key, Object... args) {
        add(FacesMessage.SEVERITY_WARN, null, msg(key, args));
    }

    public static void error(String key, Object... args) {
        add(FacesMessage.SEVERITY_ERROR, null, msg(key, args));
    }

    /** Mensaje asociado a un componente concreto (se muestra con h:message for="..."). */
    public static void fieldError(String clientId, String key, Object... args) {
        add(FacesMessage.SEVERITY_ERROR, clientId, msg(key, args));
    }

    private static void add(FacesMessage.Severity severity, String clientId, String text) {
        ctx().addMessage(clientId, new FacesMessage(severity, text, null));
    }

    /** Conserva los mensajes a través de una redirección (navegación con faces-redirect). */
    public static void keepMessages() {
        ctx().getExternalContext().getFlash().setKeepMessages(true);
    }

    /** Resultado de navegación con redirección (patrón Post-Redirect-Get). */
    public static String redirect(String viewId) {
        return viewId + "?faces-redirect=true";
    }

    public static HttpServletRequest request() {
        return (HttpServletRequest) ctx().getExternalContext().getRequest();
    }

    public static ExternalContext external() {
        return ctx().getExternalContext();
    }
}
