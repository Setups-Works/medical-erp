package com.setupsworks.marunthagam.modules.identity.service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.audit.api.AuditPeople;
import com.setupsworks.marunthagam.modules.identity.domain.AppUser;
import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Names for the Audit report (/reports/audit): every person of the tenant, deactivated ones included. */
@Component
class AuditPeopleDirectory implements AuditPeople {

    private final AppUserRepository users;

    AuditPeopleDirectory(AppUserRepository users) {
        this.users = users;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, String> names(UUID tenantId) {
        Map<UUID, String> names = new LinkedHashMap<>();
        for (AppUser u : users.findByTenantId(tenantId)) {
            names.put(u.getId(), u.getFullName());
        }
        return names;
    }
}
