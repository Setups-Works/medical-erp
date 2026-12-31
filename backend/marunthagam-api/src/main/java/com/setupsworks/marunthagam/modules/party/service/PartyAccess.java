package com.setupsworks.marunthagam.modules.party.service;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.domain.PartyType;
import com.setupsworks.marunthagam.modules.party.repository.PartyRepository;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Component;

/**
 * Loads one supplier or customer for the pages both share. A doctor, an unknown id and another business's id are all
 * 404. The controller lets in anyone who may see suppliers or customers; which of the two this party needs depends on the
 * row, so that is checked here.
 */
@Component
class PartyAccess {

    private final PartyRepository parties;
    private final PermissionChecker permissions;

    PartyAccess(PartyRepository parties, PermissionChecker permissions) {
        this.parties = parties;
        this.permissions = permissions;
    }

    Party read(UUID partyId) {
        return visible(parties.findByTenantIdAndId(TenantContext.requireTenantId(), partyId).orElse(null));
    }

    /** Locked until the transaction ends. A merged party is refused; compare the version with {@link #requireVersion}. */
    Party forChange(UUID partyId) {
        Party party = visible(parties.findForUpdate(TenantContext.requireTenantId(), partyId).orElse(null));
        if (party.isMerged()) {
            throw PartyErrors.merged();
        }
        return party;
    }

    static void requireVersion(Party party, long version) {
        if (party.getVersion() != version) {
            throw PartyErrors.conflict();
        }
    }

    static AuditEntity auditEntity(Party party) {
        return party.isSupplier() ? AuditEntity.SUPPLIER : AuditEntity.CUSTOMER;
    }

    private Party visible(Party party) {
        if (party == null || party.getType() == PartyType.DOCTOR) {
            throw PartyErrors.notFound();
        }
        permissions.require(party.isSupplier() ? PartyPermissions.SUPPLIER_VIEW : PartyPermissions.CUSTOMER_VIEW);
        return party;
    }
}
