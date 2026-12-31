package com.setupsworks.marunthagam.modules.pricing.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogDiscountCaps;
import com.setupsworks.marunthagam.modules.identity.api.RoleDiscountLimits;
import com.setupsworks.marunthagam.modules.party.api.PartyDiscounts;
import com.setupsworks.marunthagam.modules.party.api.PartyDiscounts.Defaults;
import com.setupsworks.marunthagam.modules.pricing.api.DiscountLimit;
import com.setupsworks.marunthagam.modules.pricing.dto.request.DiscountPolicyRequest;
import com.setupsworks.marunthagam.modules.pricing.dto.response.DiscountPolicyResponse;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Evaluates configured caps without changing an invoice; the controller checks the permission. */
@Service
public class DiscountPolicyService implements DiscountLimit {

    private static final Pattern PERCENT = Pattern.compile("^\\d{1,3}(\\.\\d{1,2})?$");
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final CatalogDiscountCaps catalog;
    private final PartyDiscounts parties;
    private final RoleDiscountLimits roles;
    private final SettingsFacade settings;

    DiscountPolicyService(CatalogDiscountCaps catalog, PartyDiscounts parties, RoleDiscountLimits roles,
            SettingsFacade settings) {
        this.catalog = catalog;
        this.parties = parties;
        this.roles = roles;
        this.settings = settings;
    }

    /**
     * The limit a bill is held to. The business-wide highest discount and the person's role limit always apply; the
     * medicine's and the customer's caps join them only while {@code pricing.discount_caps_enabled} is on.
     */
    @Override
    @Transactional(readOnly = true)
    public BigDecimal maximumPct(UUID itemId, UUID partyId) {
        List<BigDecimal> caps = new ArrayList<>();
        caps.add(BigDecimal.valueOf(settings.number("pricing.max_discount_percent")));
        roles.currentUserMaxDiscountPct().ifPresent(caps::add);
        if (settings.flag("pricing.discount_caps_enabled")) {
            UUID tenantId = TenantContext.requireTenantId();
            catalog.forItem(tenantId, itemId).map(CatalogDiscountCaps.ItemCaps::maxDiscountPct)
                    .ifPresent(caps::add);
            if (partyId != null) {
                parties.of(tenantId, partyId).map(Defaults::maxDiscountPct).ifPresent(caps::add);
            }
        }
        return caps.stream().min(BigDecimal::compareTo).orElse(HUNDRED);
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.Map<UUID, BigDecimal> maximumPct(java.util.Collection<UUID> itemIds) {
        BigDecimal general = BigDecimal.valueOf(settings.number("pricing.max_discount_percent"));
        BigDecimal base = roles.currentUserMaxDiscountPct().map(general::min).orElse(general);
        boolean perItem = settings.flag("pricing.discount_caps_enabled");
        UUID tenantId = TenantContext.requireTenantId();
        java.util.Map<UUID, BigDecimal> out = new java.util.HashMap<>();
        for (UUID itemId : itemIds) {
            out.put(itemId, !perItem ? base : catalog.forItem(tenantId, itemId).map(CatalogDiscountCaps.ItemCaps::maxDiscountPct)
                    .map(base::min).orElse(base));
        }
        return out;
    }

    @Transactional(readOnly = true)
    public DiscountPolicyResponse evaluate(DiscountPolicyRequest request) {
        BigDecimal requested = percent(request.discountPct());
        if (!settings.flag("pricing.discount_caps_enabled")) {
            return new DiscountPolicyResponse(false, text(requested), null, true, false);
        }

        UUID tenantId = TenantContext.requireTenantId();
        CatalogDiscountCaps.ItemCaps item = catalog.forItem(tenantId, request.itemId())
                .orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "PRICING_ITEM_NOT_FOUND",
                        "This medicine doesn't exist."));
        List<BigDecimal> caps = new ArrayList<>();
        if (item.maxDiscountPct() != null) {
            caps.add(item.maxDiscountPct());
        }
        if (request.partyId() != null) {
            Defaults party = parties.of(tenantId, request.partyId())
                    .orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "PRICING_PARTY_NOT_FOUND",
                            "This customer doesn't exist."));
            if (party.maxDiscountPct() != null) {
                caps.add(party.maxDiscountPct());
            }
        }
        roles.currentUserMaxDiscountPct().ifPresent(caps::add);
        caps.add(BigDecimal.valueOf(settings.number("pricing.max_discount_percent")));

        BigDecimal maximum = caps.stream().min(BigDecimal::compareTo).orElse(HUNDRED);
        boolean allowed = requested.compareTo(maximum) <= 0;
        return new DiscountPolicyResponse(true, text(requested), text(maximum), allowed, !allowed);
    }

    private static BigDecimal percent(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (!PERCENT.matcher(value).matches()) {
            throw invalid();
        }
        BigDecimal pct = new BigDecimal(value);
        if (pct.signum() < 0 || pct.compareTo(HUNDRED) > 0) {
            throw invalid();
        }
        return pct.setScale(2, RoundingMode.HALF_UP);
    }

    private static String text(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static MarunthagamException invalid() {
        return new MarunthagamException(ErrorKind.INVALID, "PRICING_DISCOUNT_INVALID",
                "Enter a discount from 0 to 100, with up to 2 decimals.")
                .setProperty("field", "discountPct");
    }
}
