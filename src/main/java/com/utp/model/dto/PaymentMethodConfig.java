package com.utp.model.dto;

import java.io.Serializable;

public class PaymentMethodConfig implements Serializable {
    private String method;
    private boolean enabled;
    private String holder;
    private String phone;
    private String bankAccount;
    private String cci;
    private String qrPath;
    private String instructions;
    private boolean demoMode = true;

    public PaymentMethodConfig() { }
    public PaymentMethodConfig copy() {
        PaymentMethodConfig c = new PaymentMethodConfig();
        c.method=method; c.enabled=enabled; c.holder=holder; c.phone=phone;
        c.bankAccount=bankAccount; c.cci=cci; c.qrPath=qrPath; c.instructions=instructions; c.demoMode=demoMode;
        return c;
    }
    public String getMethod(){return method;} public void setMethod(String v){method=v;} public String getLabelKey(){return "pay.method."+method;}
    public boolean isEnabled(){return enabled;} public void setEnabled(boolean v){enabled=v;}
    public String getHolder(){return holder;} public void setHolder(String v){holder=v;}
    public String getPhone(){return phone;} public void setPhone(String v){phone=v;}
    public String getBankAccount(){return bankAccount;} public void setBankAccount(String v){bankAccount=v;}
    public String getCci(){return cci;} public void setCci(String v){cci=v;}
    public String getQrPath(){return qrPath;} public void setQrPath(String v){qrPath=v;}
    public String getInstructions(){return instructions;} public void setInstructions(String v){instructions=v;}
    public boolean isDemoMode(){return demoMode;} public void setDemoMode(boolean v){demoMode=v;}

    public boolean isBankTransfer(){return "transferencia_bbva".equals(method) || "transferencia_bcp".equals(method) || "transferencia".equals(method);}
    public boolean isReadyForCheckout(){
        if (!enabled || !demoMode || blank(holder)) return false;
        if (isBankTransfer()) return !blank(bankAccount) && cci != null && cci.matches("[0-9]{20}");
        return ("yape".equals(method) || "plin".equals(method)) && (!blank(phone) || !blank(qrPath));
    }
    private static boolean blank(String value){return value == null || value.isBlank();}
}