package com.setupsworks.marunthagam.modules.party.service;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.domain.PartyDetails;
import com.setupsworks.marunthagam.modules.party.repository.PartyRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates one supplier, customer or retailer for the Import centre and records it in the audit trail. The centre checked
 * the permission and the import handler the rules; the database constraints are the last line.
 */
@Service
class PartyCreateService {

    private final PartyRepository parties;
    private final AuditRecorder audit;
    private final Clock clock;

    PartyCreateService(PartyRepository parties, AuditRecorder audit, Clock clock) {
        this.parties = parties;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional
    UUID create(PartyDetails d) {
        Party party = parties.saveAndFlush(new Party(TenantContext.requireTenantId(), d,
                TenantContext.userId().orElse(null), clock.instant()));
        Map<String, Object> after = new LinkedHashMap<>();
        if (!party.isSupplier()) {
            after.put("type", d.type().name());
        }
        after.put("code", d.code());
        after.put("name", d.name());
        after.put("printName", d.printName());
        after.put("gstin", d.gstin());
        after.put("stateCode", d.stateCode());
        after.put("phone", d.phone());
        after.put("creditDays", d.creditDays());
        audit.record(AuditEvent.of(AuditAction.CREATE, PartyAccess.auditEntity(party), party.getId(),
                "Added " + (party.isSupplier() ? "supplier " : "customer ") + d.name()).after(after));
        return party.getId();
    }
}
