package com.utp.web.bean;

import com.utp.model.dto.SaleDTO;
import com.utp.web.util.Facades;
import com.utp.web.util.Faces;
import jakarta.annotation.PostConstruct;
import jakarta.faces.view.ViewScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * Pedidos: pagos pendientes de validar (RN08) + historial. Lo usan el ADMIN y el
 * EMPLEADO. Aprobar el pago dispara la entrega automática de perfiles (RN09);
 * rechazarlo cancela la venta y devuelve el stock.
 */
@Named
@ViewScoped
public class OrdersBean implements Serializable {

    @Inject
    private AuthBean auth;

    private List<SaleDTO> pending = new ArrayList<>();
    private List<SaleDTO> history = new ArrayList<>();

    @PostConstruct
    public void init() {
        reload();
    }

    private void reload() {
        try {
            pending = new ArrayList<>(Facades.admin().getOrderTry());
            history = new ArrayList<>(auth.isAdmin()
                    ? Facades.admin().getProcessedSales()
                    : Facades.admin().getSalesForEmployee(auth.getUserId()));
        } catch (RuntimeException e) {
            Faces.error("orders.error.load");
        }
    }

    public String validate(SaleDTO sale, String result) {
        if (sale == null || sale.getIdPay() <= 0) {
            Faces.error("orders.error.nopay");
            return null;
        }
        boolean ok;
        try {
            ok = Facades.admin().validatePaymentAndShip(sale.getIdPay(), sale.getIdSale(), auth.getUserId(), result);
        } catch (RuntimeException e) {
            ok = false;
        }
        if (ok) {
            Faces.info("aprobado".equals(result) ? "orders.approved" : "orders.rejected", sale.getSaleNumber());
        } else {
            Faces.error("orders.error.validate");
        }
        reload();
        return null;
    }

    public String retryDelivery(SaleDTO sale) {
        if (sale == null || sale.getIdSale() <= 0 || sale.getSalesStatus() == null || !"en_proceso".equals(sale.getSalesStatus().name())
                || sale.getPayStatus() == null || !"aprobado".equals(sale.getPayStatus().name())) { Faces.error("orders.error.validate"); return null; }
        boolean ok;
        try { ok = Facades.admin().retryAutomaticDelivery(sale.getIdSale(), auth.getUserId()); } catch (RuntimeException e) { ok = false; }
        Faces.info(ok ? "orders.delivery.retry.done" : "orders.delivery.retry.pending"); reload(); return null;
    }

    public String completeService(SaleDTO sale) {
        if (sale == null || sale.getIdSale() <= 0) return null;
        boolean completed;
        try {
            completed = Facades.admin().completeManualService(sale.getIdSale(), auth.getUserId());
        } catch (RuntimeException e) {
            completed = false;
        }
        Faces.info(completed ? "orders.service.completed" : "orders.error.service");
        reload();
        return null;
    }

    public List<SaleDTO> getPending() { return pending; }
    public List<SaleDTO> getHistory() { return history; }
}
