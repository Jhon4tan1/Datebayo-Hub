package com.utp.model.dto;

/**
 * PATRON DTO: representa la campana que vera la vista.
 * Contiene nombre, porcentaje de descuento y estado de la campana.
 * Las fechas estan en la BD, pero no son campos de este DTO.
 */
public class CampaniaDTO implements java.io.Serializable {
    private int idCampania;
    private String nombre;
    private double porcentajeDescuento;
    private String estado;
    private String tipoDescuento = "porcentaje";
    private double montoDescuento;
    private java.time.LocalDate fechaInicio;
    private java.time.LocalDate fechaFin;

    public CampaniaDTO() {
    }

    public int getIdCampania() {
        return idCampania;
    }

    public void setIdCampania(int idCampania) {
        this.idCampania = idCampania;
    }

    public String getNombre() {
        return nombre;
    }

    public void setNombre(String nombre) {
        this.nombre = nombre;
    }

    public double getPorcentajeDescuento() {
        return porcentajeDescuento;
    }

    public void setPorcentajeDescuento(double porcentajeDescuento) {
        this.porcentajeDescuento = porcentajeDescuento;
    }

    public String getEstado() {
        return estado;
    }

    public void setEstado(String estado) {
        this.estado = estado;
    }

    public String getTipoDescuento() { return tipoDescuento; }
    public void setTipoDescuento(String tipoDescuento) { this.tipoDescuento = tipoDescuento; }
    public double getMontoDescuento() { return montoDescuento; }
    public void setMontoDescuento(double montoDescuento) { this.montoDescuento = montoDescuento; }
    public java.time.LocalDate getFechaInicio() { return fechaInicio; }
    public void setFechaInicio(java.time.LocalDate fechaInicio) { this.fechaInicio = fechaInicio; }
    public java.time.LocalDate getFechaFin() { return fechaFin; }
    public void setFechaFin(java.time.LocalDate fechaFin) { this.fechaFin = fechaFin; }
}
