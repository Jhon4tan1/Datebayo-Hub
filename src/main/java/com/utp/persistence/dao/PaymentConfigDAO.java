package com.utp.persistence.dao;

import com.utp.config.ConnectionPostgresSQL;
import com.utp.model.dto.PaymentMethodConfig;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Configuración de pagos manuales. Todas las opciones permanecen en modo de demostración. */
public class PaymentConfigDAO implements java.io.Serializable {
    private static final long serialVersionUID = 1L;
    private static final Set<String> METHODS=Set.of("yape","plin","transferencia_bbva","transferencia_bcp");
    private static final String COLUMNS="metodo_pago,habilitado,titular,telefono,cuenta_bancaria,cci,qr_path,ruta_qr,instrucciones,modo_prueba";

    public List<PaymentMethodConfig> listAll(){
        List<PaymentMethodConfig> out=new ArrayList<>();
        String sql="SELECT "+COLUMNS+" FROM configuracion_pago WHERE metodo_pago<>'transferencia' ORDER BY CASE metodo_pago WHEN 'yape' THEN 1 WHEN 'plin' THEN 2 WHEN 'transferencia_bbva' THEN 3 ELSE 4 END";
        try(Connection c=ConnectionPostgresSQL.getInstancia().getConexion(); PreparedStatement ps=c.prepareStatement(sql); ResultSet rs=ps.executeQuery()){
            while(rs.next()) out.add(map(rs));
        }catch(SQLException|IllegalStateException e){throw new IllegalStateException("No se pudo leer la configuración de pagos",e);}
        return out;
    }
    public List<PaymentMethodConfig> listForCheckout(){
        return listAll().stream().filter(PaymentMethodConfig::isReadyForCheckout).toList();
    }
    public PaymentMethodConfig find(String method){
        if(method==null) return null;
        try(Connection c=ConnectionPostgresSQL.getInstancia().getConexion(); PreparedStatement ps=c.prepareStatement("SELECT "+COLUMNS+" FROM configuracion_pago WHERE metodo_pago=?")){
            ps.setString(1,method.trim().toLowerCase(java.util.Locale.ROOT));
            try(ResultSet rs=ps.executeQuery()){return rs.next()?map(rs):null;}
        }catch(SQLException|IllegalStateException e){throw new IllegalStateException("No se pudo leer el método de pago",e);}
    }
    public boolean save(PaymentMethodConfig config,int actorId){
        if(config==null||actorId<=0||config.getMethod()==null) return false;
        String method=config.getMethod().trim().toLowerCase(java.util.Locale.ROOT);
        if(!METHODS.contains(method)||!config.isDemoMode()) return false;
        String holder=trim(config.getHolder(),120), phone=trim(config.getPhone(),32);
        String bank=trim(config.getBankAccount(),40), cci=trim(config.getCci(),24), qr=trim(config.getQrPath(),300);
        String instructions=trim(config.getInstructions(),1000);
        if((config.isEnabled()&&holder==null)||phone!=null&&!phone.matches("[+0-9() .-]{5,32}")
                ||bank!=null&&!bank.matches("[0-9 -]{5,40}")||cci!=null&&!cci.matches("[0-9]{20}")
                ||qr!=null&&!qr.matches("/payment-qr/[0-9a-f-]{36}\\.(png|jpg)")) return false;
        PaymentMethodConfig normalized=config.copy(); normalized.setMethod(method); normalized.setHolder(holder);
        normalized.setPhone(phone); normalized.setBankAccount(bank); normalized.setCci(cci); normalized.setQrPath(qr);
        normalized.setInstructions(instructions); normalized.setDemoMode(true);
        if(normalized.isEnabled()&&!normalized.isReadyForCheckout()) return false;
        String sql="INSERT INTO configuracion_pago(metodo_pago,habilitado,titular,telefono,cuenta_bancaria,cci,qr_path,ruta_qr,instrucciones,modo_prueba,actualizado_por,actualizado_en) "
                +"VALUES(?,?,?,?,?,?,?,?,?,TRUE,?,CURRENT_TIMESTAMP) ON CONFLICT(metodo_pago) DO UPDATE SET habilitado=EXCLUDED.habilitado,titular=EXCLUDED.titular,telefono=EXCLUDED.telefono,cuenta_bancaria=EXCLUDED.cuenta_bancaria,cci=EXCLUDED.cci,qr_path=EXCLUDED.qr_path,ruta_qr=EXCLUDED.ruta_qr,instrucciones=EXCLUDED.instrucciones,modo_prueba=TRUE,actualizado_por=EXCLUDED.actualizado_por,actualizado_en=CURRENT_TIMESTAMP";
        try(Connection c=ConnectionPostgresSQL.getInstancia().getConexion();PreparedStatement ps=c.prepareStatement(sql)){
            ps.setString(1,method); ps.setBoolean(2,normalized.isEnabled()); ps.setString(3,holder); ps.setString(4,phone);
            ps.setString(5,bank); ps.setString(6,cci); ps.setString(7,qr); ps.setString(8,qr); ps.setString(9,instructions); ps.setInt(10,actorId);
            return ps.executeUpdate()==1;
        }catch(SQLException|IllegalStateException e){return false;}
    }
    private static PaymentMethodConfig map(ResultSet rs)throws SQLException{
        PaymentMethodConfig c=new PaymentMethodConfig(); c.setMethod(rs.getString("metodo_pago")); c.setEnabled(rs.getBoolean("habilitado"));
        c.setHolder(rs.getString("titular")); c.setPhone(rs.getString("telefono")); c.setBankAccount(rs.getString("cuenta_bancaria"));
        c.setCci(rs.getString("cci")); String qr=rs.getString("qr_path"); if(qr==null||qr.isBlank())qr=rs.getString("ruta_qr"); c.setQrPath(qr);
        c.setInstructions(rs.getString("instrucciones")); c.setDemoMode(rs.getBoolean("modo_prueba")); return c;
    }
    private static String trim(String value,int max){if(value==null||value.isBlank())return null;String v=value.trim();return v.length()>max?null:v;}
}