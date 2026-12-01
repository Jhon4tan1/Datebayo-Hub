package com.utp.web.util;

import com.utp.controller.facade.AdminFacade;
import com.utp.controller.facade.AuthFacade;
import com.utp.controller.facade.CustomerPurchasesFacade;
import com.utp.controller.facade.StoreFacade;
import com.utp.controller.facade.interfaces.IAdminFacade;
import com.utp.controller.facade.interfaces.IAuthFacade;
import com.utp.controller.facade.interfaces.ICustomerPurchaseFacade;
import com.utp.controller.facade.interfaces.IStoreFacade;

/**
 * Acceso único a las fachadas (patrón Facade del APF2).
 * Son objetos sin estado, así que se comparten y los managed beans no necesitan
 * guardarlos como campos (evita problemas de serialización de sesión/vista).
 */
public final class Facades {

    private static final IAuthFacade AUTH = new AuthFacade();
    private static final IStoreFacade STORE = new StoreFacade();
    private static final ICustomerPurchaseFacade PURCHASES = new CustomerPurchasesFacade();
    private static final IAdminFacade ADMIN = new AdminFacade();

    private Facades() { }

    public static IAuthFacade auth() { return AUTH; }
    public static IStoreFacade store() { return STORE; }
    public static ICustomerPurchaseFacade purchases() { return PURCHASES; }
    public static IAdminFacade admin() { return ADMIN; }
}
