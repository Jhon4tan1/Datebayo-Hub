package com.utp.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.utp.config.AppConfig;

import java.io.Serializable;
import java.time.Duration;
import java.time.Instant;

/**
 * Tipo de cambio USD -> PEN desde una API REST pública (ExchangeRate-API, sin token):
 *   GET https://open.er-api.com/v6/latest/USD
 *   { "result":"success", "time_last_update_utc":"...", "rates": { "PEN": 3.4, ... } }
 *
 * - Cachea el resultado por un día, ya que el proveedor actualiza su tasa diariamente.
 * - Si la API falla pero hay un valor previo, devuelve ese valor marcado como "stale".
 * - Si falla sin valor previo, evita reintentar durante 30 s (para no frenar las páginas).
 */
public class ExchangeRateService {

    /** Resultado de la consulta. */
    public static final class Rate implements Serializable {
        private final double usdToPen;
        private final String updatedUtc;
        private final boolean stale;

        Rate(double usdToPen, String updatedUtc, boolean stale) {
            this.usdToPen = usdToPen;
            this.updatedUtc = updatedUtc;
            this.stale = stale;
        }

        public double getUsdToPen() { return usdToPen; }
        public String getUpdatedUtc() { return updatedUtc; }
        /** true si la API no respondió y se muestra el último valor conocido. */
        public boolean isStale() { return stale; }

        /** Convierte soles a dólares. */
        public double toUsd(double soles) { return soles / usdToPen; }
    }

    private static final ExchangeRateService INSTANCE = new ExchangeRateService();
    private static final Duration RETRY_AFTER_ERROR = Duration.ofSeconds(30);

    public static ExchangeRateService getInstance() { return INSTANCE; }

    private Rate cached;
    private Instant cachedAt;
    private ApiException lastError;
    private Instant lastErrorAt;

    public synchronized Rate getUsdPen() throws ApiException {
        Instant now = Instant.now();
        Duration ttl = Duration.ofMinutes(AppConfig.getInt("datebayo.api.fx.cache.minutes", 1440));

        if (cached != null && cachedAt != null && Duration.between(cachedAt, now).compareTo(ttl) < 0) {
            return cached;
        }
        if (lastError != null && lastErrorAt != null
                && Duration.between(lastErrorAt, now).compareTo(RETRY_AFTER_ERROR) < 0) {
            return fallback(lastError);
        }
        try {
            Rate fresh = fetch();
            cached = fresh;
            cachedAt = now;
            lastError = null;
            lastErrorAt = null;
            return fresh;
        } catch (ApiException e) {
            lastError = e;
            lastErrorAt = now;
            return fallback(e);
        }
    }

    private Rate fallback(ApiException e) throws ApiException {
        if (cached != null) {
            return new Rate(cached.usdToPen, cached.updatedUtc, true);
        }
        throw e;
    }

    private Rate fetch() throws ApiException {
        String url = AppConfig.get("datebayo.api.fx.url", "https://open.er-api.com/v6/latest/USD");
        int timeout = AppConfig.getInt("datebayo.api.timeout.seconds", 6);
        JsonNode json = HttpJson.get(url, null, timeout);

        if (!"success".equalsIgnoreCase(json.path("result").asText())) {
            throw new ApiException(ApiException.Kind.BAD_RESPONSE, "La API no devolvió 'success'");
        }
        JsonNode pen = json.path("rates").path("PEN");
        if (!pen.isNumber() || pen.asDouble() <= 0) {
            throw new ApiException(ApiException.Kind.NOT_FOUND, "La API no trae la cotización PEN");
        }
        return new Rate(pen.asDouble(), json.path("time_last_update_utc").asText(""), false);
    }

    /** Solo para pruebas: limpia el caché. */
    synchronized void reset() {
        cached = null; cachedAt = null; lastError = null; lastErrorAt = null;
    }
}
