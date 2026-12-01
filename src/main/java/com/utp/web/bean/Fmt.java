package com.utp.web.bean;

import com.utp.web.util.Faces;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Named;

import java.sql.Timestamp;
import java.text.NumberFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Date;

/**
 * Formateo para las vistas, respetando el idioma elegido:
 * #{fmt.money(p.price)}  ->  "14.90"      #{fmt.dateTime(v.creationDate)}  ->  "21/11/2026 14:30"
 */
@Named("fmt")
@ApplicationScoped
public class Fmt {

    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final DateTimeFormatter D = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public String money(double value) {
        NumberFormat nf = NumberFormat.getNumberInstance(Faces.locale());
        nf.setMinimumFractionDigits(2);
        nf.setMaximumFractionDigits(2);
        return nf.format(value);
    }

    /** Porcentaje sin ceros sobrantes: 10.0 -> "10", 12.5 -> "12.5". */
    public String pct(double value) {
        NumberFormat nf = NumberFormat.getNumberInstance(Faces.locale());
        nf.setMinimumFractionDigits(0);
        nf.setMaximumFractionDigits(2);
        return nf.format(value);
    }

    public String dateTime(Object value) {
        LocalDateTime ldt = toLdt(value);
        return ldt == null ? "—" : DT.format(ldt);
    }

    public String date(Object value) {
        LocalDateTime ldt = toLdt(value);
        return ldt == null ? "—" : D.format(ldt);
    }

    /** Texto del bundle para un estado: #{fmt.label('status', sale.saleStatus)} -> "status.entregada". */
    public String label(String prefix, Object value) {
        return value == null ? "—" : Faces.msg(prefix + "." + value);
    }

    /** Clase CSS (color) de la insignia según el estado. */
    public String pill(Object status) {
        String s = String.valueOf(status);
        switch (s) {
            case "entregada": case "aprobado": case "activo": case "activa": case "disponible": case "publicado": case "asignada":
                return "db-pill-ok";
            case "cancelada": case "rechazado": case "reembolsada": case "bloqueado": case "inactivo": case "inactiva":
            case "borrado": case "suspendida": case "agotado": case "agotada": case "retirado": case "bloqueada":
                return "db-pill-bad";
            case "pago_en_revision": case "en_revision": case "pendiente_pago": case "pendiente": case "pausado":
            case "suspendido": case "ocupada": case "reservada":
                return "db-pill-warn";
            default:
                return "db-pill-info";
        }
    }

    /** true si la vista actual es la del enlace del menú (para marcarlo como activo). */
    public boolean isActive(String viewId, String to) {
        return viewId != null && viewId.equals(to + ".xhtml");
    }

    private LocalDateTime toLdt(Object v) {
        if (v == null) return null;
        if (v instanceof LocalDateTime l) return l;
        if (v instanceof Timestamp t) return t.toLocalDateTime();
        if (v instanceof java.sql.Date d) return d.toLocalDate().atStartOfDay();
        if (v instanceof Date d) return new Timestamp(d.getTime()).toLocalDateTime();
        return null;
    }
}
