package com.utp.util.mappers;

import com.utp.model.dto.SaleDTO;
import com.utp.util.enums.PayStatus;
import com.utp.util.enums.SalesStatus;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.text.SimpleDateFormat;

public class SaleMapper {

    /** Convierte una fila de la consulta de ventas (con pago y comprobante) en un SaleDTO. */
    public static SaleDTO toSaleDTO(ResultSet rs) throws SQLException {
        String fecha = null;
        if (rs.getTimestamp("fecha_creacion") != null) {
            fecha = new SimpleDateFormat("dd/MM/yyyy HH:mm").format(rs.getTimestamp("fecha_creacion"));
        }
        String voucher = rs.getString("voucher_file_name");
        if (voucher == null || voucher.isBlank()) {
            voucher = "";
        }
        SaleDTO dto = new SaleDTO(
                rs.getInt("id_venta"),
                rs.getString("numero_venta"),
                rs.getString("nombres_cliente") + " " + rs.getString("apellidos_cliente"),
                rs.getString("correo"),
                rs.getDouble("total"),
                SalesStatus.fromString(rs.getString("estado_venta")),
                rs.getString("metodo_pago"),
                PayStatus.fromString(rs.getString("estado_pago")),
                fecha,
                voucher
        );
        dto.setIdPay(rs.getInt("id_pago")); // 0 si no hay pago
        dto.setObservation(rs.getString("observaciones"));
        return dto;
    }
}
