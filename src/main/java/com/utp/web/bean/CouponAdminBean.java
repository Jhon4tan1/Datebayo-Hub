package com.utp.web.bean;

import com.utp.model.dto.CampaniaDTO;
import com.utp.model.dto.CuponDTO;
import com.utp.web.util.Facades;
import com.utp.web.util.Faces;
import jakarta.annotation.PostConstruct;
import jakarta.faces.view.ViewScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/** Campañas de descuento (RN11) y cupones (RN12): CRUD para el ADMIN. */
@Named
@ViewScoped
public class CouponAdminBean implements Serializable {

    @Inject
    private AuthBean auth;

    private List<CampaniaDTO> campaigns = new ArrayList<>();
    private List<CuponDTO> coupons = new ArrayList<>();

    // formulario de campaña
    private int campaignId;
    private String campaignName;
    private Double campaignPercent;
    private Double campaignValue;
    private String campaignType = "porcentaje";
    private java.time.LocalDate campaignStart = java.time.LocalDate.now();
    private java.time.LocalDate campaignEnd = java.time.LocalDate.now().plusDays(30);
    private String campaignState = "activa";

    // formulario de cupón
    private int couponId;
    private Integer couponCampaignId;
    private String couponCode;
    private Integer couponLimit;
    private Integer couponPerCustomerLimit;
    private String couponState = "activo";

    @PostConstruct
    public void init() {
        reload();
    }

    private void reload() {
        try {
            campaigns = Facades.admin().listarCampanias();
            coupons = Facades.admin().listarCupones();
        } catch (RuntimeException e) {
            Faces.error("coupon.error.save");
        }
    }

    // ---------- campañas ----------
    public String saveCampaign() {
        Double amount = "porcentaje".equals(campaignType) ? campaignPercent : campaignValue;
        if (campaignName == null || campaignName.isBlank() || amount == null || amount <= 0
                || ("porcentaje".equals(campaignType) && amount > 100)
                || campaignStart == null || campaignEnd == null || !campaignEnd.isAfter(campaignStart)) {
            Faces.error("campaign.error.fields");
            return null;
        }
        boolean ok = Facades.admin().saveCampaign(campaignName.trim(), campaignType, amount,
                campaignStart, campaignEnd, campaignState, auth.getUserId(), campaignId > 0 ? campaignId : null);
        if (ok) {
            Faces.info(campaignId > 0 ? "campaign.updated" : "campaign.created", campaignName);
            clearCampaign();
            reload();
        } else {
            Faces.error("campaign.error.save");
        }
        return null;
    }

    public String editCampaign(CampaniaDTO c) {
        campaignId = c.getIdCampania();
        campaignName = c.getNombre();
        campaignPercent = c.getPorcentajeDescuento();
        campaignState = c.getEstado();
        campaignType = c.getTipoDescuento();
        campaignValue = c.getMontoDescuento();
        campaignStart = c.getFechaInicio();
        campaignEnd = c.getFechaFin();
        return null;
    }

    public String toggleCampaign(CampaniaDTO c) {
        String state = "activa".equals(c.getEstado()) ? "inactiva" : "activa";
        if (Facades.admin().setCampaignState(c.getIdCampania(), state, auth.getUserId())) {
            Faces.info("activa".equals(state) ? "campaign.activated" : "campaign.deactivated", c.getNombre());
            reload();
        } else Faces.error("campaign.error.save");
        return null;
    }

    public String deactivateCampaign(CampaniaDTO c) {
        return toggleCampaign(c);
    }

    public String removeCampaign(CampaniaDTO c) {
        String result = Facades.admin().deleteOrDeactivateCampaign(c.getIdCampania(), auth.getUserId());
        if ("deleted".equals(result)) Faces.info("campaign.deleted", c.getNombre());
        else if ("archived".equals(result)) Faces.info("campaign.archived", c.getNombre());
        else Faces.error("campaign.error.save");
        reload(); return null;
    }

    public String clearCampaign() {
        campaignId = 0; campaignName = null; campaignPercent = null; campaignValue = null;
        campaignType = "porcentaje"; campaignStart = java.time.LocalDate.now();
        campaignEnd = campaignStart.plusDays(30); campaignState = "activa";
        return null;
    }

    // ---------- cupones ----------
    public String saveCoupon() {
        boolean ok = couponId > 0
                ? Facades.admin().editarCupon(couponId, couponCode, couponLimit, couponPerCustomerLimit, couponState, auth.getUserId())
                : Facades.admin().generarCupon(couponCampaignId, couponCode, couponLimit, couponPerCustomerLimit, auth.getUserId());
        if (ok) {
            Faces.info(couponId > 0 ? "coupon.updated" : "coupon.created", couponCode.trim().toUpperCase());
            clearCoupon();
            reload();
        } else {
            Faces.error("coupon.error.save"); // p. ej. código repetido
        }
        return null;
    }

    public String editCoupon(CuponDTO c) {
        couponId = c.getIdCupon();
        couponCode = c.getCodigo();
        couponLimit = c.getLimiteUsos();
        couponPerCustomerLimit = c.getUsosPorCliente();
        couponState = c.getEstado();
        return null;
    }

    public String deactivateCoupon(CuponDTO c) {
        if (Facades.admin().eliminarCupon(c.getIdCupon())) {
            Faces.info("coupon.deactivated", c.getCodigo());
            reload();
        } else {
            Faces.error("coupon.error.save");
        }
        return null;
    }

    public String activateCoupon(CuponDTO c) {
        if (Facades.admin().editarCupon(c.getIdCupon(), c.getCodigo(), c.getLimiteUsos(),
                c.getUsosPorCliente(), "activo", auth.getUserId())) {
            Faces.info("coupon.activated", c.getCodigo()); reload();
        } else Faces.error("coupon.error.save");
        return null;
    }

    public String toggleCoupon(CuponDTO c) {
        return "inactivo".equals(c.getEstado()) ? activateCoupon(c) : deactivateCoupon(c);
    }

    public String removeCoupon(CuponDTO c) {
        String result = Facades.admin().deleteOrDeactivateCoupon(c.getIdCupon(), auth.getUserId());
        if ("deleted".equals(result)) Faces.info("coupon.deleted", c.getCodigo());
        else if ("archived".equals(result)) Faces.info("coupon.archived", c.getCodigo());
        else Faces.error("coupon.error.save");
        reload(); return null;
    }

    public String clearCoupon() {
        couponId = 0; couponCampaignId = null; couponCode = null; couponLimit = null;
        couponPerCustomerLimit = null; couponState = "activo";
        return null;
    }

    public boolean isEditingCampaign() { return campaignId > 0; }
    public boolean isEditingCoupon() { return couponId > 0; }

    public List<CampaniaDTO> getCampaigns() { return campaigns; }
    public List<CuponDTO> getCoupons() { return coupons; }
    public int getCampaignId() { return campaignId; }
    public String getCampaignName() { return campaignName; }
    public void setCampaignName(String campaignName) { this.campaignName = campaignName; }
    public Double getCampaignPercent() { return campaignPercent; }
    public void setCampaignPercent(Double campaignPercent) { this.campaignPercent = campaignPercent; }
    public Double getCampaignValue() { return campaignValue; }
    public void setCampaignValue(Double campaignValue) { this.campaignValue = campaignValue; }
    public String getCampaignType() { return campaignType; }
    public void setCampaignType(String campaignType) { this.campaignType = campaignType; }
    public java.time.LocalDate getCampaignStart() { return campaignStart; }
    public void setCampaignStart(java.time.LocalDate campaignStart) { this.campaignStart = campaignStart; }
    public java.time.LocalDate getCampaignEnd() { return campaignEnd; }
    public void setCampaignEnd(java.time.LocalDate campaignEnd) { this.campaignEnd = campaignEnd; }
    public String getCampaignState() { return campaignState; }
    public void setCampaignState(String campaignState) { this.campaignState = campaignState; }
    public int getCouponId() { return couponId; }
    public Integer getCouponCampaignId() { return couponCampaignId; }
    public void setCouponCampaignId(Integer couponCampaignId) { this.couponCampaignId = couponCampaignId; }
    public String getCouponCode() { return couponCode; }
    public void setCouponCode(String couponCode) { this.couponCode = couponCode; }
    public Integer getCouponLimit() { return couponLimit; }
    public void setCouponLimit(Integer couponLimit) { this.couponLimit = couponLimit; }
    public Integer getCouponPerCustomerLimit() { return couponPerCustomerLimit; }
    public void setCouponPerCustomerLimit(Integer limit) { this.couponPerCustomerLimit = limit; }
    public String getCouponState() { return couponState; }
    public void setCouponState(String couponState) { this.couponState = couponState; }
}
