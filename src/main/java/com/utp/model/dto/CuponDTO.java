package com.utp.model.dto;

/**
 * PATRON DTO: transporta codigo, campana, porcentaje,
 * limite de usos y estado. No realiza consultas SQL.
 */
public class CuponDTO implements java.io.Serializable {
    private int idCupon;
    private String codigo;
    private String nombreCampania;
    private double porcentajeDescuento;
    private Integer limiteUsos;
    private String estado;
    private Integer usosPorCliente;
    private boolean requiereAsignacion;
    private double montoMinimo;
    private Double descuentoMaximo;
    private String tipoDescuento = "porcentaje";
    private double montoDescuento;
    private long usosRealizados;
    private long usosRestantes;
    private Integer idCampania;

    public CuponDTO() {
    }

    public int getIdCupon() {
        return idCupon;
    }

    public void setIdCupon(int idCupon) {
        this.idCupon = idCupon;
    }

    public String getCodigo() {
        return codigo;
    }

    public void setCodigo(String codigo) {
        this.codigo = codigo;
    }

    public String getNombreCampania() {
        return nombreCampania;
    }

    public void setNombreCampania(String nombreCampania) {
        this.nombreCampania = nombreCampania;
    }

    public double getPorcentajeDescuento() {
        return porcentajeDescuento;
    }

    public void setPorcentajeDescuento(double porcentajeDescuento) {
        this.porcentajeDescuento = porcentajeDescuento;
    }

    public Integer getLimiteUsos() {
        return limiteUsos;
    }

    public void setLimiteUsos(Integer limiteUsos) {
        this.limiteUsos = limiteUsos;
    }

    public String getEstado() {
        return estado;
    }

    public void setEstado(String estado) {
        this.estado = estado;
    }

    public Integer getUsosPorCliente() { return usosPorCliente; }
    public void setUsosPorCliente(Integer usosPorCliente) { this.usosPorCliente = usosPorCliente; }
    public boolean isRequiereAsignacion() { return requiereAsignacion; }
    public void setRequiereAsignacion(boolean requiereAsignacion) { this.requiereAsignacion = requiereAsignacion; }
    public double getMontoMinimo() { return montoMinimo; }
    public void setMontoMinimo(double montoMinimo) { this.montoMinimo = montoMinimo; }
    public Double getDescuentoMaximo() { return descuentoMaximo; }
    public void setDescuentoMaximo(Double descuentoMaximo) { this.descuentoMaximo = descuentoMaximo; }
    public String getTipoDescuento() { return tipoDescuento; }
    public void setTipoDescuento(String tipoDescuento) { this.tipoDescuento = tipoDescuento; }
    public double getMontoDescuento() { return montoDescuento; }
    public void setMontoDescuento(double montoDescuento) { this.montoDescuento = montoDescuento; }
    public long getUsosRealizados() { return usosRealizados; }
    public void setUsosRealizados(long usosRealizados) { this.usosRealizados = usosRealizados; }
    public long getUsosRestantes() { return usosRestantes; }
    public void setUsosRestantes(long usosRestantes) { this.usosRestantes = usosRestantes; }
    public Integer getIdCampania() { return idCampania; }
    public void setIdCampania(Integer idCampania) { this.idCampania = idCampania; }
}
