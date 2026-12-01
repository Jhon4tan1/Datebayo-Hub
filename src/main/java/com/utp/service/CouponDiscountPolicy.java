package com.utp.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Cálculo puro del descuento; la base de datos sigue validando vigencia y usos. */
public final class CouponDiscountPolicy {
    private CouponDiscountPolicy() { }

    public static BigDecimal calculate(BigDecimal subtotal, BigDecimal percentage,
                                       BigDecimal minimum, BigDecimal maximum) {
        if (subtotal == null || percentage == null || minimum == null || subtotal.signum() <= 0
                || percentage.signum() <= 0 || percentage.compareTo(new BigDecimal("100")) > 0
                || minimum.signum() < 0 || (maximum != null && maximum.signum() <= 0)) {
            throw new IllegalArgumentException("Datos de cupón fuera de rango");
        }
        if (subtotal.compareTo(minimum) < 0) throw new IllegalArgumentException("No se alcanza el mínimo de compra");
        BigDecimal discount = subtotal.multiply(percentage).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
        if (maximum != null && discount.compareTo(maximum) > 0) discount = maximum;
        if (discount.compareTo(subtotal) > 0) discount = subtotal;
        return discount.setScale(2, RoundingMode.HALF_UP);
    }

    public static BigDecimal calculateFixed(BigDecimal subtotal, BigDecimal amount,
                                            BigDecimal minimum, BigDecimal maximum) {
        if (subtotal == null || amount == null || minimum == null || subtotal.signum() < 0
                || amount.signum() <= 0 || minimum.signum() < 0) throw new IllegalArgumentException("Monto de cupón inválido");
        if (subtotal.compareTo(minimum) < 0) throw new IllegalArgumentException("El subtotal no alcanza el mínimo del cupón");
        BigDecimal discount = amount.min(subtotal);
        if (maximum != null && maximum.signum() > 0) discount = discount.min(maximum);
        return discount.setScale(2, RoundingMode.HALF_UP);
    }
}
