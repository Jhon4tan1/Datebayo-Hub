package com.utp.model.dto;

public class CredentialDeliveredDTO implements java.io.Serializable {
    private String numeroVenta;
    private String nombreProducto;
    private String correoCuenta;
    private String nombrePerfil;
    private String pinOContrasenaPerfil;
    private String contrasenaCuenta;
    private boolean digitalUnit;
    private boolean completeAccount;

    public CredentialDeliveredDTO(String numeroVenta, String nombreProducto, String correoCuenta, String contrasenaCuenta, String nombrePerfil, String pinOContrasenaPerfil) {
        this.numeroVenta = numeroVenta;
        this.nombreProducto = nombreProducto;
        this.correoCuenta = correoCuenta;
        this.contrasenaCuenta = contrasenaCuenta;
        this.nombrePerfil = nombrePerfil;
        this.pinOContrasenaPerfil = pinOContrasenaPerfil;
    }

    public String getNumeroVenta() {
        return numeroVenta;
    }

    public String getNombreProducto() {
        return nombreProducto;
    }

    public String getCorreoCuenta() {
        return correoCuenta;
    }

    public String getNombrePerfil() {
        return nombrePerfil;
    }

    public String getPinOContrasenaPerfil() {
        return pinOContrasenaPerfil;
    }

    public String getContrasenaCuenta() {
        return contrasenaCuenta;
    }

    public boolean isDigitalUnit() { return digitalUnit; }
    public void setDigitalUnit(boolean digitalUnit) { this.digitalUnit = digitalUnit; }
    public boolean isCompleteAccount() { return completeAccount; }
    public void setCompleteAccount(boolean completeAccount) { this.completeAccount = completeAccount; }

    public void setContrasenaCuenta(String contrasenaCuenta) {
        this.contrasenaCuenta = contrasenaCuenta;
    }

    public void setNumeroVenta(String numeroVenta) {
        this.numeroVenta = numeroVenta;
    }

    public void setNombreProducto(String nombreProducto) {
        this.nombreProducto = nombreProducto;
    }

    public void setCorreoCuenta(String correoCuenta) {
        this.correoCuenta = correoCuenta;
    }

    public void setNombrePerfil(String nombrePerfil) {
        this.nombrePerfil = nombrePerfil;
    }

    public void setPinOContrasenaPerfil(String pinOContrasenaPerfil) {
        this.pinOContrasenaPerfil = pinOContrasenaPerfil;
    }
}
