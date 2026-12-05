package com.setupsworks.meno.modules.purchase.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import com.setupsworks.meno.modules.purchase.service.PurchaseDashboardService.PurchaseTile;
import com.setupsworks.meno.security.PermissionChecker;
import com.setupsworks.meno.security.TenantContext;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** The dashboard checks its permission and never invents a number while there is no PO, GRN or payment data. */
class PurchaseDashboardServiceTest {

    @Test
    void everyTileIsNotAvailableWithNoValue() {
        PermissionChecker permissions = Mockito.mock(PermissionChecker.class);
        PurchaseDashboardService service = new PurchaseDashboardService(permissions);

        var dashboard = TenantContext.callAs(UUID.randomUUID(), UUID.randomUUID(), service::get);

        Mockito.verify(permissions).require("purchase.dashboard.view");
        assertThat(dashboard.tiles()).extracting(PurchaseTile::key).containsExactly("OPEN_POS", "PENDING_GRNS",
                "PAYABLES_DUE", "PRICE_CHANGES");
        assertThat(dashboard.tiles()).allSatisfy(t -> {
            assertThat(t.status()).isEqualTo("NOT_AVAILABLE");
            assertThat(t.value()).isNull();
            assertThat(t.reason()).isNotBlank();
        });
    }
}
