package com.utp.service;

/**
 * Error controlado al consumir una API REST. Cada tipo ({@link Kind}) tiene una
 * clave de mensaje en los Resource Bundles (api.error.*), así el usuario ve el
 * error en el idioma activo y no un stacktrace.
 */
public class ApiException extends Exception {

    public enum Kind {
        NO_CONNECTION,   // sin internet / host inalcanzable
        TIMEOUT,         // la API tardó demasiado
        NOT_FOUND,       // dato no encontrado (DNI inexistente, etc.)
        INVALID_INPUT,   // dato mal formado
        UNAUTHORIZED,    // token inválido o vencido
        RATE_LIMIT,      // se superó el límite de consultas
        SERVER_ERROR,    // la API respondió 5xx
        BAD_RESPONSE     // JSON inesperado
    }

    private final Kind kind;

    public ApiException(Kind kind, String detail) {
        super(detail);
        this.kind = kind;
    }

    public ApiException(Kind kind, String detail, Throwable cause) {
        super(detail, cause);
        this.kind = kind;
    }

    public Kind getKind() {
        return kind;
    }

    /** Clave del Resource Bundle para mostrar el error al usuario. */
    public String getMessageKey() {
        return "api.error." + kind.name().toLowerCase();
    }
}
