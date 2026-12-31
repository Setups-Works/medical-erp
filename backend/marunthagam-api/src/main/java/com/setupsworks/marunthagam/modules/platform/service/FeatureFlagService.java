package com.setupsworks.marunthagam.modules.platform.service;

import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.platform.api.FeatureFlags;
import com.setupsworks.marunthagam.modules.platform.repository.ReleaseStore;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The flags as the signed-in business sees them (PLT-39). Needs only a signed-in person; the tenant comes from the
 * token and RLS limits the per-tenant rows to it. See {@link ReleaseAdminService} for the rule.
 */
@Service
public class FeatureFlagService implements FeatureFlags {

    public static final String EARLY_ACCESS = "EARLY_ACCESS";

    public record ResolvedFlags(String channel, Map<String, Boolean> flags) {
    }

    private final ReleaseStore store;

    FeatureFlagService(ReleaseStore store) {
        this.store = store;
    }

    @Transactional(readOnly = true)
    public ResolvedFlags forMe() {
        UUID tenantId = TenantContext.requireTenantId();
        return new ResolvedFlags(store.channelOf(tenantId), resolve(tenantId, store.channelOf(tenantId)));
    }

    @Override
    @Transactional(readOnly = true)
    public boolean enabled(String code) {
        return Boolean.TRUE.equals(resolved().get(code));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, Boolean> resolved() {
        UUID tenantId = TenantContext.requireTenantId();
        return resolve(tenantId, store.channelOf(tenantId));
    }

    private Map<String, Boolean> resolve(UUID tenantId, String channel) {
        Map<String, Boolean> overrides = store.overridesOf(tenantId);
        Map<String, Boolean> out = new TreeMap<>();
        store.flags().forEach(f -> out.put(f.code(), overrides.getOrDefault(f.code(),
                f.enabled() || (EARLY_ACCESS.equals(channel) && f.earlyAccessEnabled()))));
        return out;
    }
}
