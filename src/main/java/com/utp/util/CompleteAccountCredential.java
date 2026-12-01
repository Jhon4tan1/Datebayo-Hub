package com.utp.util;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/** Encodes account email/password together before the complete value is AES-GCM encrypted at rest. */
public final class CompleteAccountCredential {
    private static final String PREFIX = "DHB1:";

    private CompleteAccountCredential() { }

    public static String pack(String email, String password) {
        if (email == null || password == null) throw new IllegalArgumentException("Account credentials are required");
        String cleanEmail = email.trim();
        if (cleanEmail.isBlank() || password.isBlank() || cleanEmail.length() > 254 || password.length() > 400
                || cleanEmail.indexOf('\n') >= 0 || cleanEmail.indexOf('\r') >= 0
                || password.indexOf('\n') >= 0 || password.indexOf('\r') >= 0) {
            throw new IllegalArgumentException("Account credentials have an invalid format");
        }
        Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
        return PREFIX + encoder.encodeToString(cleanEmail.getBytes(StandardCharsets.UTF_8)) + "."
                + encoder.encodeToString(password.getBytes(StandardCharsets.UTF_8));
    }

    public static Parts unpack(String value) {
        if (value == null || !value.startsWith(PREFIX)) return null;
        int separator = value.indexOf('.', PREFIX.length());
        if (separator < 0 || separator == value.length() - 1) return null;
        try {
            Base64.Decoder decoder = Base64.getUrlDecoder();
            String email = new String(decoder.decode(value.substring(PREFIX.length(), separator)), StandardCharsets.UTF_8);
            String password = new String(decoder.decode(value.substring(separator + 1)), StandardCharsets.UTF_8);
            if (email.isBlank() || password.isBlank()) return null;
            return new Parts(email, password);
        } catch (IllegalArgumentException invalidEncoding) {
            return null;
        }
    }

    public record Parts(String email, String password) { }
}
