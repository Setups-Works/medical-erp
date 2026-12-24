package com.setupsworks.marunthagam.modules.party.service;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.repository.CustomerStore;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates one customer or retailer and records it in the audit trail. The one create path of the customer master: the
 * Customer import calls it today and the Add customer page (P6) will too. It does not check permissions: the caller
 * did (the Import centre checked {@code party.customer.create}), and the rules (field shapes, GSTIN, uniqueness) are
 * checked by the caller before, with the database constraints as the last line.
 */
@Service
class CustomerCreateService {

    private final CustomerStore store;
    private final AuditRecorder audit;
    private final Clock clock;

    CustomerCreateService(CustomerStore store, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional
    UUID create(CustomerStore.Values v) {
        UUID id = store.insert(TenantContext.requireTenantId(), v, TenantContext.userId().orElse(null), clock.instant());
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("type", v.partyType());
        after.put("code", v.code());
        after.put("name", v.name());
        after.put("printName", v.printName());
        after.put("gstin", v.gstin());
        after.put("stateCode", v.stateCode());
        after.put("phone", v.phone());
        after.put("creditDays", v.creditDays());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.CUSTOMER, id, "Added customer " + v.name())
                .after(after));
        return id;
    }
}
