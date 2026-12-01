package com.utp.service;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CouponDiscountPolicyTest {
    @Test
    void calculatesPercentageAndRoundsToCents() {
        assertEquals(new BigDecimal("3.34"), CouponDiscountPolicy.calculate(
                new BigDecimal("33.35"), new BigDecimal("10"), BigDecimal.ZERO, null));
    }

    @Test
    void appliesMaximumDiscountCap() {
        assertEquals(new BigDecimal("5.00"), CouponDiscountPolicy.calculate(
                new BigDecimal("100.00"), new BigDecimal("20"), new BigDecimal("50"), new BigDecimal("5.00")));
    }

    @Test
    void rejectsSubtotalBelowMinimum() {
        assertThrows(IllegalArgumentException.class, () -> CouponDiscountPolicy.calculate(
                new BigDecimal("49.99"), new BigDecimal("10"), new BigDecimal("50"), null));
    }

    @Test
    void rejectsInvalidPercentage() {
        assertThrows(IllegalArgumentException.class, () -> CouponDiscountPolicy.calculate(
                new BigDecimal("20"), new BigDecimal("101"), BigDecimal.ZERO, null));
    }

    @Test
    void appliesFixedAmountUpToSubtotalAndRespectsMaximumCap() {
        assertEquals(new BigDecimal("12.00"), CouponDiscountPolicy.calculateFixed(
                new BigDecimal("20.00"), new BigDecimal("15.00"), BigDecimal.ZERO,
                new BigDecimal("12.00")));
        assertEquals(new BigDecimal("5.00"), CouponDiscountPolicy.calculateFixed(
                new BigDecimal("5.00"), new BigDecimal("10.00"), BigDecimal.ZERO, null));
    }

    @Test
    void rejectsFixedDiscountWhenMinimumIsNotMet() {
        assertThrows(IllegalArgumentException.class, () -> CouponDiscountPolicy.calculateFixed(
                new BigDecimal("49.99"), new BigDecimal("5.00"), new BigDecimal("50.00"), null));
    }
}
