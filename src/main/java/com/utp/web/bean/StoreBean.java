package com.utp.web.bean;

import com.utp.model.dto.ProductCatalogDTO;
import com.utp.web.util.Facades;
import com.utp.web.util.Faces;
import jakarta.annotation.PostConstruct;
import jakarta.faces.view.ViewScoped;
import jakarta.inject.Named;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Catálogo de la tienda (RN04: solo productos publicados) con búsqueda y filtro
 * por categoría vía AJAX, y detalle de producto (parámetro ?id=).
 */
@Named
@ViewScoped
public class StoreBean implements Serializable {

    private List<ProductCatalogDTO> all = new ArrayList<>();
    private String search = "";
    private String category = "";
    private String division = "";
    private boolean loadError;

    // detalle de producto
    private Integer productId;
    private ProductCatalogDTO product;

    @PostConstruct
    public void init() {
        try {
            all = new ArrayList<>(Facades.store().getCatalogAvailable());
        } catch (RuntimeException e) {
            loadError = true;
        }
    }

    /** Productos que cumplen la búsqueda y la categoría elegidas. */
    public List<ProductCatalogDTO> getProducts() {
        String q = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        List<ProductCatalogDTO> out = new ArrayList<>();
        for (ProductCatalogDTO p : all) {
            boolean okCat = category == null || category.isEmpty()
                    || categoryGroup(category).equals(categoryGroup(p.getCategory()));
            boolean okDivision = division == null || division.isBlank() || division.equalsIgnoreCase(p.getDivision());
            boolean okText = q.isEmpty() || p.getName().toLowerCase(Locale.ROOT).contains(q);
            if (okCat && okDivision && okText) out.add(p);
        }
        return out;
    }

    public List<String> getCategories() {
        Map<String, String> unique = new TreeMap<>();
        for (ProductCatalogDTO p : all) {
            if (p.getCategory() != null && !p.getCategory().isBlank())
                unique.putIfAbsent(categoryGroup(p.getCategory()), p.getCategory().trim());
        }
        return new ArrayList<>(unique.values());
    }

    public String selectCategory(String c) {
        category = c;
        return null;
    }

    public String filterDivision(String value) {
        setDivision(value);
        category = "";
        return null;
    }

    /** Clase CSS de la portada según la categoría (Música -> cat-musica). */
    public String catClass(String c) {
        return "cat-" + slug(c);
    }

    public String catIcon(String c) {
        switch (slug(c)) {
            case "video": case "peliculas": case "series": return "fa-film";
            case "musica": return "fa-music";
            case "videojuegos": case "freefire": case "roblox": case "steampc": return "fa-gamepad";
            case "software": case "licenciasdesoftware": case "tecnologia": return "fa-laptop-code";
            case "anime": return "fa-wand-magic-sparkles";
            case "deportes": return "fa-futbol";
            case "inteligenciaartificial": return "fa-brain";
            case "diseno": return "fa-pen-nib";
            case "ediciondevideo": return "fa-film";
            case "educacion": return "fa-book-open";
            case "productividad": return "fa-bolt";
            case "juegosmoviles": return "fa-mobile-screen";
            case "tarjetasdigitales": return "fa-ticket";
            default: return "fa-box-open";
        }
    }

    /** Muestra las categorías conocidas en el idioma seleccionado. */
    public String categoryLabel(String category) {
        String key = switch (slug(category)) {
            case "peliculas", "video", "videos", "movie", "movies", "cine" -> "category.movies";
            case "series" -> "category.series";
            case "anime" -> "category.anime";
            case "deportes" -> "category.sports";
            case "musica" -> "category.music";
            case "freefire" -> "category.freefire";
            case "roblox" -> "category.roblox";
            case "steampc" -> "category.steam";
            case "juegosmoviles" -> "category.mobilegames";
            case "inteligenciaartificial" -> "category.ai";
            case "diseno" -> "category.design";
            case "ediciondevideo" -> "category.videoediting";
            case "educacion" -> "category.education";
            case "productividad" -> "category.productivity";
            case "licenciasdesoftware", "software" -> "category.software";
            case "tecnologia" -> "category.technology";
            default -> null;
        };
        return key == null ? category : Faces.msg(key);
    }

    public String divisionLabel(String code) {
        if (code == null) return Faces.msg("store.division.tech");
        return switch (code.toLowerCase(Locale.ROOT)) {
            case "streaming_entertainment" -> Faces.msg("store.division.streaming");
            case "gaming_topup" -> Faces.msg("store.division.gaming");
            case "ai_productivity" -> Faces.msg("store.division.ai");
            default -> Faces.msg("store.division.tech");
        };
    }

    private static String slug(String c) {
        if (c == null) return "";
        String n = java.text.Normalizer.normalize(c, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return n.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static String categoryGroup(String value) {
        return switch (slug(value)) {
            case "video", "videos", "pelicula", "peliculas", "movie", "movies", "cine" -> "peliculas";
            case "musica", "music" -> "musica";
            case "licenciasdesoftware", "software" -> "software";
            case "juegosmoviles", "juegomovil", "mobilegames" -> "juegosmoviles";
            default -> slug(value);
        };
    }

    /** f:viewAction del detalle: si el producto no existe, vuelve al catálogo con un aviso. */
    public String loadProduct() {
        if (productId == null || productId <= 0) {
            Faces.error("product.notfound");
            Faces.keepMessages();
            return Faces.redirect("/cliente/tienda");
        }
        try {
            product = Facades.store().showProductDetail(productId);
        } catch (RuntimeException e) {
            product = null;
        }
        if (product == null) {
            Faces.error("product.notfound");
            Faces.keepMessages();
            return Faces.redirect("/cliente/tienda");
        }
        return null;
    }

    public boolean isLoadError() { return loadError; }
    public List<ProductCatalogDTO> getFeaturedProducts() {
        List<ProductCatalogDTO> featured = new ArrayList<>();
        for (ProductCatalogDTO p : getProducts()) {
            if (p.isFeatured() && featured.size() < 4) featured.add(p);
        }
        if (featured.isEmpty()) for (ProductCatalogDTO p : getProducts()) {
            if (featured.size() == 4) break;
            featured.add(p);
        }
        return featured;
    }
    public long getStreamingCount() { return countDivision("streaming_entertainment"); }
    public long getGamingCount() { return countDivision("gaming_topup"); }
    public long getAiCount() { return countDivision("ai_productivity"); }
    public long getTechCount() { return countDivision("tech_software"); }
    public long countDivision(String code) { return all.stream().filter(p -> code.equals(p.getDivision())).count(); }
    public String getSearch() { return search; }
    public void setSearch(String search) { this.search = search; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public String getDivision() { return division; }
    public void setDivision(String division) {
        String normalized = division == null ? "" : division.trim().toLowerCase(Locale.ROOT);
        this.division = List.of("streaming_entertainment", "gaming_topup", "ai_productivity", "tech_software")
                .contains(normalized) ? normalized : "";
    }
    public Integer getProductId() { return productId; }
    public void setProductId(Integer productId) { this.productId = productId; }
    public ProductCatalogDTO getProduct() { return product; }
}
