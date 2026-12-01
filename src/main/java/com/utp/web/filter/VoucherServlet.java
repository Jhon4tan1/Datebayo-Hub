package com.utp.web.filter;

import com.utp.config.AppConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Entrega las imágenes de los comprobantes de pago guardadas FUERA de la
 * aplicación. El AuthFilter ya restringe la ruta a ADMIN y EMPLEADO.
 * Ejemplo: /comprobantes/voucher_3_1763830000000.jpg
 */
@WebServlet(name = "VoucherServlet", urlPatterns = "/comprobantes/*")
public class VoucherServlet extends HttpServlet {

    private static final String DEMO_PROOF = "DEMO_DATA_NO_PAGO_REAL.html";

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        String name = req.getPathInfo() == null ? "" : req.getPathInfo().substring(1);
        // anti path-traversal: solo un nombre de archivo simple
        if (name.isEmpty() || name.contains("/") || name.contains("\\") || name.contains("..")) {
            resp.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        if (DEMO_PROOF.equals(name)) {
            // This shared placeholder is deliberately not a receipt or proof of a real transfer.
            resp.setContentType("text/html; charset=UTF-8");
            resp.setHeader("X-Content-Type-Options", "nosniff");
            resp.setHeader("Cache-Control", "private, no-store, max-age=0");
            resp.setHeader("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'; base-uri 'none'; frame-ancestors 'none'");
            resp.getWriter().write("<!doctype html><html lang=\"es\"><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><title>Comprobante de demostración</title>"
                    + "<style>body{margin:0;background:#0b0e15;color:#f4f6ff;font:16px system-ui;display:grid;min-height:100vh;place-items:center}.card{max-width:680px;margin:24px;padding:36px;border:1px solid #394056;border-radius:20px;background:#141926}h1{color:#a99aff}strong{color:#ffcf70}.mark{font-size:12px;letter-spacing:.18em;color:#78dcf0}</style>"
                    + "<main class=\"card\"><div class=\"mark\">DATEBAYO HUB · DEMO_DATA</div><h1>Comprobante de demostración</h1>"
                    + "<p><strong>No se realizó, recibió ni validó ningún pago o transferencia.</strong></p>"
                    + "<p>Este archivo es ficticio y solo sirve para mostrar la pantalla de revisión de pedidos. No es un comprobante bancario.</p></main></html>");
            return;
        }
        Path file = AppConfig.uploadsDir().resolve(name).normalize();
        if (!file.startsWith(AppConfig.uploadsDir().normalize()) || !Files.isRegularFile(file)) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        String lower = name.toLowerCase(Locale.ROOT);
        resp.setContentType(lower.endsWith(".png") ? "image/png" : lower.endsWith(".webp") ? "image/webp" : "image/jpeg");
        resp.setHeader("X-Content-Type-Options", "nosniff");
        resp.setContentLengthLong(Files.size(file));
        try (OutputStream out = resp.getOutputStream()) {
            Files.copy(file, out);
        }
    }
}
