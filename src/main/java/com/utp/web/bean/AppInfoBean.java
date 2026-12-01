package com.utp.web.bean;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.faces.application.ProjectStage;
import jakarta.faces.context.FacesContext;
import jakarta.inject.Named;

/** Datos globales de la aplicación para las vistas. */
@Named
@ApplicationScoped
public class AppInfoBean {

    /** true si PROJECT_STAGE=Development (se muestran las cuentas demo en el login). */
    public boolean isDevelopment() {
        return FacesContext.getCurrentInstance().isProjectStage(ProjectStage.Development);
    }
}
