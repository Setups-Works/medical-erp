package com.setupsworks.marunthagam.modules.identity.service;

import java.util.UUID;

import org.springframework.stereotype.Component;

import com.setupsworks.marunthagam.modules.identity.repository.SandboxStore;
import com.setupsworks.marunthagam.modules.notification.api.OutboundPolicy;

/** PLT-38: a practice copy sends nothing. Separate from {@link SandboxService} so the senders depend on nothing that sends. */
@Component
class SandboxOutboundPolicy implements OutboundPolicy {

    private final SandboxStore store;

    SandboxOutboundPolicy(SandboxStore store) {
        this.store = store;
    }

    @Override
    public boolean blocked(UUID tenantId) {
        return store.isSandbox(tenantId);
    }
}
