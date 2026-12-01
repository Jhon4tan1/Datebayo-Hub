package com.utp.web.bean;

import com.utp.model.entity.CategoryEntity;
import com.utp.model.entity.ProductEntity;
import com.utp.model.entity.ProductTypeEntity;
import com.utp.util.enums.ProductStatus;
import com.utp.util.ProductImageStorage;
import com.utp.web.util.Facades;
import com.utp.web.util.Faces;
import jakarta.annotation.PostConstruct;
import jakarta.faces.view.ViewScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;

import java.io.Serializable;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import jakarta.servlet.http.Part;

/** CRUD de productos del catálogo (ADMIN). */
@Named
@ViewScoped
public class CatalogAdminBean implements Serializable {

    @Inject
    private AuthBean auth;

    private List<ProductEntity> products = new ArrayList<>();
    private List<CategoryEntity> categories = new ArrayList<>();
    private List<ProductTypeEntity> types = new ArrayList<>();
    private final Map<Integer, String> categoryNames = new HashMap<>();
    private final Map<Integer, String> typeNames = new HashMap<>();
    private ProductEntity form = blank();
    private boolean editing;
    private boolean formOpen;
    private String search = "";
    private String divisionFilter = "";
    private String categoryFilter = "";
    private String statusFilter = "";
    private int page = 1;
    private static final int PAGE_SIZE = 10;
    private int stockProductId;
    private String stockProductName;
    private String stockProductType;
    private String stockDirection = "entrada";
    private int stockQuantity = 1;
    private String stockReason;
    private List<Map<String,Object>> stockMovements = new ArrayList<>();
    private transient Part uploadedImage;

    @PostConstruct
    public void init() {
        try {
            categories = Facades.admin().getCategories();
            types = Facades.admin().getProductTypes();
            for (CategoryEntity c : categories) categoryNames.put(c.getIdCategory(), c.getNameCategory());
            for (ProductTypeEntity t : types) typeNames.put(t.getIdProductType(), t.getNameProductType());
            reload();
        } catch (SQLException | RuntimeException e) {
            Faces.error("catalog.error.load");
        }
    }

    private void reload() throws SQLException {
        products = Facades.admin().getAllProductsForAdmin();
    }

    private ProductEntity blank() {
        ProductEntity p = new ProductEntity();
        p.setProductStatus(ProductStatus.borrador);
        p.setMinimumQuantity(1);
        p.setAllowsMiltiplePurchases(true);
        p.setDivision("STREAMING_ENTERTAINMENT");
        return p;
    }

    public String save() {
        String previousImage = form.getUrlImage();
        String storedUpload = null;
        if (uploadedImage != null && uploadedImage.getSize() > 0) {
            try {
                storedUpload = ProductImageStorage.store(uploadedImage);
                form.setUrlImage(storedUpload);
            } catch (java.io.IOException | RuntimeException e) {
                Faces.error("catalog.error.upload");
                return null;
            } finally {
                uploadedImage = null;
            }
        }
        ProductEntity original = null;
        if (editing) {
            original = products.stream()
                    .filter(p -> p.getIdProduct() == form.getIdProduct())
                    .findFirst().orElse(null);
            if (original == null || original.isDemoOnly() != form.isDemoOnly()) {
                Faces.error("catalog.error.demo");
                ProductImageStorage.delete(storedUpload);
                form.setUrlImage(previousImage);
                return null;
            }
            if (form.getProductStatus() == ProductStatus.agotado
                    && original.getProductStatus() != ProductStatus.agotado) {
                Faces.error("catalog.error.save");
                ProductImageStorage.delete(storedUpload);
                form.setUrlImage(previousImage);
                return null;
            }
            // El stock lo administra inventario; se ignora cualquier valor alterado en el POST.
            form.setStockAvailable(original.getStockAvailable());
        } else if (form.getProductStatus() != ProductStatus.borrador
                && form.getProductStatus() != ProductStatus.publicado
                && form.getProductStatus() != ProductStatus.pausado) {
            Faces.error("catalog.error.save");
            ProductImageStorage.delete(storedUpload);
            form.setUrlImage(previousImage);
            return null;
        }
        if (!editing) form.setStockAvailable(0); // el alta de stock siempre pasa por el libro de movimientos
        if (!Double.isFinite(form.getPrice()) || form.getPrice() < 0
                || (form.getProductStatus() == ProductStatus.publicado && form.getPrice() <= 0)) {
            Faces.fieldError("formCatalog:price", "validation.price");
            ProductImageStorage.delete(storedUpload);
            form.setUrlImage(previousImage);
            return null;
        }
        if (!editing && (form.getStockAvailable() < 0 || form.getStockAvailable() > 1_000_000)) {
            Faces.fieldError("formCatalog:stock", "catalog.error.stock");
            ProductImageStorage.delete(storedUpload);
            form.setUrlImage(previousImage);
            return null;
        }
        if (form.getMinimumQuantity() < 1 || form.getMinimumQuantity() > 1_000_000
                || (form.getMacximumQuantity() != null
                && (form.getMacximumQuantity() < form.getMinimumQuantity()
                || form.getMacximumQuantity() > 1_000_000))) {
            Faces.error("catalog.error.quantity");
            ProductImageStorage.delete(storedUpload);
            form.setUrlImage(previousImage);
            return null;
        }
        if (!List.of("STREAMING_ENTERTAINMENT", "GAMING_TOPUP", "AI_PRODUCTIVITY", "TECH_SOFTWARE")
                .contains(form.getDivision())) {
            Faces.error("catalog.error.division");
            ProductImageStorage.delete(storedUpload);
            form.setUrlImage(previousImage);
            return null;
        }
        // La regla autoritativa vive en CatalogDAO: admite venta demo solo si
        // hay unidades sintéticas identificadas; el inventario manual sigue bloqueado.
        String image = form.getUrlImage();
        if (image != null && !image.isBlank() && !getAvailableImages().contains(image)
                && !ProductImageStorage.isManagedPath(image)) {
            Faces.error("catalog.error.image");
            ProductImageStorage.delete(storedUpload);
            form.setUrlImage(previousImage);
            return null;
        }
        if (form.getAdminNotes() != null && form.getAdminNotes().length() > 2000) {
            Faces.error("catalog.error.notes");
            ProductImageStorage.delete(storedUpload);
            form.setUrlImage(previousImage);
            return null;
        }
        try {
            boolean ok;
            if (editing) {
                ok = Facades.admin().updateProduct(form);
            } else {
                form.setCreatedBy(auth.getUserId());
                ok = Facades.admin().addProduct(form);
            }
            if (ok) {
                Faces.info(editing ? "catalog.updated" : "catalog.created", form.getName());
                form = blank();
                editing = false;
                formOpen = false;
                reload();
            } else {
                Faces.error("catalog.error.save");
                ProductImageStorage.delete(storedUpload);
                form.setUrlImage(previousImage);
            }
        } catch (SQLException | RuntimeException e) {
            Faces.error("catalog.error.save");
            ProductImageStorage.delete(storedUpload);
            form.setUrlImage(previousImage);
        }
        return null;
    }

    public String edit(ProductEntity p) {
        if (p == null || p.isCatalogAlias()) {
            Faces.error("catalog.error.alias");
            return null;
        }
        ProductEntity c = new ProductEntity();
        c.setIdProduct(p.getIdProduct());
        c.setIdCategory(p.getIdCategory());
        c.setIdProductType(p.getIdProductType());
        c.setName(p.getName());
        c.setDescription(p.getDescription());
        c.setAdminNotes(p.getAdminNotes());
        c.setUrlImage(p.getUrlImage());
        c.setDivision(p.getDivision());
        c.setDuration(p.getDuration());
        c.setPurchaseRequirements(p.getPurchaseRequirements());
        c.setDemoOnly(p.isDemoOnly());
        c.setSaleVerified(p.isSaleVerified());
        c.setReferencePrice(p.isReferencePrice());
        c.setFeatured(p.isFeatured());
        c.setPrice(p.getPrice());
        c.setProductStatus(p.getProductStatus());
        c.setAllowsMiltiplePurchases(p.isAllowsMiltiplePurchases());
        c.setMinimumQuantity(p.getMinimumQuantity());
        c.setMacximumQuantity(p.getMacximumQuantity());
        c.setStockAvailable(p.getStockAvailable());
        form = c;
        editing = true;
        formOpen = true;
        return null;
    }

    public String openCreate() {
        form = blank();
        editing = false;
        formOpen = true;
        return null;
    }

    public String cancel() {
        form = blank();
        editing = false;
        formOpen = false;
        return null;
    }

    public String manageStock(ProductEntity product) {
        if (product == null || product.isCatalogAlias()) return null;
        stockProductId = product.getIdProduct();
        stockProductName = product.getName();
        stockProductType = types.stream().filter(t -> t.getIdProductType() == product.getIdProductType())
                .map(ProductTypeEntity::getCodeProductType).findFirst().orElse("");
        stockDirection = "RECARGA".equalsIgnoreCase(stockProductType) ? "entrada" : "salida";
        stockQuantity = 1;
        stockReason = null;
        stockMovements = Facades.admin().listStockMovements(stockProductId, 12);
        return null;
    }

    public String saveStockMovement() {
        if (stockProductId < 1 || stockQuantity < 1 || stockQuantity > 1_000_000
                || stockReason == null || stockReason.isBlank() || stockReason.trim().length() > 500
                || !("entrada".equals(stockDirection) || "salida".equals(stockDirection))) {
            Faces.error("inventory.error.movement");
            return null;
        }
        if (Facades.admin().adjustStock(stockProductId, stockDirection, stockQuantity,
                stockReason.trim(), auth.getUserId())) {
            Faces.info("inventory.movement.saved");
            reloadQuietly();
            stockMovements = Facades.admin().listStockMovements(stockProductId, 12);
            stockQuantity = 1;
            stockReason = null;
        } else Faces.error("inventory.error.movement");
        return null;
    }

    private void reloadQuietly() {
        try { reload(); } catch (SQLException e) { Faces.error("catalog.error.load"); }
    }

    public String setAvailability(ProductEntity product) {
        if (product == null || product.isCatalogAlias()) return null;
        String target = product.getProductStatus() == ProductStatus.pausado ? "publicado" : "pausado";
        if (Facades.admin().setProductStatus(product.getIdProduct(), target)) {
            Faces.info("catalog.status.changed", product.getName());
            reloadQuietly();
        } else if ("publicado".equals(target)) Faces.error("catalog.error.reactivate.not.eligible");
        else Faces.error("catalog.error.save");
        return null;
    }

    /** Elimina un producto de prueba sin referencias; conserva los históricos pausándolo. */
    public String remove(ProductEntity p) {
        if (p == null || p.isCatalogAlias()) {
            Faces.error("catalog.error.alias");
            return null;
        }
        try {
            String result = Facades.admin().deleteOrPauseProduct(p.getIdProduct());
            if ("deleted".equals(result)) {
                Faces.info("catalog.deleted", p.getName());
                reload();
            } else if ("paused".equals(result)) {
                Faces.info("catalog.paused", p.getName());
                reload();
            } else {
                Faces.error("catalog.error.save");
            }
        } catch (SQLException | RuntimeException e) {
            Faces.error("catalog.error.save");
        }
        return null;
    }

    public String categoryName(int id) { return categoryNames.getOrDefault(id, "—"); }
    public String typeName(int id) { return typeNames.getOrDefault(id, "—"); }

    public ProductStatus[] getStatuses() {
        return new ProductStatus[]{ProductStatus.borrador, ProductStatus.publicado, ProductStatus.pausado};
    }
    public boolean isEditingExhausted() {
        return editing && form.getProductStatus() == ProductStatus.agotado;
    }
    public List<String> getAvailableImages() {
        List<String> images = new ArrayList<>(List.of(
                "/resources/images/products/dh-01.svg",
                "/resources/images/products/dh-02.svg",
                "/resources/images/products/dh-03.svg",
                "/resources/images/products/dh-04.svg",
                "/resources/images/products/dh-05.svg",
                "/resources/images/products/dh-06.svg",
                "/resources/images/products/dh-07.svg",
                "/resources/images/products/dh-08.svg",
                "/resources/images/products/dh-09.svg",
                "/resources/images/products/dh-10.svg",
                "/resources/images/products/dh-11.svg",
                "/resources/images/products/dh-12.svg",
                "/resources/images/products/dh-13.svg",
                "/resources/images/products/dh-14.svg",
                "/resources/images/products/dh-15.svg",
                "/resources/images/products/dh-16.svg",
                "/resources/images/products/dh-17.svg",
                "/resources/images/products/dh-18.svg",
                "/resources/images/products/dh-19.svg",
                "/resources/images/products/dh-20.svg",
                "/resources/images/products/dh-21.svg",
                "/resources/images/products/dh-22.svg",
                "/resources/images/products/dh-23.svg",
                "/resources/images/products/dh-24.svg",
                "/resources/images/products/dh-25.svg",
                "/resources/images/products/dh-26.svg",
                "/resources/images/products/dh-27.svg",
                "/resources/images/products/dh-28.svg",
                "/resources/images/products/dh-29.svg",
                "/resources/images/products/dh-30.svg",
                "/resources/images/products/dh-31.svg",
                "/resources/images/products/dh-32.svg",
                "/resources/images/products/dh-33.svg",
                "/resources/images/products/dh-34.svg",
                "/resources/images/products/dh-35.svg",
                "/resources/images/products/dh-36.svg",
                "/resources/images/products/dh-37.svg",
                "/resources/images/products/dh-38.svg",
                "/resources/images/products/dh-39.svg",
                "/resources/images/products/dh-40.svg",
                "/resources/images/products/dh-41.svg",
                "/resources/images/products/dh-42.svg",
                "/resources/images/products/dh-43.svg",
                "/resources/images/products/dh-44.svg",
                "/resources/images/products/dh-45.svg",
                "/resources/images/products/category-gaming.svg"
        ));
        for (ProductEntity p : products) if (p.getUrlImage() != null && !p.getUrlImage().isBlank()
                && !p.getUrlImage().startsWith("/resources/images/products/cover-")
                && !images.contains(p.getUrlImage())) images.add(p.getUrlImage());
        return images;
    }
    public String[] getDivisions() {
        return new String[]{"STREAMING_ENTERTAINMENT", "GAMING_TOPUP", "AI_PRODUCTIVITY", "TECH_SOFTWARE"};
    }

    public List<ProductEntity> getVisibleProducts() {
        List<ProductEntity> filtered = products.stream().filter(this::matchesFilters).toList();
        int pages = Math.max(1, (filtered.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        if (page > pages) page = pages;
        int from = (page - 1) * PAGE_SIZE;
        return filtered.subList(Math.min(from, filtered.size()), Math.min(from + PAGE_SIZE, filtered.size()));
    }

    public int getPageCount() {
        int count = (int) products.stream().filter(this::matchesFilters).count();
        return Math.max(1, (count + PAGE_SIZE - 1) / PAGE_SIZE);
    }

    private boolean matchesFilters(ProductEntity p) {
        String query = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        return (query.isEmpty() || (p.getName() != null && p.getName().toLowerCase(Locale.ROOT).contains(query)))
                && (divisionFilter == null || divisionFilter.isBlank() || divisionFilter.equals(p.getDivision()))
                && (categoryFilter == null || categoryFilter.isBlank() || categoryFilter.equals(String.valueOf(p.getIdCategory())))
                && (statusFilter == null || statusFilter.isBlank() || statusFilter.equals(p.getProductStatus().name()));
    }

    public String previousPage() { if (page > 1) page--; return null; }
    public String nextPage() { if (page < getPageCount()) page++; return null; }

    public List<ProductEntity> getProducts() { return products; }
    public List<CategoryEntity> getCategories() { return categories; }
    public List<ProductTypeEntity> getTypes() { return types; }
    public ProductEntity getForm() { return form; }
    public boolean isEditing() { return editing; }
    public Part getUploadedImage() { return uploadedImage; }
    public void setUploadedImage(Part uploadedImage) { this.uploadedImage = uploadedImage; }
    public boolean isFormOpen() { return formOpen; }
    public String getSearch() { return search; }
    public void setSearch(String value) { search = value; page = 1; }
    public String getDivisionFilter() { return divisionFilter; }
    public void setDivisionFilter(String value) { divisionFilter = value; page = 1; }
    public String getCategoryFilter() { return categoryFilter; }
    public void setCategoryFilter(String value) { categoryFilter = value; page = 1; }
    public String getStatusFilter() { return statusFilter; }
    public void setStatusFilter(String value) { statusFilter = value; page = 1; }
    public int getPage() { return page; }
    public int getStockProductId() { return stockProductId; }
    public String getStockProductName() { return stockProductName; }
    public String getStockProductType() { return stockProductType; }
    public String getStockDirection() { return stockDirection; }
    public void setStockDirection(String value) { stockDirection = value; }
    public int getStockQuantity() { return stockQuantity; }
    public void setStockQuantity(int value) { stockQuantity = value; }
    public String getStockReason() { return stockReason; }
    public void setStockReason(String value) { stockReason = value; }
    public List<Map<String,Object>> getStockMovements() { return stockMovements; }
}
