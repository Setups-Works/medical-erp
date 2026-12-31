package com.setupsworks.marunthagam.modules.identity.api;

import java.math.BigDecimal;
import java.util.Optional;

/**
 * The most discount (percent of the line or bill) a role may give, as the current tenant set it on the Settings page.
 *
 * <p>Empty = this role has no role-level cap. The cap that applies at the counter is the smallest of the role's, the
 * item's and the party's (CALCULATIONS.md §8); anything above it needs an approval (PLT-19). This facade only reads
 * the role's part; the pricing / sales module combines them. Always for the tenant of the current request
 * ({@code TenantContext}), so there is no tenant parameter. The value has scale 2 and lies between 0 and 100.
 */
public interface RoleDiscountLimits {

    Optional<BigDecimal> maxDiscountPct(String roleCode);

    /** Strictest configured cap across the signed-in user's assigned roles; empty when none is set. */
    Optional<BigDecimal> currentUserMaxDiscountPct();
}
