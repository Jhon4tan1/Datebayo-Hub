package com.utp.model.dto;

public class ShoppingCartItemDTO implements java.io.Serializable {
    private int idProduct;
    private Integer idProductVariant;
    private String name;
    private double unitPrice;
    private int quantity;
    private boolean requiresCustomerData;
    private String serviceData;
    private String productTypeCode;
    private String playerId;
    private String gameServer;
    /** Lo calcula PurchaseDAO desde PostgreSQL; nunca se acepta desde un campo del navegador. */
    private boolean demoInventorySale;

    public ShoppingCartItemDTO() {
    }

    public ShoppingCartItemDTO(int idProduct, Integer idProductVariant, String name, double unitPrice, int quantity) {
        this.idProduct = idProduct;
        this.idProductVariant = idProductVariant;
        this.name = name;
        this.unitPrice = unitPrice;
        this.quantity = quantity;
    }

    public double getSubtotal() {
        return this.unitPrice * this.quantity;
    }

    public int getIdProduct() {
        return idProduct;
    }

    public void setIdProduct(int idProduct) {
        this.idProduct = idProduct;
    }

    public Integer getIdProductVariant() {
        return idProductVariant;
    }

    public void setIdProductVariant(Integer idProductVariant) {
        this.idProductVariant = idProductVariant;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public double getUnitPrice() {
        return unitPrice;
    }

    public void setUnitPrice(double unitPrice) {
        this.unitPrice = unitPrice;
    }

    public int getQuantity() {
        return quantity;
    }

    public void setQuantity(int quantity) {
        this.quantity = quantity;
    }

    public boolean isRequiresCustomerData() { return requiresCustomerData; }
    public void setRequiresCustomerData(boolean requiresCustomerData) { this.requiresCustomerData = requiresCustomerData; }
    public String getServiceData() { return serviceData; }
    public void setServiceData(String serviceData) { this.serviceData = serviceData; }
    public String getProductTypeCode() { return productTypeCode; }
    public void setProductTypeCode(String productTypeCode) { this.productTypeCode = productTypeCode; }
    public String getPlayerId() { return playerId; }
    public void setPlayerId(String playerId) { this.playerId = playerId; }
    public String getGameServer() { return gameServer; }
    public void setGameServer(String gameServer) { this.gameServer = gameServer; }
    public boolean isDemoInventorySale() { return demoInventorySale; }
    public void setDemoInventorySale(boolean demoInventorySale) { this.demoInventorySale = demoInventorySale; }
}
