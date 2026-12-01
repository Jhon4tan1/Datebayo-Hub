package com.utp.web.bean;

import com.utp.config.AppConfig;
import com.utp.model.dto.PaymentMethodConfig;
import com.utp.persistence.dao.PaymentConfigDAO;
import com.utp.util.SecureImage;
import com.utp.web.util.Faces;
import jakarta.annotation.PostConstruct;
import jakarta.faces.view.ViewScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.servlet.http.Part;

import java.io.IOException;
import java.io.Serializable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Named
@ViewScoped
public class PaymentMethodAdminBean implements Serializable {
    private static final long serialVersionUID = 1L;
    private final PaymentConfigDAO dao = new PaymentConfigDAO();
    @Inject private AuthBean auth;
    private List<PaymentMethodConfig> methods = new ArrayList<>();
    private PaymentMethodConfig form;
    private transient Part qrUpload;

    @PostConstruct
    public void init() {
        reload();
        if (!methods.isEmpty()) form = methods.get(0).copy();
        else form = new PaymentMethodConfig();
    }

    private void reload() {
        try { methods = dao.listAll(); }
        catch (RuntimeException e) { methods = new ArrayList<>(); Faces.error("pay.admin.load.error"); }
    }

    public String edit(String method) {
        PaymentMethodConfig found = dao.find(method);
        if (found == null) { Faces.error("pay.admin.load.error"); return null; }
        form = found.copy();
        qrUpload = null;
        return null;
    }

    public String save() {
        if (auth == null || !auth.isAdmin() || form == null) {
            Faces.error("login.error.credentials");
            return null;
        }
        Path uploaded = null;
        try {
            if (qrUpload != null && qrUpload.getSize() > 0) {
                if (qrUpload.getSize() > SecureImage.MAX_BYTES) {
                    Faces.error("pay.admin.qr.size");
                    return null;
                }
                byte[] bytes;
                try (var input = qrUpload.getInputStream()) { bytes = input.readNBytes(SecureImage.MAX_BYTES + 1); }
                SecureImage.Verified image = SecureImage.verify(bytes);
                String name = UUID.randomUUID() + image.extension();
                Path root = AppConfig.uploadsDir().toAbsolutePath().normalize().resolve("payment-qr").normalize();
                Files.createDirectories(root);
                uploaded = root.resolve(name).normalize();
                if (!uploaded.startsWith(root)) throw new IOException("Invalid QR destination");
                Files.write(uploaded, bytes, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
                form.setQrPath("/payment-qr/" + name);
            }
        } catch (IOException e) {
            if (uploaded != null) try { Files.deleteIfExists(uploaded); } catch (IOException ignored) { }
            Faces.error("pay.admin.qr.invalid");
            return null;
        }

        form.setDemoMode(true);
        boolean saved = dao.save(form, auth.getUserId());
        if (!saved) {
            if (uploaded != null) try { Files.deleteIfExists(uploaded); } catch (IOException ignored) { }
            Faces.error("pay.admin.save.error");
            return null;
        }
        Faces.info("pay.admin.saved");
        qrUpload = null;
        reload();
        edit(form.getMethod());
        return null;
    }

    public List<PaymentMethodConfig> getMethods() { return methods; }
    public PaymentMethodConfig getForm() { return form; }
    public void setForm(PaymentMethodConfig form) { this.form = form; }
    public Part getQrUpload() { return qrUpload; }
    public void setQrUpload(Part qrUpload) { this.qrUpload = qrUpload; }
}