package com.utp.model.dto;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProductCatalogDTOTest {
    private ProductCatalogDTO product(int stock, boolean demo, boolean verified) {
        return new ProductCatalogDTO(1, "demo", "test", "category", "RECARGA",
                "GAMING_TOPUP", 10, "/resources/images/products/dh-21.svg", stock,
                true, demo, verified, true, false, null, null);
    }

    @Test
    void requiresStockAndVerifiedSupplyOrDemoFlag() {
        assertFalse(product(0, true, false).isPurchasable());
        assertFalse(product(3, false, false).isPurchasable());
        assertTrue(product(3, true, false).isPurchasable());
        assertTrue(product(3, false, true).isPurchasable());
    }

    @Test
    void explicitlyIdentifiedDemoUnitsCanBePurchasedWithoutVerifyingCommercialSupply() {
        ProductCatalogDTO demoStock = new ProductCatalogDTO(2, "fake", "description", "category", "SUSCRIPCION",
                "STREAMING_ENTERTAINMENT", 9.0, "/fake.svg", 3, 2, false,
                false, false, true, false, "1 mes", "demo only");
        assertTrue(demoStock.isPurchasable());
        assertEquals(2, demoStock.getSellableStockAvailable());
        assertEquals(3, demoStock.getStockAvailable(), "physical stock remains separate from the safe demo-sale count");

        ProductCatalogDTO unverifiedManualStock = new ProductCatalogDTO(3, "manual", "description", "category", "SUSCRIPCION",
                "STREAMING_ENTERTAINMENT", 9.0, "/fake.svg", 3, 0, false,
                false, false, true, false, "1 mes", "manual stock");
        assertFalse(unverifiedManualStock.isPurchasable());
        assertEquals(0, unverifiedManualStock.getSellableStockAvailable());
    }
}
