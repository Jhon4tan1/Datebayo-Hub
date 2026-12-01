package com.utp.web.bean;

import com.utp.config.AppConfig;
import com.utp.model.dto.CuponDTO;
import com.utp.model.dto.PaymentMethodConfig;
import com.utp.model.dto.ShoppingCartItemDTO;
import com.utp.model.entity.PayEntity;
import com.utp.model.entity.VoucherPayEntity;
import com.utp.persistence.dao.PaymentConfigDAO;
import com.utp.util.SecureImage;
import com.utp.web.util.Facades;
import com.utp.web.util.Faces;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.servlet.http.Part;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

/** Checkout con destinos configurables, validación real del comprobante y montos autoritativos en PostgreSQL. */
@Named
@RequestScoped
public class CheckoutBean {
    private static final long MAX_BYTES = SecureImage.MAX_BYTES;
    private final PaymentConfigDAO paymentConfigDAO = new PaymentConfigDAO();
    @Inject private CartBean cartBean;
    @Inject private AuthBean auth;
    private List<PaymentMethodConfig> paymentMethods = List.of();
    private String paymentMethod;
    private String transactionReference;
    private Part voucher;

    @PostConstruct
    public void init() {
        try {
            paymentMethods = paymentConfigDAO.listForCheckout();
            if (!paymentMethods.isEmpty()) paymentMethod = paymentMethods.get(0).getMethod();
        } catch (RuntimeException e) {
            paymentMethods = List.of();
            Faces.error("checkout.error.methods");
        }
    }

    public PaymentMethodConfig getSelectedMethod() {
        if (paymentMethod == null) return null;
        return paymentMethods.stream().filter(m -> paymentMethod.equals(m.getMethod())).findFirst().orElse(null);
    }

    public double getPaymentAmount() { return cartBean == null ? 0 : cartBean.getTotal(); }

    public String confirm() {
        if (auth == null || !auth.isClient()) { Faces.error("login.error.credentials"); return null; }
        if (cartBean.isEmptyCart()) { Faces.error("checkout.error.empty"); return null; }
        PaymentMethodConfig selected = paymentConfigDAO.find(paymentMethod);
        if (selected == null || !selected.isReadyForCheckout()
                || paymentMethods.stream().noneMatch(m -> paymentMethod.equals(m.getMethod()))) {
            Faces.error("checkout.error.method.unavailable");
            return null;
        }
        if (transactionReference == null || !transactionReference.trim().matches("[A-Za-z0-9._/-]{3,80}")) {
            Faces.error("checkout.error.reference");
            return null;
        }
        if (voucher == null || voucher.getSize() <= 0) { Faces.error("checkout.error.voucher.required"); return null; }
        if (voucher.getSize() > MAX_BYTES) { Faces.error("checkout.error.voucher.size"); return null; }

        byte[] imageBytes;
        SecureImage.Verified image;
        try {
            try (var input = voucher.getInputStream()) { imageBytes = input.readNBytes((int) MAX_BYTES + 1); }
            image = SecureImage.verify(imageBytes);
        } catch (IOException | RuntimeException e) {
            Faces.error("checkout.error.voucher.type");
            return null;
        }

        for (ShoppingCartItemDTO item : cartBean.getItems()) {
            if (!cartBean.requiresExtraData(item.getIdProduct())) continue;
            if ("RECARGA".equalsIgnoreCase(item.getProductTypeCode())) {
                if (item.getPlayerId() == null || !item.getPlayerId().matches("[A-Za-z0-9_-]{3,40}")
                        || item.getGameServer() == null || item.getGameServer().isBlank()
                        || item.getGameServer().length() > 80) {
                    Faces.error("checkout.error.extra");
                    return null;
                }
            } else if (item.getServiceData() == null || item.getServiceData().isBlank()
                    || item.getServiceData().length() > 250) {
                Faces.error("checkout.error.extra");
                return null;
            }
        }

        Integer couponId = null;
        double discount = 0;
        if (cartBean.getCoupon() != null) {
            CuponDTO current = Facades.purchases().findValidCoupon(cartBean.getCoupon().getCodigo(), auth.getUserId());
            if (current == null || cartBean.getSubtotal() < current.getMontoMinimo()) {
                cartBean.removeCoupon();
                Faces.error("checkout.error.coupon");
                return null;
            }
            couponId = current.getIdCupon();
            discount = cartBean.getDiscount();
        }

        Path saved;
        try { saved = saveVoucher(imageBytes, image); }
        catch (IOException | RuntimeException e) { Faces.error("checkout.error.voucher.save"); return null; }

        PayEntity pay = new PayEntity();
        pay.setPaymentMethod(selected.getMethod());
        pay.setAmount(cartBean.getTotal()); // solo presentación; PurchaseDAO recalcula los importes desde PostgreSQL.
        pay.setTransactionReference(transactionReference.trim());
        VoucherPayEntity proof = new VoucherPayEntity();
        proof.setFileName(saved.getFileName().toString());
        proof.setFileUrl("/comprobantes/" + saved.getFileName());
        proof.setMimeType(image.mimeType());
        try { proof.setSha256(sha256(imageBytes)); }
        catch (Exception e) {
            try { Files.deleteIfExists(saved); } catch (IOException ignored) { }
            Faces.error("checkout.error.failed");
            return null;
        }

        boolean ok;
        try {
            ok = Facades.purchases().makePurchase(auth.getUserId(), cartBean.getCart(), pay, proof, discount, couponId);
        } catch (RuntimeException e) { ok = false; }
        if (!ok) {
            try { Files.deleteIfExists(saved); } catch (IOException ignored) { }
            Faces.error("checkout.error.failed");
            return null;
        }
        cartBean.clear();
        Faces.info("checkout.success");
        Faces.keepMessages();
        return Faces.redirect("/cliente/perfil");
    }

    private Path saveVoucher(byte[] bytes, SecureImage.Verified image) throws IOException {
        Path root = AppConfig.uploadsDir().toAbsolutePath().normalize();
        Files.createDirectories(root);
        String name = "voucher_" + auth.getUserId() + "_" + UUID.randomUUID() + image.extension();
        Path target = root.resolve(name).normalize();
        if (!target.startsWith(root)) throw new IOException("Invalid receipt path");
        Files.write(target, bytes, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        return target;
    }

    private static String sha256(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    public List<PaymentMethodConfig> getPaymentMethods() { return paymentMethods; }
    public String getPaymentMethod() { return paymentMethod; }
    public void setPaymentMethod(String paymentMethod) { this.paymentMethod = paymentMethod; }
    public String getTransactionReference() { return transactionReference; }
    public void setTransactionReference(String transactionReference) { this.transactionReference = transactionReference; }
    public Part getVoucher() { return voucher; }
    public void setVoucher(Part voucher) { this.voucher = voucher; }
}