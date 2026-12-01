package com.utp.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.*;

class HttpJsonTest {
    @Test
    void parsesJsonAndClassifiesHttpAndTransportFailures() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var executor = Executors.newCachedThreadPool();
        server.setExecutor(executor);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            if ("/delay".equals(path)) {
                try { Thread.sleep(1800); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                reply(exchange, 200, "{\"ok\":true}");
            } else if ("/missing".equals(path)) reply(exchange, 404, "{\"error\":\"not found\"}");
            else if ("/broken".equals(path)) reply(exchange, 200, "{bad json");
            else if ("/unavailable".equals(path)) reply(exchange, 503, "{\"error\":\"busy\"}");
            else reply(exchange, 200, "{\"result\":\"success\",\"rates\":{\"PEN\":3.72}}");
        });
        server.start();
        int port = server.getAddress().getPort();
        try {
            JsonNode json = HttpJson.get("http://127.0.0.1:" + port + "/ok", null, 3);
            assertEquals(3.72, json.path("rates").path("PEN").asDouble(), 0.00001);
            assertThrowsKind(ApiException.Kind.NOT_FOUND, () -> HttpJson.get("http://127.0.0.1:" + port + "/missing", null, 3));
            assertThrowsKind(ApiException.Kind.BAD_RESPONSE, () -> HttpJson.get("http://127.0.0.1:" + port + "/broken", null, 3));
            assertThrowsKind(ApiException.Kind.SERVER_ERROR, () -> HttpJson.get("http://127.0.0.1:" + port + "/unavailable", null, 3));
            assertThrowsKind(ApiException.Kind.TIMEOUT, () -> HttpJson.get("http://127.0.0.1:" + port + "/delay", null, 1));
        } finally { server.stop(0); executor.shutdownNow(); }

        int closedPort;
        try (var socket = new java.net.ServerSocket(0)) { closedPort = socket.getLocalPort(); }
        ApiException transport = assertThrows(ApiException.class,
                () -> HttpJson.get("http://127.0.0.1:" + closedPort + "/", null, 3));
        assertTrue(transport.getKind() == ApiException.Kind.NO_CONNECTION
                || transport.getKind() == ApiException.Kind.TIMEOUT,
                "closed loopback port is classified as a transport failure");
    }
    private static void reply(com.sun.net.httpserver.HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (var out = exchange.getResponseBody()) { out.write(bytes); }
    }

    private static void assertThrowsKind(ApiException.Kind expected, ThrowingCall call) {
        ApiException error = assertThrows(ApiException.class, call::run);
        assertEquals(expected, error.getKind());
    }

    @FunctionalInterface private interface ThrowingCall { void run() throws Exception; }
}