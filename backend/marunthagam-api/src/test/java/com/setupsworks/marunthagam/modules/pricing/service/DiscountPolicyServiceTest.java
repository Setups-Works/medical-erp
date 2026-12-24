package com.setupsworks.marunthagam.modules.pricing.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogDiscountCaps;
import com.setupsworks.marunthagam.modules.identity.api.RoleDiscountLimits;
import com.setupsworks.marunthagam.modules.party.api.PartyDiscounts;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class DiscountPolicyServiceTest {

    @Test
    void disabledPolicyDoesNotReadCapsOrRejectTheRequest() {
        CatalogDiscountCaps catalog = Mockito.mock(CatalogDiscountCaps.class);
        PartyDiscounts parties = Mockito.mock(PartyDiscounts.class);
        RoleDiscountLimits roles = Mockito.mock(RoleDiscountLimits.class);
        SettingsFacade settings = Mockito.mock(SettingsFacade.class);
        PermissionChecker permissions = Mockito.mock(PermissionChecker.class);
        Mockito.when(settings.flag("pricing.discount_caps_enabled")).thenReturn(false);
        DiscountPolicyService service = new DiscountPolicyService(catalog, parties, roles, settings, permissions);

        var result = service.evaluate(new DiscountPolicyService.Request(UUID.randomUUID(), null, "100"));

        assertThat(result.enabled()).isFalse();
        assertThat(result.allowed()).isTrue();
        assertThat(result.approvalRequired()).isFalse();
        Mockito.verify(permissions).require(DiscountPolicyService.EVALUATE);
        Mockito.verifyNoInteractions(catalog, parties, roles);
    }

    @Test
    void enabledPolicyUsesTheStrictestConfiguredCap() {
        CatalogDiscountCaps catalog = Mockito.mock(CatalogDiscountCaps.class);
        PartyDiscounts parties = Mockito.mock(PartyDiscounts.class);
        RoleDiscountLimits roles = Mockito.mock(RoleDiscountLimits.class);
        SettingsFacade settings = Mockito.mock(SettingsFacade.class);
        PermissionChecker permissions = Mockito.mock(PermissionChecker.class);
        UUID tenantId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        UUID partyId = UUID.randomUUID();
        Mockito.when(settings.flag("pricing.discount_caps_enabled")).thenReturn(true);
        Mockito.when(settings.number("pricing.max_discount_percent")).thenReturn(20);
        Mockito.when(catalog.forItem(tenantId, itemId))
                .thenReturn(Optional.of(new CatalogDiscountCaps.ItemCaps(new BigDecimal("15"))));
        Mockito.when(parties.of(tenantId, partyId))
                .thenReturn(Optional.of(new PartyDiscounts.Defaults(null, null, null, new BigDecimal("8"))));
        Mockito.when(roles.currentUserMaxDiscountPct()).thenReturn(Optional.of(new BigDecimal("10")));
        DiscountPolicyService service = new DiscountPolicyService(catalog, parties, roles, settings, permissions);

        var result = TenantContext.callAs(tenantId, UUID.randomUUID(),
                () -> service.evaluate(new DiscountPolicyService.Request(itemId, partyId, "8.01")));

        assertThat(result.enabled()).isTrue();
        assertThat(result.maxDiscountPct()).isEqualTo("8.00");
        assertThat(result.allowed()).isFalse();
        assertThat(result.approvalRequired()).isTrue();
    }

    @Test
    void invalidDiscountIsRejectedAsAFieldError() {
        CatalogDiscountCaps catalog = Mockito.mock(CatalogDiscountCaps.class);
        PartyDiscounts parties = Mockito.mock(PartyDiscounts.class);
        RoleDiscountLimits roles = Mockito.mock(RoleDiscountLimits.class);
        SettingsFacade settings = Mockito.mock(SettingsFacade.class);
        PermissionChecker permissions = Mockito.mock(PermissionChecker.class);
        Mockito.when(settings.flag("pricing.discount_caps_enabled")).thenReturn(false);
        DiscountPolicyService service = new DiscountPolicyService(catalog, parties, roles, settings, permissions);

        assertThatThrownBy(() -> service.evaluate(
                new DiscountPolicyService.Request(UUID.randomUUID(), null, "100.001")))
                .isInstanceOf(MarunthagamException.class)
                .satisfies(e -> {
                    MarunthagamException problem = (MarunthagamException) e;
                    assertThat(problem.code()).isEqualTo("PRICING_DISCOUNT_INVALID");
                    assertThat(problem.properties()).containsEntry("field", "discountPct");
                });
    }
}
