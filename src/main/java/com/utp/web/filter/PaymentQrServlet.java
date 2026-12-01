package com.utp.web.filter;

import com.utp.config.AppConfig;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Sirve únicamente QR de pago validados, con nombre aleatorio fuera del web root. */
@WebServlet(name="PaymentQrServlet",urlPatterns="/payment-qr/*")
public class PaymentQrServlet extends HttpServlet {
    @Override protected void doGet(HttpServletRequest req,HttpServletResponse resp)throws IOException{
        String name=req.getPathInfo()==null?"":req.getPathInfo().substring(1);
        if(!name.matches("[0-9a-f-]{36}\\.(png|jpg)")){resp.sendError(400);return;}
        Path root=AppConfig.uploadsDir().resolve("payment-qr").toAbsolutePath().normalize();
        Path file=root.resolve(name).normalize();
        if(!file.startsWith(root)||!Files.isRegularFile(file)){resp.sendError(404);return;}
        resp.setContentType(name.endsWith(".png")?"image/png":"image/jpeg");
        resp.setHeader("X-Content-Type-Options","nosniff");
        resp.setHeader("Cache-Control","public, max-age=3600");
        resp.setContentLengthLong(Files.size(file));
        try(var out=resp.getOutputStream()){Files.copy(file,out);}
    }
}