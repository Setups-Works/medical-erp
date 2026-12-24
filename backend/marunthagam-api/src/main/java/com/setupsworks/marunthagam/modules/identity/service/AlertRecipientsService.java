package com.setupsworks.marunthagam.modules.identity.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.identity.repository.AppUserRepository;
import com.setupsworks.marunthagam.modules.notification.api.AlertRecipients;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link AlertRecipients}: lets modules that identity depends on (tenancy) find the holders of a permission without depending on identity. */
@Service
class AlertRecipientsService implements AlertRecipients {

    private final AppUserRepository users;

    AlertRecipientsService(AppUserRepository users) {
        this.users = users;
    }

    @Override
    @Transactional(readOnly = true)
    public List<UUID> holdersOf(UUID tenantId, String permission) {
        return users.findActiveIdsWithPermission(tenantId, permission);
    }
}
