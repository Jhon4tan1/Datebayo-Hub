package com.utp.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.Map;

/**
 * Cliente HTTP mínimo: hace un GET, valida el código de estado y devuelve el JSON
 * ya parseado. Traduce cualquier fallo (sin red, timeout, 401, 404, 5xx, JSON roto)
 * a una {@link ApiException} con un tipo claro.
 */
final class HttpJson {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private HttpJson() { }

    static JsonNode get(String url, Map<String, String> headers, int timeoutSeconds) throws ApiException {
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(timeoutSeconds))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        HttpRequest.Builder rb;
        try {
            rb = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(timeoutSeconds))
                    .header("Accept", "application/json")
                    .GET();
        } catch (IllegalArgumentException e) {
            throw new ApiException(ApiException.Kind.INVALID_INPUT, "URL inválida: " + url, e);
        }
        if (headers != null) headers.forEach(rb::header);

        HttpResponse<String> resp;
        try {
            resp = client.send(rb.build(), HttpResponse.BodyHandlers.ofString());
        } catch (HttpTimeoutException e) { // incluye HttpConnectTimeoutException
            throw new ApiException(ApiException.Kind.TIMEOUT, "Tiempo de espera agotado", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiException(ApiException.Kind.NO_CONNECTION, "Consulta interrumpida", e);
        } catch (IOException e) { // ConnectException, UnknownHostException, SSL, etc.
            throw new ApiException(ApiException.Kind.NO_CONNECTION, "Sin conexión: " + e.getMessage(), e);
        }

        int status = resp.statusCode();
        if (status == 200) {
            try {
                JsonNode json = MAPPER.readTree(resp.body());
                if (json == null || json.isMissingNode() || json.isNull()) {
                    throw new ApiException(ApiException.Kind.BAD_RESPONSE, "Respuesta vacía");
                }
                return json;
            } catch (JsonProcessingException e) {
                throw new ApiException(ApiException.Kind.BAD_RESPONSE, "JSON no válido", e);
            }
        }
        ApiException.Kind kind;
        if (status == 400 || status == 422) kind = ApiException.Kind.INVALID_INPUT;
        else if (status == 401 || status == 403) kind = ApiException.Kind.UNAUTHORIZED;
        else if (status == 404) kind = ApiException.Kind.NOT_FOUND;
        else if (status == 429) kind = ApiException.Kind.RATE_LIMIT;
        else kind = ApiException.Kind.SERVER_ERROR;
        throw new ApiException(kind, "HTTP " + status);
    }
}
