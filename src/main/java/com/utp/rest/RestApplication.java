package com.utp.rest;

import org.glassfish.jersey.server.ResourceConfig;

/**
 * API REST INTERNA (JAX-RS) de Datebayo: todas las rutas cuelgan de /api/v1.
 *   GET /api/v1/productos            catálogo publicado (JSON)
 *   GET /api/v1/productos/{id}       detalle de un producto
 *   GET /api/v1/admin/estadisticas   indicadores del panel (solo ADMIN)
 */
public class RestApplication extends ResourceConfig {
    public RestApplication() {
        register(CatalogResource.class);
        register(StatsResource.class);
    }
}
