package com.utp.controller.facade.interfaces;

import com.utp.model.dto.*;
import com.utp.model.entity.*;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;

public interface IAdminFacade {
    // Gestión de Catálogo e Inventario
    boolean addProduct(ProductEntity producto);
    boolean registerMainAccount(DigitalAccountEntity account, List<DigitalProfileEntity> profiles);
    boolean registerDigitalUnit(int productId, String unitClass, String credential, int responsibleId);
    boolean hasEncryptedInventoryCredentials();

    // Gestión de Ventas y Pagos
    List<SaleDTO> getOrderTry();
    List<SaleDTO> getSalesForEmployee(int idEmployee);
    boolean validatePaymentAndShip(int idPay, int idSale, int idEmployeeValidator, String result);
    boolean completeManualService(int idSale, int idEmployee);
    boolean retryAutomaticDelivery(int idSale, int idEmployee);

    // Gestión de Cupones
    boolean createDiscountCampaing(String name, double percentaje, int idAdmin);
    boolean generateCouponForCustomer(int idCampania, int idClient, int idEmployeeGenerator);

    //Gestion de Productos
    List<ProductEntity> getAllProductsForAdmin() throws SQLException;
    List<CategoryEntity> getCategories() throws SQLException;
    List<ProductTypeEntity> getProductTypes() throws SQLException;
    boolean updateProduct(ProductEntity producto);
    boolean adjustStock(int idProducto, String direction, int quantity, String reason, int responsibleId);
    List<Map<String, Object>> listStockMovements(int idProducto, int limit);
    boolean setProductStatus(int idProducto, String status);
    boolean pauseProduct(int idProduct);
    String deleteOrPauseProduct(int idProduct);

    List<Map<String, Object>> listarCuentasInventario();
    List<Map<String, Object>> listarUnidadesDigitalesInventario();
    Map<String, Map<String, Long>> loadInventorySummary();
    List<Map<String, Object>> listarInventarioRecargas();
    boolean editarCuentaInventario(DigitalAccountEntity account);
    boolean eliminarCuentaInventario(int idCuenta, int responsibleId);
    List<CredentialDeliveredDTO> getCredentialsByClient(int idClient);

    List<CampaniaDTO> listarCampanias();
    boolean editarCampania(int idCampania, String nombre, double porcentaje, String estado);
    boolean saveCampaign(String name, String type, double amount, java.time.LocalDate start,
                         java.time.LocalDate end, String status, int adminId, Integer campaignId);
    boolean setCampaignState(int campaignId, String state, int adminId);
    String deleteOrDeactivateCampaign(int campaignId, int adminId);
    boolean eliminarCampania(int idCampania);
    List<CuponDTO> listarCupones();

    boolean generarCupon(int idCampania, String codigo, Integer limiteUsos, int idAdmin);
    boolean generarCupon(int idCampania, String codigo, Integer limiteUsos, Integer perCustomerLimit, int idAdmin);
    boolean editarCupon(int idCupon, String codigo, Integer limiteUsos, String estado);
    boolean editarCupon(int idCupon, String codigo, Integer limiteUsos, Integer perCustomerLimit, String estado, int adminId);
    boolean eliminarCupon(int idCupon);
    String deleteOrDeactivateCoupon(int idCupon, int adminId);

    List<ClienteDTO> listarClientes();
    boolean editarCliente(int idUsuario, String nombres, String apellidos, String correo, String telefono, String estado);
    boolean bloquearCliente(int idUsuario);
    String deleteOrDeactivateClient(int idUsuario);

    // Pedidos, estadísticas y empleados (APF3)
    List<SaleDTO> getProcessedSales();
    Map<String, Object> getDashboardStats();
    Map<String, Object> getEmployeeDashboardStats(int userId);
    Map<String, Integer> getSalesByStatus();
    List<Map<String, Object>> listEmployees() throws SQLException;
    boolean updateEmployee(int idEmpleado, String nombres, String apellidos, String correo, String telefono,
                           String codigo, String estadoLaboral, String estadoUsuario) throws SQLException;
    boolean deleteEmployee(int idEmpleado) throws SQLException;
    boolean areEmployeesEnabled();
    boolean setEmployeesEnabled(boolean enabled, int adminId);
}
