package com.utp.controller.facade.interfaces;

import com.utp.model.dto.CartDTO;
import com.utp.model.dto.CredentialDeliveredDTO;
import com.utp.model.dto.CuponDTO;
import com.utp.model.entity.PayEntity;
import com.utp.model.entity.SaleEntity;
import com.utp.model.entity.VoucherPayEntity;

import java.util.List;

public interface ICustomerPurchaseFacade {
    boolean makePurchase(int idClient, CartDTO cart, PayEntity pay, VoucherPayEntity voucher, double discountForCupon);
    /** Compra aplicando un cupón válido (idCupon puede ser null si no se usó). */
    boolean makePurchase(int idClient, CartDTO cart, PayEntity pay, VoucherPayEntity voucher,
                         double discount, Integer idCupon);

    /** Devuelve el cupón si es válido hoy (activo, campaña vigente, con usos disponibles) o null. */
    CuponDTO findValidCoupon(String code);
    CuponDTO findValidCoupon(String code, Integer clientId);

    List<SaleEntity> viewPurchaseHistory(int idClient);
    boolean cancelPendingSale(int idSale, int idClient);
    List<CredentialDeliveredDTO> accessMyPurchasedAccounts(int idSale, int idClient);
}
