package com.utp.web.filter;

import com.utp.config.AppConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Public read-only endpoint for validated raster product images. */
@WebServlet(name = "ProductImageServlet", urlPatterns = "/product-image/*")
public class ProductImageServlet extends HttpServlet {
    @Override protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        String name = request.getPathInfo();
        if (name == null || !name.matches("/[0-9a-f]{32}\\.(png|jpg|webp)")) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND); return;
        }
        Path root = AppConfig.uploadsDir().toAbsolutePath().normalize().resolve("products").normalize();
        Path file = root.resolve(name.substring(1)).normalize();
        if (!file.startsWith(root) || !Files.isRegularFile(file)) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND); return;
        }
        String extension = name.substring(name.lastIndexOf('.') + 1);
        response.setContentType(switch (extension) { case "png" -> "image/png"; case "jpg" -> "image/jpeg"; default -> "image/webp"; });
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Cache-Control", "public, max-age=86400");
        response.setContentLengthLong(Files.size(file));
        try (var in = Files.newInputStream(file); var out = response.getOutputStream()) { in.transferTo(out); }
    }
}
