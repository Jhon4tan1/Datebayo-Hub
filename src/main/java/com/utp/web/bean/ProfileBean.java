package com.utp.web.bean;

import com.utp.model.dto.CredentialDeliveredDTO;
import com.utp.model.entity.SaleEntity;
import com.utp.web.util.Facades;
import com.utp.web.util.Faces;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;

import java.util.Collections;
import java.util.List;

/** Perfil del cliente: credenciales entregadas e historial de compras. */
@Named
@RequestScoped
public class ProfileBean {

    @Inject
    private AuthBean auth;

    private List<SaleEntity> purchases;
    private List<CredentialDeliveredDTO> credentials;

    public List<SaleEntity> getPurchases() {
        if (purchases == null) {
            try {
                purchases = Facades.purchases().viewPurchaseHistory(auth.getUserId());
            } catch (RuntimeException e) {
                Faces.error("profile.error.load");
                purchases = Collections.emptyList();
            }
        }
        return purchases;
    }

    public String cancelPending(SaleEntity sale) {
        if (sale == null || auth == null || !auth.isClient() || sale.getIdClient() != auth.getUserId()) { Faces.error("login.error.credentials"); return null; }
        boolean cancelled = Facades.purchases().cancelPendingSale(sale.getIdSale(), auth.getUserId());
        if (cancelled) { Faces.info("profile.order.cancelled"); purchases = null; } else Faces.error("profile.order.cancel.error");
        return null;
    }

    public List<CredentialDeliveredDTO> getCredentials() {
        if (credentials == null) {
            try {
                credentials = Facades.admin().getCredentialsByClient(auth.getUserId());
            } catch (RuntimeException e) {
                credentials = Collections.emptyList();
            }
        }
        return credentials;
    }
}
