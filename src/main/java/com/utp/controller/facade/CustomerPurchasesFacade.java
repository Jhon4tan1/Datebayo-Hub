package com.utp.controller.facade;

import com.utp.controller.facade.interfaces.ICustomerPurchaseFacade;
import com.utp.model.dto.CartDTO;
import com.utp.model.dto.CredentialDeliveredDTO;
import com.utp.model.dto.CuponDTO;
import com.utp.model.entity.PayEntity;
import com.utp.model.entity.SaleEntity;
import com.utp.model.entity.VoucherPayEntity;
import com.utp.persistence.dao.CatalogDAO;
import com.utp.persistence.dao.DispatchDAO;
import com.utp.persistence.dao.PurchaseDAO;
import com.utp.persistence.dao.SaleDAO;

import java.sql.SQLException;
import java.util.List;

/** Fachada de compras: coordina venta + comprobante de pago + cupón. */
public class CustomerPurchasesFacade implements ICustomerPurchaseFacade {

    private final SaleDAO saleDAO = new SaleDAO();
    private final PurchaseDAO purchaseDAO = new PurchaseDAO();
    private final DispatchDAO dispatchDAO = new DispatchDAO();
    private final CatalogDAO catalogDAO = new CatalogDAO();

    @Override
    public boolean makePurchase(int idClient, CartDTO cart, PayEntity pay, VoucherPayEntity voucher, double discountForCupon) {
        return makePurchase(idClient, cart, pay, voucher, discountForCupon, null);
    }

    @Override
    public boolean makePurchase(int idClient, CartDTO cart, PayEntity pay, VoucherPayEntity voucher,
                                double discount, Integer idCupon) {
        // No se confía en el monto ni descuento enviados desde la vista o la sesión.
        // PurchaseDAO recalcula precios, cupón, total y stock dentro de una transacción.
        return purchaseDAO.register(idClient, cart, pay, voucher, idCupon);
    }

    @Override
    public CuponDTO findValidCoupon(String code) {
        return catalogDAO.findValidCoupon(code);
    }

    @Override
    public CuponDTO findValidCoupon(String code, Integer clientId) {
        return catalogDAO.findValidCoupon(code, clientId);
    }

    @Override
    public List<SaleEntity> viewPurchaseHistory(int idClient) {
        try {
            return saleDAO.viewPurchaseHistory(idClient);
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }
    @Override
    public boolean cancelPendingSale(int idSale, int idClient) {
        return saleDAO.cancelPendingSale(idSale, idClient);
    }
    @Override
    public List<CredentialDeliveredDTO> accessMyPurchasedAccounts(int idSale, int idClient) {
        return dispatchDAO.getCredentialForSale(idSale, idClient);
    }
}
