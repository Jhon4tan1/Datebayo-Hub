package com.utp.i18n;

import com.utp.web.bean.CatalogAdminBean;

import com.utp.util.enums.ProductStatus;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

class CatalogAdminBeanTest {
    @Test
    void onlyDraftPublishedAndPausedCanBeSelectedManually() {
        CatalogAdminBean bean = new CatalogAdminBean();
        assertArrayEquals(new ProductStatus[]{ProductStatus.borrador, ProductStatus.publicado, ProductStatus.pausado},
                bean.getStatuses());
    }
}
