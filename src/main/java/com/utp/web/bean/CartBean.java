package com.utp.web.bean;

import com.utp.model.dto.CartDTO;
import com.utp.model.dto.CuponDTO;
import com.utp.model.dto.ProductCatalogDTO;
import com.utp.model.dto.ShoppingCartItemDTO;
import com.utp.web.util.Facades;
import com.utp.web.util.Faces;
import jakarta.enterprise.context.SessionScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;

import java.io.Serializable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Carrito de compras (scope de sesión: sobrevive entre páginas).
 * Mejoras sobre el APF2: precio y stock se leen de la BD (no de campos ocultos
 * del navegador), productos repetidos suben la cantidad y el cupón SÍ descuenta.
 */
@Named
@SessionScoped
public class CartBean implements Serializable {

    private final CartDTO cart = new CartDTO();
    private final Map<Integer, Boolean> needsData = new HashMap<>();
    @Inject
    private AuthBean auth;
    private CuponDTO coupon;
    private String couponCode;

    // ---------- acciones ----------
    public String add(int idProduct) {
        ProductCatalogDTO p;
        try {
            p = Facades.store().showProductDetail(idProduct);
        } catch (RuntimeException e) {
            Faces.error("cart.error.generic");
            return null;
        }
        if (p == null) {
            Faces.error("product.notfound");
            return null;
        }
        if (!p.isPurchasable()) {
            Faces.warn("store.stock.review");
            return null;
        }
        ShoppingCartItemDTO existing = find(idProduct);
        int wanted = (existing == null ? 0 : existing.getQuantity()) + 1;
        if (wanted > p.getSellableStockAvailable()) {
            Faces.warn("cart.error.stock", p.getName());
            return null;
        }
        if (existing == null) {
            ShoppingCartItemDTO item = new ShoppingCartItemDTO(p.getIdProduct(), null, p.getName(), p.getPrice(), 1);
            item.setRequiresCustomerData(p.isRequiresCustomerData());
            item.setProductTypeCode(p.getProductTypeCode());
            cart.addItemShoppingCart(item);
            needsData.put(p.getIdProduct(), p.isRequiresCustomerData());
        } else {
            existing.setQuantity(wanted);
        }
        Faces.info("cart.added", p.getName());
        return null;
    }

    /** +1 / -1 desde la tabla del carrito. */
    public String change(int idProduct, int delta) {
        ShoppingCartItemDTO item = find(idProduct);
        if (item == null) return null;
        int q = item.getQuantity() + delta;
        if (q <= 0) {
            return remove(idProduct);
        }
        ProductCatalogDTO p = Facades.store().showProductDetail(idProduct);
        if (p == null || !p.isPurchasable() || q > p.getSellableStockAvailable()) {
            Faces.warn("cart.error.stock", item.getName());
            return null;
        }
        item.setQuantity(q);
        return null;
    }

    public String remove(int idProduct) {
        cart.deleteItemShoppingCart(idProduct);
        needsData.remove(idProduct);
        if (cart.getItems().isEmpty()) coupon = null;
        return null;
    }

    /** RN12 aplicado: valida el cupón contra la BD (activo, vigente y con usos disponibles). */
    public String applyCoupon() {
        CuponDTO c = couponCode == null || couponCode.isBlank()
                ? null : Facades.purchases().findValidCoupon(couponCode, auth.getUserId());
        if (c == null) {
            coupon = null;
            Faces.error("cart.coupon.invalid", couponCode == null ? "" : couponCode.trim());
        } else if (getSubtotal() < c.getMontoMinimo()) {
            coupon = null;
            Faces.error("cart.coupon.minimum", c.getMontoMinimo());
        } else {
            coupon = c;
            Faces.info("cart.coupon.applied", c.getCodigo(), (int) c.getPorcentajeDescuento());
        }
        return null;
    }

    public String removeCoupon() {
        coupon = null;
        couponCode = null;
        return null;
    }

    public void clear() {
        cart.setItems(new java.util.ArrayList<>());
        needsData.clear();
        coupon = null;
        couponCode = null;
    }

    // ---------- consultas para la vista ----------
    private ShoppingCartItemDTO find(int idProduct) {
        for (ShoppingCartItemDTO i : cart.getItems()) {
            if (i.getIdProduct() == idProduct) return i;
        }
        return null;
    }

    public List<ShoppingCartItemDTO> getItems() { return cart.getItems(); }

    public boolean isEmptyCart() { return cart.getItems().isEmpty(); }

    /** Cantidad total de unidades (insignia del menú). */
    public int getCount() {
        int n = 0;
        for (ShoppingCartItemDTO i : cart.getItems()) n += i.getQuantity();
        return n;
    }

    public double getSubtotal() { return cart.getTotal(); }

    public double getDiscount() {
        if (coupon == null) return 0;
        if ("monto_fijo".equals(coupon.getTipoDescuento())) {
            double fixed = coupon.getMontoDescuento();
            if (coupon.getDescuentoMaximo() != null) fixed = Math.min(fixed, coupon.getDescuentoMaximo());
            return Math.min(fixed, getSubtotal());
        }
        double value = Math.round(getSubtotal() * coupon.getPorcentajeDescuento()) / 100.0;
        return coupon.getDescuentoMaximo() == null ? value : Math.min(value, coupon.getDescuentoMaximo());
    }

    public double getTotal() { return getSubtotal() - getDiscount(); }

    /** true si algún producto del carrito pide un dato del cliente (p. ej. ID de jugador). */
    public boolean isRequiresExtraData() {
        return needsData.containsValue(Boolean.TRUE);
    }

    public boolean requiresExtraData(int productId) {
        return Boolean.TRUE.equals(needsData.get(productId));
    }

    public CartDTO getCart() { return cart; }
    public CuponDTO getCoupon() { return coupon; }
    public String getCouponCode() { return couponCode; }
    public void setCouponCode(String couponCode) { this.couponCode = couponCode; }
}
