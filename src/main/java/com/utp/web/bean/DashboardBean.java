package com.utp.web.bean;

import com.utp.web.util.Facades;
import jakarta.inject.Inject;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Named;

import java.util.Map;

/** Indicadores de los paneles de administrador y empleado. */
@Named
@RequestScoped
public class DashboardBean {

    @Inject
    private AuthBean auth;

    private Map<String, Object> stats;

    public Map<String, Object> getStats() {
        if (stats == null) {
            stats = auth != null && auth.isEmployee()
                    ? Facades.admin().getEmployeeDashboardStats(auth.getUserId())
                    : Facades.admin().getDashboardStats();
        }
        return stats;
    }
}
