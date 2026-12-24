package com.setupsworks.marunthagam.modules.tenancy.domain;

/**
 * Who a support access grant is for: Marunthagam support staff, or the implementation partner linked by the sign-up partner
 * code. The one Java list behind the {@code ck_support_grant_kind} CHECK (V202612171700); change both together.
 */
public enum SupportGrantee {
    SUPPORT, PARTNER
}
