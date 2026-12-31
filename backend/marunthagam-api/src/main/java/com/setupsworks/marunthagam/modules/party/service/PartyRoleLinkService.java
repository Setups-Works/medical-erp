package com.setupsworks.marunthagam.modules.party.service;

import java.time.Clock;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.api.PartyRoleLinks;
import com.setupsworks.marunthagam.modules.party.repository.PartyRoleLinkStore;
import com.setupsworks.marunthagam.modules.party.repository.PartyRoleLinkStore.Link;
import com.setupsworks.marunthagam.modules.party.repository.PartyRoleLinkStore.PartyFacts;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * One business that is both a customer and a supplier (PTY-25): a link between the two records. Each stays its own record
 * with its own bills and credit notes (GST documents are never mixed); the link only lets the books show what is owed
 * both ways, netted (R-35, confidence C: setting one against the other needs the party's agreement, so it is shown, never
 * posted, and only while {@code party.net_outstanding_enabled} is on). Rules: a supplier and a retail or wholesale
 * customer, both active and not merged; when both have a GSTIN it must be the same; one link per record.
 */
@Service
public class PartyRoleLinkService implements PartyRoleLinks {

    public static final String MANAGE = "party.rolelink.manage";

    private final PartyRoleLinkStore store;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    PartyRoleLinkService(PartyRoleLinkStore store, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "PartyRoleLinkView")
    public record LinkView(UUID id, UUID supplierId, String supplierName, UUID customerId, String customerName,
            long version) {
    }

    /** The link a party is in, or null (the API answers 200 with an empty body's absence as 404, so the controller asks). */
    @Transactional(readOnly = true)
    public Optional<LinkView> of(UUID partyId) {
        UUID tenantId = TenantContext.requireTenantId();
        PartyFacts p = store.party(tenantId, partyId).filter(x -> !"DOCTOR".equals(x.partyType())).orElseThrow(
                () -> new MarunthagamException(HttpStatus.NOT_FOUND, "PARTY_NOT_FOUND", "This supplier or customer doesn't exist."));
        permissions.require("SUPPLIER".equals(p.partyType()) ? PartyPermissions.SUPPLIER_VIEW : PartyPermissions.CUSTOMER_VIEW);
        return store.ofParty(tenantId, partyId).map(PartyRoleLinkService::view);
    }

    @Transactional
    public LinkView create(UUID supplierId, UUID customerId) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        PartyFacts s = store.party(tenantId, supplierId).filter(x -> "SUPPLIER".equals(x.partyType())).orElseThrow(
                () -> new MarunthagamException(HttpStatus.NOT_FOUND, "PARTY_SUPPLIER_NOT_FOUND", "This supplier doesn't exist."));
        PartyFacts c = store.party(tenantId, customerId).filter(x -> "CUSTOMER".equals(x.partyType()) || "RETAILER".equals(x.partyType()))
                .orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "PARTY_CUSTOMER_NOT_FOUND",
                        "This customer doesn't exist."));
        if (s.merged() || c.merged()) {
            throw PartyErrors.merged();
        }
        if (!s.active() || !c.active()) {
            throw unprocessable("PARTY_ROLE_LINK_INACTIVE", "Both the supplier and the customer must be active.");
        }
        if (s.gstin() != null && c.gstin() != null && !s.gstin().equalsIgnoreCase(c.gstin())) {
            throw unprocessable("PARTY_ROLE_LINK_GSTIN_DIFFERS",
                    "These two have different GSTINs, so they are not the same business.");
        }
        UUID id = Uuids.v7();
        try {
            store.insert(tenantId, id, supplierId, customerId, TenantContext.userId().orElse(null), clock.instant());
        } catch (DuplicateKeyException e) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PARTY_ROLE_LINK_EXISTS",
                    "One of them is already linked to another record.");
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.CUSTOMER, customerId,
                "Linked customer " + c.name() + " with supplier " + s.name())
                .after(Map.of("supplierId", supplierId.toString(), "customerId", customerId.toString())));
        return store.find(tenantId, id).map(PartyRoleLinkService::view).orElseThrow();
    }

    @Transactional
    public void remove(UUID id) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Link l = store.find(tenantId, id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PARTY_ROLE_LINK_NOT_FOUND", "This link doesn't exist."));
        store.delete(tenantId, id);
        audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.CUSTOMER, l.customerId(),
                "Unlinked customer " + l.customerName() + " from supplier " + l.supplierName())
                .before(Map.of("supplierId", l.supplierId().toString(), "customerId", l.customerId().toString())));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Pair> pairOf(UUID tenantId, UUID partyId) {
        return store.ofParty(tenantId, partyId)
                .map(l -> new Pair(l.supplierId(), l.supplierName(), l.customerId(), l.customerName()));
    }

    private static LinkView view(Link l) {
        return new LinkView(l.id(), l.supplierId(), l.supplierName(), l.customerId(), l.customerName(), l.version());
    }

    private static MarunthagamException unprocessable(String code, String message) {
        return new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, code, message);
    }
}
