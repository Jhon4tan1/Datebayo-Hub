package com.utp.web.bean;

import com.utp.service.ApiException;
import com.utp.service.ExchangeRateService;
import com.utp.web.util.Faces;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Named;

/**
 * Tipo de cambio (API REST externa) para las vistas.
 * Se consulta UNA vez por petición (y el servicio además cachea 60 min).
 * Si la API falla, las vistas muestran un aviso en vez de romperse.
 */
@Named
@RequestScoped
public class FxBean {

    private boolean loaded;
    private ExchangeRateService.Rate rate;
    private ApiException error;

    private void load() {
        if (loaded) return;
        loaded = true;
        try {
            rate = ExchangeRateService.getInstance().getUsdPen();
        } catch (ApiException e) {
            error = e;
        }
    }

    public boolean isAvailable() {
        load();
        return rate != null;
    }

    public boolean isStale() {
        load();
        return rate != null && rate.isStale();
    }

    public ExchangeRateService.Rate getRate() {
        load();
        return rate;
    }

    /** Mensaje de error ya traducido (o cadena vacía). */
    public String getErrorMessage() {
        load();
        return error == null ? "" : Faces.msg(error.getMessageKey());
    }

    /** Soles -> dólares con el tipo de cambio vigente (0 si no hay dato). */
    public double usd(double soles) {
        load();
        return rate == null ? 0 : rate.toUsd(soles);
    }
}
