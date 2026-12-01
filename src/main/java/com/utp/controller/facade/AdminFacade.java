package com.utp.controller.facade;

import com.utp.controller.facade.interfaces.IAdminFacade;
import com.utp.model.dto.*;
import com.utp.model.entity.*;
import com.utp.persistence.dao.*;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;

public class AdminFacade implements IAdminFacade {
    private final SaleDAO saleDAO =  new SaleDAO();
    private final PaymentReviewDAO paymentReviewDAO = new PaymentReviewDAO();
    private final DispatchDAO dispatchDAO = new DispatchDAO();
    private final InventoryDAO inventoryDAO = new InventoryDAO();
    private final CatalogDAO catalogDAO = new CatalogDAO();
    private final UserDAO userDAO = new UserDAO();
    private final StatsDAO statsDAO = new StatsDAO();

    @Override
    public boolean addProduct(ProductEntity producto) {
        return inventoryDAO.createProduct(producto); // crea también su fila de inventario
    }

    @Override
    public boolean registerMainAccount(DigitalAccountEntity account, List<DigitalProfileEntity> profiles) {
        return inventoryDAO.registerDigitalAccount(account, profiles);
    }

    @Override
    public boolean registerDigitalUnit(int productId, String unitClass, String credential, int responsibleId) {
        return inventoryDAO.registerDigitalUnit(productId, unitClass, credential, responsibleId);
    }

    @Override
    public boolean hasEncryptedInventoryCredentials() {
        return inventoryDAO.hasEncryptedCredentials();
    }

    @Override
    public List<SaleDTO> getOrderTry() {
        return saleDAO.listGlobalSales("pago_en_revision");
    }

    @Override
    public List<SaleDTO> getSalesForEmployee(int idEmployee) {
        return saleDAO.listSaleByEmployee(idEmployee);
    }

    @Override
    public boolean validatePaymentAndShip(int idPay, int idSale, int idEmployeeValidator, String result) {
        boolean reviewed = paymentReviewDAO.validate(idPay, idSale, idEmployeeValidator, result);
        if (reviewed && "aprobado".equals(result)) {
            // La venta pasa a preparación. Los servicios manuales requieren que el personal
            // complete la atención; las credenciales solo se asignan desde inventario disponible.
            dispatchDAO.assignAutomaticProfileToSale(idSale, idEmployeeValidator);
            saleDAO.markFulfilledSale(idSale, idEmployeeValidator);
        }
        return reviewed;
    }
    @Override
    public boolean retryAutomaticDelivery(int idSale, int idEmployee) {
        boolean assigned = dispatchDAO.assignAutomaticProfileToSale(idSale, idEmployee);
        boolean fulfilled = saleDAO.markFulfilledSale(idSale, idEmployee);
        return assigned || fulfilled;
    }
    @Override
    public boolean completeManualService(int idSale, int idEmployee) {
        return dispatchDAO.completeManualRequests(idSale, idEmployee);
    }

    @Override
    public boolean createDiscountCampaing(String name, double percentaje, int idAdmin) {
        return catalogDAO.insertCampaing(name, percentaje, idAdmin);
    }

    @Override
    public boolean generateCouponForCustomer(int idCampania, int idClient, int idEmployeeGenerator) {
        return catalogDAO.assignCouponToCustomer(idCampania, idClient, idEmployeeGenerator);
    }

    @Override
    public List<ProductEntity> getAllProductsForAdmin() throws SQLException {
        return catalogDAO.getAllProductsForAdmin();
    }

    @Override
    public List<CategoryEntity> getCategories() throws SQLException {
        return catalogDAO.getCategories();
    }

    @Override
    public List<ProductTypeEntity> getProductTypes() throws SQLException {
        return catalogDAO.getProductTypes();

    }

    @Override
    public boolean updateProduct(ProductEntity producto) {
        return catalogDAO.updateProduct(producto);
    }

    @Override
    public boolean adjustStock(int idProducto, String direction, int quantity, String reason, int responsibleId) {
        return inventoryDAO.adjustStock(idProducto, direction, quantity, reason, responsibleId);
    }

    @Override
    public List<Map<String, Object>> listStockMovements(int idProducto, int limit) {
        return inventoryDAO.listStockMovements(idProducto, limit);
    }

    @Override
    public boolean setProductStatus(int idProducto, String status) {
        return catalogDAO.setProductStatus(idProducto, status);
    }

    @Override
    public boolean pauseProduct(int idProduct) {
        return catalogDAO.pauseProduct(idProduct);
    }

    @Override
    public String deleteOrPauseProduct(int idProduct) {
        return catalogDAO.deleteOrPauseProduct(idProduct);
    }

    @Override
    public List<Map<String, Object>> listarCuentasInventario() {
        return inventoryDAO.listInventoryAccounts();
    }

    @Override
    public List<Map<String, Object>> listarUnidadesDigitalesInventario() {
        return inventoryDAO.listDigitalUnits();
    }

    @Override
    public Map<String, Map<String, Long>> loadInventorySummary() {
        return inventoryDAO.loadInventorySummary();
    }

    @Override
    public List<Map<String, Object>> listarInventarioRecargas() {
        return inventoryDAO.listTopUpInventory();
    }

    @Override
    public boolean editarCuentaInventario(DigitalAccountEntity account) {
        return inventoryDAO.updateDigitalAccount(account);
    }

    @Override
    public boolean eliminarCuentaInventario(int idCuenta, int responsibleId) {
        return inventoryDAO.deleteDigitalAccount(idCuenta, responsibleId);
    }

    @Override
    public List<CredentialDeliveredDTO> getCredentialsByClient(int idClient) {
        return inventoryDAO.getCredentialsByClient(idClient);
    }

    @Override
    public List<CampaniaDTO> listarCampanias() {
        return catalogDAO.listarCampanias();
    }

    @Override
    public boolean editarCampania(int idCampania, String nombre, double porcentaje, String estado) {
        return catalogDAO.editarCampania(idCampania, nombre, porcentaje, estado);
    }

    @Override
    public boolean saveCampaign(String name, String type, double amount, java.time.LocalDate start,
                                java.time.LocalDate end, String status, int adminId, Integer campaignId) {
        return catalogDAO.saveCampaign(name, type, amount, start, end, status, adminId, campaignId);
    }

    @Override
    public boolean setCampaignState(int campaignId, String state, int adminId) {
        return catalogDAO.setCampaignState(campaignId, state, adminId);
    }

    @Override
    public String deleteOrDeactivateCampaign(int campaignId, int adminId) {
        return catalogDAO.deleteOrDeactivateCampaign(campaignId, adminId);
    }

    @Override
    public boolean eliminarCampania(int idCampania) {
        return catalogDAO.eliminarCampania(idCampania);
    }

    @Override
    public List<CuponDTO> listarCupones() {
        return catalogDAO.listarCupones();
    }

    @Override
    public boolean generarCupon(int idCampania, String codigo, Integer limiteUsos, int idAdmin) {
        return catalogDAO.generarCupon(idCampania, codigo, limiteUsos, idAdmin);
    }

    @Override
    public boolean generarCupon(int idCampania, String codigo, Integer limiteUsos, Integer perCustomerLimit, int adminId) {
        return catalogDAO.generarCupon(idCampania, codigo, limiteUsos, perCustomerLimit, adminId);
    }

    @Override
    public boolean editarCupon(int idCupon, String codigo, Integer limiteUsos, String estado) {
        return catalogDAO.editarCupon(idCupon, codigo, limiteUsos, estado);
    }

    @Override
    public boolean editarCupon(int idCupon, String codigo, Integer limiteUsos, Integer perCustomerLimit,
                               String estado, int adminId) {
        return catalogDAO.editarCupon(idCupon, codigo, limiteUsos, perCustomerLimit, estado, adminId);
    }

    @Override
    public boolean eliminarCupon(int idCupon) {
        return catalogDAO.eliminarCupon(idCupon);
    }

    @Override
    public String deleteOrDeactivateCoupon(int idCupon, int adminId) {
        return catalogDAO.deleteOrDeactivateCoupon(idCupon, adminId);
    }

    @Override
    public List<ClienteDTO> listarClientes() {
        return userDAO.listarClientes();
    }

    @Override
    public boolean editarCliente(int idUsuario, String nombres, String apellidos, String correo, String telefono, String estado) {
        return userDAO.editarCliente(idUsuario, nombres, apellidos, correo, telefono, estado);
    }

    @Override
    public List<SaleDTO> getProcessedSales() {
        return saleDAO.listProcessedSales();
    }

    @Override
    public Map<String, Object> getDashboardStats() {
        return statsDAO.dashboard();
    }

    @Override
    public Map<String, Object> getEmployeeDashboardStats(int userId) {
        return statsDAO.employeeDashboard(userId);
    }

    @Override
    public Map<String, Integer> getSalesByStatus() {
        return statsDAO.salesByStatus();
    }

    @Override
    public List<Map<String, Object>> listEmployees() throws SQLException {
        return userDAO.listEmployees();
    }

    @Override
    public boolean updateEmployee(int idEmpleado, String nombres, String apellidos, String correo, String telefono,
                                  String codigo, String estadoLaboral, String estadoUsuario) throws SQLException {
        return userDAO.updateEmployee(idEmpleado, nombres, apellidos, correo, telefono, codigo, estadoLaboral, estadoUsuario);
    }

    @Override
    public boolean deleteEmployee(int idEmpleado) throws SQLException {
        return userDAO.deleteEmployee(idEmpleado);
    }

    @Override
    public boolean areEmployeesEnabled() { return userDAO.areEmployeesEnabled(); }

    @Override
    public boolean setEmployeesEnabled(boolean enabled, int adminId) {
        return userDAO.setEmployeesEnabled(enabled, adminId);
    }

    @Override
    public boolean bloquearCliente(int idUsuario) {
        return userDAO.bloquearCliente(idUsuario);
    }

    @Override
    public String deleteOrDeactivateClient(int idUsuario) {
        return userDAO.deleteOrDeactivateClient(idUsuario);
    }

}
