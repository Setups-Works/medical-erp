package com.setupsworks.marunthagam.modules.tenancy.service;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.setupsworks.marunthagam.modules.notification.api.BusinessName;
import com.setupsworks.marunthagam.modules.tenancy.api.TenantFacade;

/** Signs outgoing messages with the business's display name. */
@Component
class TenantBusinessName implements BusinessName {

    private final TenantFacade tenants;

    TenantBusinessName(TenantFacade tenants) {
        this.tenants = tenants;
    }

    @Override
    public Optional<String> of(UUID tenantId) {
        return tenants.displayName(tenantId);
    }
}
