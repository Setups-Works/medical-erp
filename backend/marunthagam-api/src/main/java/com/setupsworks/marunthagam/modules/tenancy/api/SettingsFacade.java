package com.setupsworks.marunthagam.modules.tenancy.api;

/**
 * Typed read of the signed-in tenant's settings (VALIDATION_AND_BUSINESS_RULES.md §3: business values come from
 * configuration, never from code). Keys and their types, limits and defaults are rows in {@code setting_definition};
 * the tenant's own value, when set, is in {@code tenant_setting}, otherwise the default applies.
 *
 * <p>Always the tenant of the current request or job ({@code TenantContext}); there is deliberately no tenant
 * parameter, because RLS would hide another tenant's rows and the caller would silently get defaults. Background
 * jobs set the tenant per iteration (MULTI_TENANCY.md rule 6).
 *
 * <p>An unknown key or a read with the wrong type is a programming error: {@link IllegalArgumentException}.
 */
public interface SettingsFacade {

    /** A {@code BOOLEAN} setting, e.g. {@code stock.fefo_default}. */
    boolean flag(String key);

    /** An {@code INTEGER} setting, e.g. {@code stock.near_expiry_days}. */
    int number(String key);

    /** A {@code LIST} setting: the chosen option's code, e.g. {@code stock.negative_policy} → {@code BLOCK}. */
    String option(String key);

    /** A {@code TEXT} setting: free text (possibly empty), e.g. {@code invoice.terms}. */
    String text(String key);
}
