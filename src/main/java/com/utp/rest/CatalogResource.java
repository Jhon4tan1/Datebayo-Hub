package com.utp.rest;

import com.utp.model.dto.ProductCatalogDTO;
import com.utp.web.util.Facades;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Catálogo público en JSON (solo productos publicados, RN04). */
@Path("/productos")
@Produces(MediaType.APPLICATION_JSON)
public class CatalogResource {

    @GET
    public Response list(@QueryParam("categoria") String categoria,
                         @QueryParam("division") String division) {
        try {
            List<Map<String, Object>> out = new ArrayList<>();
            for (ProductCatalogDTO p : Facades.store().getCatalogAvailable()) {
                boolean categoryMatch = categoria == null || categoria.isBlank() || categoria.equalsIgnoreCase(p.getCategory());
                boolean divisionMatch = division == null || division.isBlank() || division.equalsIgnoreCase(p.getDivision());
                if (categoryMatch && divisionMatch) {
                    out.add(toMap(p));
                }
            }
            return Response.ok(out).build();
        } catch (RuntimeException e) {
            return error(Response.Status.SERVICE_UNAVAILABLE, "No se pudo leer el catálogo");
        }
    }

    @GET
    @Path("/{id}")
    public Response detail(@PathParam("id") int id) {
        try {
            ProductCatalogDTO p = Facades.store().showProductDetail(id);
            if (p == null) return error(Response.Status.NOT_FOUND, "Producto no encontrado");
            return Response.ok(toMap(p)).build();
        } catch (RuntimeException e) {
            return error(Response.Status.SERVICE_UNAVAILABLE, "No se pudo leer el producto");
        }
    }

    static Map<String, Object> toMap(ProductCatalogDTO p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", p.getIdProduct());
        m.put("nombre", p.getName());
        m.put("descripcion", p.getDescription());
        m.put("categoria", p.getCategory());
        m.put("division", p.getDivision());
        m.put("tipo", p.getProductTypeCode());
        m.put("precioPEN", p.getPrice());
        m.put("precioReferencial", p.isReferencePrice());
        m.put("duracion", p.getDuration());
        m.put("imagen", p.getImageUrl());
        m.put("stock", p.getSellableStockAvailable());
        m.put("esDemo", p.isDemoOnly());
        m.put("disponible", p.isPurchasable());
        return m;
    }

    static Response error(Response.Status status, String message) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("error", message);
        return Response.status(status).entity(m).type(MediaType.APPLICATION_JSON).build();
    }
}
