package com.utp.web.bean;

import com.utp.model.entity.DigitalAccountEntity;
import com.utp.model.entity.DigitalProfileEntity;
import com.utp.model.entity.ProductEntity;
import com.utp.util.enums.DigitalAccountStatus;
import com.utp.util.enums.DigitalProfileStatus;
import com.utp.util.enums.ProductStatus;
import com.utp.util.SecretVault;
import com.utp.util.CompleteAccountCredential;
import com.utp.web.util.Facades;
import com.utp.web.util.Faces;
import jakarta.annotation.PostConstruct;
import jakarta.faces.view.ViewScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;

import java.io.Serializable;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Inventario (RN10): cada perfil registrado suma 1 al stock del producto.
 * Registrar cuentas madre con N perfiles, editarlas y eliminarlas.
 */
@Named
@ViewScoped
public class InventoryAdminBean implements Serializable {

    /** Fila del formulario dinámico de perfiles. */
    public static class ProfileForm implements Serializable {
        private String name;
        private String pin;

        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getPin() { return pin; }
        public void setPin(String pin) { this.pin = pin; }
    }

    @Inject
    private AuthBean auth;

    private static final int PAGE_SIZE = 10;
    private List<Map<String, Object>> accounts = new ArrayList<>();
    private List<Map<String, Object>> digitalUnits = new ArrayList<>();
    private List<Map<String, Object>> topUpInventory = new ArrayList<>();
    private Map<String, Map<String, Long>> inventorySummary = new java.util.LinkedHashMap<>();
    private List<ProductEntity> products = new ArrayList<>();

    private String activeTab = "profiles";
    private boolean entryOpen;
    private String accountSearch = "";
    private String accountStatusFilter = "all";
    private String digitalSearch = "";
    private String digitalStatusFilter = "all";
    private String digitalTypeFilter = "all";
    private String rechargeSearch = "";
    private String rechargeStatusFilter = "all";
    private int accountPage = 1;
    private int digitalPage = 1;
    private int rechargePage = 1;

    // alta
    private Integer productId;
    private String email;
    private String password;
    private List<ProfileForm> profiles = new ArrayList<>();
    private String unitCredential;
    private Integer unitQuantity = 1;

    // edición
    private int editId;
    private String editEmail;
    private String editPassword;
    private DigitalAccountStatus editStatus = DigitalAccountStatus.disponible;

    @PostConstruct
    public void init() {
        profiles.add(new ProfileForm());
        try {
            for (ProductEntity p : Facades.admin().getAllProductsForAdmin()) {
                if (!p.isCatalogAlias()) products.add(p);
            }
        } catch (SQLException | RuntimeException e) {
            Faces.error("inventory.error.load");
        }
        reload();
    }

    private void reload() {
        try {
            accounts = Facades.admin().listarCuentasInventario();
            digitalUnits = Facades.admin().listarUnidadesDigitalesInventario();
            topUpInventory = Facades.admin().listarInventarioRecargas();
            inventorySummary = Facades.admin().loadInventorySummary();
        } catch (RuntimeException e) {
            inventorySummary = new java.util.LinkedHashMap<>();
            Faces.error("inventory.error.load");
        }
    }

    // ---------- perfiles dinámicos (AJAX) ----------
    public String addProfile() {
        if (profiles.size() < 10) profiles.add(new ProfileForm());
        return null;
    }

    public String removeProfile(int index) {
        if (profiles.size() > 1 && index >= 0 && index < profiles.size()) profiles.remove(index);
        return null;
    }

    /** Clears credentials from the previous product type after the product selector changes. */
    public void productChanged() {
        email = null;
        password = null;
        unitCredential = null;
        unitQuantity = 1;
        profiles = new ArrayList<>();
        profiles.add(new ProfileForm());
    }

    public String saveInventoryEntry() {
        if (auth == null || !auth.isAdmin()) {
            Faces.error("inventory.error.save");
            return null;
        }
        ProductEntity selected = getSelectedProduct();
        if (selected == null || selected.isCatalogAlias()) {
            Faces.error("inventory.error.product");
            return null;
        }
        try {
            String type = selected.getProductTypeCode();
            if ("CUENTA_PERFIL".equals(type)) return saveProfileAccount(selected);
            if ("CUENTA_COMPLETA".equals(type) || "SUSCRIPCION".equals(type)) return saveCompleteAccount(selected);
            if ("RECARGA".equals(type)) return saveTopUpStock(selected);
            if ("LICENCIA_DIGITAL".equals(type) || "TARJETA_DIGITAL".equals(type)) return saveCodeUnit(selected);
            Faces.error("inventory.error.product");
        } catch (RuntimeException e) {
            // Do not expose credentials or database details in the JSF message.
            Faces.error("inventory.error.save");
        }
        return null;
    }

    private String saveProfileAccount(ProductEntity selected) {
        if (!validEmail(email) || password == null || password.isBlank() || password.length() > 400) {
            Faces.error("inventory.error.fields");
            return null;
        }
        List<DigitalProfileEntity> list = new ArrayList<>();
        for (ProfileForm pf : profiles) {
            if (pf.getName() == null || pf.getName().isBlank()) continue;
            DigitalProfileEntity profile = new DigitalProfileEntity();
            profile.setProfileName(pf.getName().trim());
            profile.setEncryptedPasswordProfile(pf.getPin()); // Optional PIN is encrypted when present.
            profile.setDigitalProfileStatus(DigitalProfileStatus.disponible);
            list.add(profile);
        }
        if (list.isEmpty()) {
            Faces.error("inventory.error.noprofiles");
            return null;
        }
        if (list.size() > 10) {
            Faces.error("inventory.error.noprofiles");
            return null;
        }
        if (!initializeVault()) return null;
        DigitalAccountEntity account = new DigitalAccountEntity();
        account.setIdProduct(selected.getIdProduct());
        account.setAccountEmail(email.trim());
        account.setPaswordHash(password);
        account.setProfileCapacity(list.size());
        account.setStatus(DigitalAccountStatus.disponible);
        account.setCreatedBy(auth.getUserId());
        if (!Facades.admin().registerMainAccount(account, list)) {
            Faces.error("inventory.error.save");
            return null;
        }
        Faces.info("inventory.created", list.size());
        activeTab = "profiles";
        entryOpen = true;
        clearEntry();
        reload();
        return null;
    }

    private String saveCompleteAccount(ProductEntity selected) {
        if (!validEmail(email) || password == null || password.isBlank() || password.length() > 400) {
            Faces.error("inventory.error.fields");
            return null;
        }
        if (!initializeVault()) return null;
        String packed;
        try {
            packed = CompleteAccountCredential.pack(email, password);
        } catch (IllegalArgumentException invalid) {
            Faces.error("inventory.error.fields");
            return null;
        }
        if (!Facades.admin().registerDigitalUnit(selected.getIdProduct(), "cuenta_completa", packed, auth.getUserId())) {
            Faces.error("inventory.error.unit");
            return null;
        }
        Faces.info("inventory.unit.created");
        activeTab = "digital";
        entryOpen = true;
        clearEntry();
        reload();
        return null;
    }

    private String saveTopUpStock(ProductEntity selected) {
        if (unitQuantity == null || unitQuantity < 1 || unitQuantity > 1_000_000) {
            Faces.error("inventory.error.quantity");
            return null;
        }
        if (!Facades.admin().adjustStock(selected.getIdProduct(), "entrada", unitQuantity,
                "Registro de unidades gaming desde inventario", auth.getUserId())) {
            Faces.error("inventory.error.stock.save");
            return null;
        }
        Faces.info("inventory.stock.created", unitQuantity);
        activeTab = "recharge";
        entryOpen = true;
        clearEntry();
        reload();
        return null;
    }

    private String saveCodeUnit(ProductEntity selected) {
        if (unitCredential == null || unitCredential.isBlank() || unitCredential.trim().length() > 1000) {
            Faces.error("inventory.error.fields");
            return null;
        }
        if (!initializeVault()) return null;
        String unitClass = "LICENCIA_DIGITAL".equals(selected.getProductTypeCode()) ? "licencia" : "tarjeta";
        if (!Facades.admin().registerDigitalUnit(selected.getIdProduct(), unitClass, unitCredential, auth.getUserId())) {
            Faces.error("inventory.error.unit");
            return null;
        }
        Faces.info("inventory.unit.created");
        activeTab = "digital";
        entryOpen = true;
        clearEntry();
        reload();
        return null;
    }

    private boolean initializeVault() {
        try {
            SecretVault.initializeIfAbsent(Facades.admin().hasEncryptedInventoryCredentials());
        } catch (RuntimeException e) {
            Faces.error("inventory.error.key");
            return false;
        }
        return true;
    }

    private boolean validEmail(String value) {
        return value != null && value.trim().length() <= 254
                && value.trim().matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    }

    private void clearEntry() {
        productId = null;
        email = null;
        password = null;
        unitCredential = null;
        unitQuantity = 1;
        profiles = new ArrayList<>();
        profiles.add(new ProfileForm());
    }

    public ProductEntity getSelectedProduct() {
        if (productId == null) return null;
        return products.stream().filter(p -> p.getIdProduct() == productId).findFirst().orElse(null);
    }

    public boolean isProfileProduct() { return typeIs("CUENTA_PERFIL"); }
    public boolean isCompleteAccountProduct() { return typeIs("CUENTA_COMPLETA", "SUSCRIPCION"); }
    public boolean isTopUpProduct() { return typeIs("RECARGA"); }
    public boolean isCodeProduct() { return typeIs("LICENCIA_DIGITAL", "TARJETA_DIGITAL"); }
    public boolean isNoProductSelected() { return getSelectedProduct() == null; }

    private boolean typeIs(String... types) {
        ProductEntity selected = getSelectedProduct();
        if (selected == null || selected.getProductTypeCode() == null) return false;
        for (String type : types) if (type.equals(selected.getProductTypeCode())) return true;
        return false;
    }

    // ---------- edición / baja ----------
    public String edit(Map<String, Object> row) {
        activeTab = "profiles";
        editId = ((Number) row.get("idCuenta")).intValue();
        editEmail = (String) row.get("correoCuenta");
        editPassword = null;
        editStatus = DigitalAccountStatus.valueOf((String) row.get("estado"));
        return null;
    }

    public String cancelEdit() {
        editId = 0;
        return null;
    }

    public String update() {
        if (editPassword != null && !editPassword.isBlank()) {
            try {
                SecretVault.initializeIfAbsent(Facades.admin().hasEncryptedInventoryCredentials());
            } catch (RuntimeException e) {
                Faces.error("inventory.error.key");
                return null;
            }
        }
        DigitalAccountEntity acc = new DigitalAccountEntity();
        acc.setIdDigitalAcount(editId);
        acc.setAccountEmail(editEmail.trim());
        acc.setPaswordHash(editPassword); // vacío = no cambiar
        acc.setStatus(editStatus);
        acc.setCreatedBy(auth.getUserId());
        if (Facades.admin().editarCuentaInventario(acc)) {
            Faces.info("inventory.updated");
            editId = 0;
            reload();
        } else {
            Faces.error("inventory.error.save");
        }
        return null;
    }

    public String delete(int idCuenta) {
        if (Facades.admin().eliminarCuentaInventario(idCuenta, auth.getUserId())) {
            Faces.info("inventory.deleted");
            reload();
        } else {
            Faces.error("inventory.error.delete");
        }
        return null;
    }


    // ---------- Presentación del inventario: filtros y paginación de vista ----------
    public String toggleEntry() {
        entryOpen = !entryOpen;
        return null;
    }

    public String selectTab(String tab) {
        if ("profiles".equals(tab) || "digital".equals(tab) || "recharge".equals(tab)) activeTab = tab;
        return null;
    }

    public void refreshAccountFilters() { accountPage = 1; }
    public void refreshDigitalFilters() { digitalPage = 1; }
    public void refreshRechargeFilters() { rechargePage = 1; }

    public String resetAccountFilters() {
        accountSearch = "";
        accountStatusFilter = "all";
        accountPage = 1;
        return null;
    }

    public String resetDigitalFilters() {
        digitalSearch = "";
        digitalStatusFilter = "all";
        digitalTypeFilter = "all";
        digitalPage = 1;
        return null;
    }

    public String resetRechargeFilters() {
        rechargeSearch = "";
        rechargeStatusFilter = "all";
        rechargePage = 1;
        return null;
    }

    public String previousAccountPage() { accountPage = Math.max(1, accountPage - 1); return null; }
    public String nextAccountPage() { accountPage = Math.min(getAccountPageCount(), accountPage + 1); return null; }
    public String previousDigitalPage() { digitalPage = Math.max(1, digitalPage - 1); return null; }
    public String nextDigitalPage() { digitalPage = Math.min(getDigitalPageCount(), digitalPage + 1); return null; }
    public String previousRechargePage() { rechargePage = Math.max(1, rechargePage - 1); return null; }
    public String nextRechargePage() { rechargePage = Math.min(getRechargePageCount(), rechargePage + 1); return null; }

    public List<Map<String, Object>> getFilteredAccounts() {
        return filterRows(accounts, accountSearch, accountStatusFilter, null, "estado");
    }

    public List<Map<String, Object>> getAccountPageRows() {
        return page(getFilteredAccounts(), accountPage);
    }

    public List<Map<String, Object>> getFilteredDigitalUnits() {
        return filterRows(digitalUnits, digitalSearch, digitalStatusFilter, digitalTypeFilter, "estado");
    }

    public List<Map<String, Object>> getDigitalPageRows() {
        return page(getFilteredDigitalUnits(), digitalPage);
    }

    public List<Map<String, Object>> getFilteredRechargeInventory() {
        return filterRows(topUpInventory, rechargeSearch, rechargeStatusFilter, null, "estado");
    }

    public List<Map<String, Object>> getRechargePageRows() {
        return page(getFilteredRechargeInventory(), rechargePage);
    }

    private List<Map<String, Object>> filterRows(List<Map<String, Object>> rows, String search,
                                                  String status, String type, String statusKey) {
        String query = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        return rows.stream()
                .filter(row -> query.isEmpty() || String.valueOf(row.get("nombreProducto"))
                        .toLowerCase(Locale.ROOT).contains(query))
                .filter(row -> status == null || status.isBlank() || "all".equals(status)
                        || status.equals(String.valueOf(row.get(statusKey))))
                .filter(row -> type == null || type.isBlank() || "all".equals(type)
                        || type.equals(String.valueOf(row.get("clase"))))
                .toList();
    }

    private List<Map<String, Object>> page(List<Map<String, Object>> rows, int pageNumber) {
        int start = Math.max(0, pageNumber - 1) * PAGE_SIZE;
        if (start >= rows.size()) return List.of();
        return rows.subList(start, Math.min(rows.size(), start + PAGE_SIZE));
    }

    private int pageCount(List<Map<String, Object>> rows) {
        return Math.max(1, (rows.size() + PAGE_SIZE - 1) / PAGE_SIZE);
    }

    public int getAccountTotal() { return getFilteredAccounts().size(); }
    public int getAccountPageCount() { return pageCount(getFilteredAccounts()); }
    public int getDigitalTotal() { return getFilteredDigitalUnits().size(); }
    public int getDigitalPageCount() { return pageCount(getFilteredDigitalUnits()); }
    public int getRechargeTotal() { return getFilteredRechargeInventory().size(); }
    public int getRechargePageCount() { return pageCount(getFilteredRechargeInventory()); }

    public Map<String, Long> getProfileStats() { return inventorySummary.getOrDefault("profiles", java.util.Collections.emptyMap()); }
    public Map<String, Long> getDigitalStats() { return inventorySummary.getOrDefault("digital", java.util.Collections.emptyMap()); }
    public Map<String, Long> getRechargeStats() { return inventorySummary.getOrDefault("recharge", java.util.Collections.emptyMap()); }
    public boolean isSummaryAvailable() { return inventorySummary != null && !inventorySummary.isEmpty(); }
    public List<String> getAccountStatusValues() { return List.of("disponible", "ocupada", "suspendida", "agotada"); }
    public List<String> getDigitalStatuses() { return List.of("disponible", "reservada", "asignada", "bloqueada"); }
    public List<String> getDigitalTypes() { return List.of("cuenta_completa", "licencia", "tarjeta"); }
    public List<String> getRechargeStatuses() { return List.of("publicado", "agotado", "pausado"); }
    public int getPageSize() { return PAGE_SIZE; }

    public DigitalAccountStatus[] getStatuses() { return DigitalAccountStatus.values(); }
    public boolean isEditingAccount() { return editId > 0; }

    public String getActiveTab() { return activeTab; }
    public boolean isEntryOpen() { return entryOpen; }
    public String getAccountSearch() { return accountSearch; }
    public void setAccountSearch(String accountSearch) { this.accountSearch = accountSearch; }
    public String getAccountStatusFilter() { return accountStatusFilter; }
    public void setAccountStatusFilter(String accountStatusFilter) { this.accountStatusFilter = accountStatusFilter; }
    public int getAccountPage() { return accountPage; }
    public String getDigitalSearch() { return digitalSearch; }
    public void setDigitalSearch(String digitalSearch) { this.digitalSearch = digitalSearch; }
    public String getDigitalStatusFilter() { return digitalStatusFilter; }
    public void setDigitalStatusFilter(String digitalStatusFilter) { this.digitalStatusFilter = digitalStatusFilter; }
    public String getDigitalTypeFilter() { return digitalTypeFilter; }
    public void setDigitalTypeFilter(String digitalTypeFilter) { this.digitalTypeFilter = digitalTypeFilter; }
    public int getDigitalPage() { return digitalPage; }
    public String getRechargeSearch() { return rechargeSearch; }
    public void setRechargeSearch(String rechargeSearch) { this.rechargeSearch = rechargeSearch; }
    public String getRechargeStatusFilter() { return rechargeStatusFilter; }
    public void setRechargeStatusFilter(String rechargeStatusFilter) { this.rechargeStatusFilter = rechargeStatusFilter; }
    public int getRechargePage() { return rechargePage; }

    public List<Map<String, Object>> getAccounts() { return accounts; }
    public List<Map<String, Object>> getDigitalUnits() { return digitalUnits; }
    public List<ProductEntity> getProducts() { return products; }
    public List<ProfileForm> getProfiles() { return profiles; }
    public Integer getProductId() { return productId; }
    public void setProductId(Integer productId) { this.productId = productId; }
    public String getUnitCredential() { return unitCredential; }
    public void setUnitCredential(String unitCredential) { this.unitCredential = unitCredential; }
    public Integer getUnitQuantity() { return unitQuantity; }
    public void setUnitQuantity(Integer unitQuantity) { this.unitQuantity = unitQuantity; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
    public int getEditId() { return editId; }
    public String getEditEmail() { return editEmail; }
    public void setEditEmail(String editEmail) { this.editEmail = editEmail; }
    public String getEditPassword() { return editPassword; }
    public void setEditPassword(String editPassword) { this.editPassword = editPassword; }
    public DigitalAccountStatus getEditStatus() { return editStatus; }
    public void setEditStatus(DigitalAccountStatus editStatus) { this.editStatus = editStatus; }
}
