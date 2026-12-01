package com.utp.web.bean;

import com.utp.web.util.Faces;
import jakarta.enterprise.context.SessionScoped;
import jakarta.inject.Named;

import java.io.Serializable;
import java.util.Locale;
import java.util.Map;

/** Session locale backed by the five i18n.messages Resource Bundles. */
@Named
@SessionScoped
public class LocaleBean implements Serializable {

    private static final Map<String, Locale> SUPPORTED = Map.of(
            "es", new Locale("es", "PE"),
            "en", new Locale("en", "US"),
            "pt", new Locale("pt", "BR"),
            "fr", new Locale("fr", "FR"),
            "it", new Locale("it", "IT")
    );

    private Locale locale;

    /** Spanish is the product default regardless of the browser's preferred language. */
    public Locale getLocale() {
        if (locale == null) {
            locale = SUPPORTED.get("es");
        }
        return locale;
    }

    public String getLanguage() {
        return getLocale().getLanguage();
    }

    public boolean isSpanish() {
        return "es".equals(getLanguage());
    }

    /** Selects an allowed Resource Bundle and reloads the same view and parameters. */
    public String change(String language) {
        locale = SUPPORTED.getOrDefault(language == null ? "" : language.toLowerCase(Locale.ROOT), SUPPORTED.get("es"));
        String viewId = Faces.ctx().getViewRoot().getViewId();
        return viewId + "?faces-redirect=true&includeViewParams=true";
    }
}
