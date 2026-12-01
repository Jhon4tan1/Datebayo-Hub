package com.utp.model.dto;

/**
 * PATRON DTO: transporta nombre, precio, imagen, categoria y stock.
 * No contiene sentencias SQL: solo datos que necesitan las otras capas.
 */
public class ProductCatalogDTO implements java.io.Serializable {

    private final int idProduct;
    private final String name;
    private final String description;
    private final String category;
    private final String productTypeCode;
    private final String division;
    private final double price;
    private final String imageUrl;
    private final int stockAvailable;
    /** Unidades que el servidor permite comprar (demo sintético o venta verificada). */
    private final int sellableStockAvailable;
    private final boolean requiresCustomerData;
    private final boolean demoOnly;
    private final boolean saleVerified;
    private final boolean referencePrice;
    private final boolean featured;
    private final String duration;
    private final String purchaseRequirements;

    public ProductCatalogDTO(
            int idProduct,
            String name,
            String description,
            String category,
            String productTypeCode,
            String division,
            double price,
            String imageUrl,
            int stockAvailable,
            boolean requiresCustomerData,
            boolean demoOnly,
            boolean saleVerified,
            boolean referencePrice,
            boolean featured,
            String duration,
            String purchaseRequirements) {

        this(idProduct, name, description, category, productTypeCode, division, price, imageUrl,
                stockAvailable, (demoOnly || saleVerified) ? stockAvailable : 0, requiresCustomerData,
                demoOnly, saleVerified, referencePrice, featured, duration, purchaseRequirements);
    }

    public ProductCatalogDTO(
            int idProduct,
            String name,
            String description,
            String category,
            String productTypeCode,
            String division,
            double price,
            String imageUrl,
            int stockAvailable,
            int sellableStockAvailable,
            boolean requiresCustomerData,
            boolean demoOnly,
            boolean saleVerified,
            boolean referencePrice,
            boolean featured,
            String duration,
            String purchaseRequirements) {

        this.idProduct = idProduct;
        this.name = name;
        this.category = category;
        this.productTypeCode = productTypeCode;
        this.division = division;
        this.price = price;
        this.imageUrl = imageUrl;
        this.stockAvailable = stockAvailable;
        this.sellableStockAvailable = Math.max(0, sellableStockAvailable);
        this.requiresCustomerData = requiresCustomerData;
        this.demoOnly = demoOnly;
        this.saleVerified = saleVerified;
        this.referencePrice = referencePrice;
        this.featured = featured;
        this.duration = duration;
        this.purchaseRequirements = purchaseRequirements;
        this.description = description;
    }

    public int getIdProduct() {
        return idProduct;
    }

    public String getName() {
        return name;
    }

    public String getCategory() {
        return category;
    }

    public String getProductTypeCode() { return productTypeCode; }

    /** Código estable para filtrar por división. */
    public String getDivision() {
        return division == null ? "tech_software" : division.toLowerCase(java.util.Locale.ROOT);
    }

    public double getPrice() {
        return price;
    }

    public String getImageUrl() {
        return imageUrl;
    }

    public int getStockAvailable() {
        return stockAvailable;
    }

    public int getSellableStockAvailable() { return sellableStockAvailable; }

    public boolean isRequiresCustomerData() {
        return requiresCustomerData;
    }

    public String getDescription() {
        return description;
    }

    public boolean isDemoOnly() { return demoOnly; }
    public boolean isSaleVerified() { return saleVerified; }
    public boolean isReferencePrice() { return referencePrice; }
    public boolean isFeatured() { return featured; }
    public String getDuration() { return duration; }
    public String getPurchaseRequirements() { return purchaseRequirements; }
    public boolean isPurchasable() { return sellableStockAvailable > 0 && price > 0; }
}
