package com.setupsworks.marunthagam.modules.party.service;

import java.time.Clock;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.api.PartyRoleLinks;
import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.domain.PartyRoleLink;
import com.setupsworks.marunthagam.modules.party.dto.request.PartyRoleLinkRequest;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyRoleLinkResponse;
import com.setupsworks.marunthagam.modules.party.mapper.PartyRoleLinkMapper;
import com.setupsworks.marunthagam.modules.party.repository.PartyRepository;
import com.setupsworks.marunthagam.modules.party.repository.PartyRoleLinkRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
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

    private final PartyAccess access;
    private final PartyRepository parties;
    private final PartyRoleLinkRepository links;
    private final PartyRoleLinkMapper mapper;
    private final AuditRecorder audit;
    private final Clock clock;

    PartyRoleLinkService(PartyAccess access, PartyRepository parties, PartyRoleLinkRepository links,
            PartyRoleLinkMapper mapper, AuditRecorder audit, Clock clock) {
        this.access = access;
        this.parties = parties;
        this.links = links;
        this.mapper = mapper;
        this.audit = audit;
        this.clock = clock;
    }

    /** The link a supplier or customer is in; 404 when it is in none. */
    @Transactional(readOnly = true)
    public PartyRoleLinkResponse of(UUID partyId) {
        Party party = access.read(partyId);
        return links.findOfParty(party.getTenantId(), partyId).map(mapper::toResponse)
                .orElseThrow(() -> notFound("This supplier or customer has no link."));
    }

    @Transactional
    public PartyRoleLinkResponse create(PartyRoleLinkRequest in) {
        UUID tenantId = TenantContext.requireTenantId();
        Party supplier = parties.findSupplier(tenantId, in.supplierId()).orElseThrow(PartyErrors::supplierNotFound);
        Party customer = parties.findCustomer(tenantId, in.customerId()).orElseThrow(PartyErrors::customerNotFound);
        if (supplier.isMerged() || customer.isMerged()) {
            throw PartyErrors.merged();
        }
        if (!supplier.isActive() || !customer.isActive()) {
            throw PartyErrors.refused("PARTY_ROLE_LINK_INACTIVE", "Both the supplier and the customer must be active.");
        }
        if (supplier.getGstin() != null && customer.getGstin() != null
                && !supplier.getGstin().equalsIgnoreCase(customer.getGstin())) {
            throw PartyErrors.refused("PARTY_ROLE_LINK_GSTIN_DIFFERS",
                    "These two have different GSTINs, so they are not the same business.");
        }
        PartyRoleLink link;
        try {
            link = links.saveAndFlush(new PartyRoleLink(supplier, customer, TenantContext.userId().orElse(null),
                    clock.instant()));
        } catch (DataIntegrityViolationException e) {
            throw PartyErrors.conflict("PARTY_ROLE_LINK_EXISTS", "One of them is already linked to another record.");
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.CUSTOMER, customer.getId(),
                "Linked customer " + customer.getName() + " with supplier " + supplier.getName()).after(ids(link)));
        return mapper.toResponse(link);
    }

    @Transactional
    public void remove(UUID id) {
        PartyRoleLink link = links.findOne(TenantContext.requireTenantId(), id)
                .orElseThrow(() -> notFound("This link doesn't exist."));
        links.delete(link);
        links.flush();
        audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.CUSTOMER, link.getCustomer().getId(),
                "Unlinked customer " + link.getCustomer().getName() + " from supplier " + link.getSupplier().getName())
                .before(ids(link)));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Pair> pairOf(UUID tenantId, UUID partyId) {
        return links.findOfParty(tenantId, partyId).map(l -> new Pair(l.getSupplier().getId(),
                l.getSupplier().getName(), l.getCustomer().getId(), l.getCustomer().getName()));
    }

    private static Map<String, Object> ids(PartyRoleLink link) {
        return Map.of("supplierId", link.getSupplier().getId().toString(),
                "customerId", link.getCustomer().getId().toString());
    }

    private static MarunthagamException notFound(String message) {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "PARTY_ROLE_LINK_NOT_FOUND", message);
    }
}
