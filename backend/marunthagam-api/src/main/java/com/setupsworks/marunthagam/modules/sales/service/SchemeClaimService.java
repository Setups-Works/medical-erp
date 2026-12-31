package com.setupsworks.marunthagam.modules.sales.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.sales.domain.SaleManufacturer;
import com.setupsworks.marunthagam.modules.sales.domain.SchemeClaim;
import com.setupsworks.marunthagam.modules.sales.dto.request.SchemeClaimRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.SchemeSettleRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.SchemeClaimPageResponse;
import com.setupsworks.marunthagam.modules.sales.mapper.WholesalePlanningMapper;
import com.setupsworks.marunthagam.modules.sales.repository.SaleReferences;
import com.setupsworks.marunthagam.modules.sales.repository.SchemeClaimRepository;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Scheme claims (WHS-14): the free goods given to retailers, valued at cost, against what was claimed from the manufacturer and received. */
@Service
public class SchemeClaimService {

    public static final String VIEW = "returns.claim.view";
    public static final String MANAGE = "returns.claim.manage";

    private static final int SHOWN = 200;

    private final SchemeClaimRepository claims;
    private final SaleReferences references;
    private final WholesalePlanningMapper mapper;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    SchemeClaimService(SchemeClaimRepository claims, SaleReferences references, WholesalePlanningMapper mapper,
            PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.claims = claims;
        this.references = references;
        this.mapper = mapper;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    private static MarunthagamException bad(String message) {
        return new MarunthagamException(ErrorKind.INVALID, "SALES_SCHEME_CLAIM_INVALID", message);
    }

    @Transactional(readOnly = true)
    public SchemeClaimPageResponse page(LocalDate from, LocalDate to) {
        if (from == null || to == null || from.isAfter(to)) {
            throw bad("Choose a period.");
        }
        UUID tenantId = TenantContext.requireTenantId();
        return new SchemeClaimPageResponse(from, to, claims.findGiven(tenantId, from, to).stream().map(mapper::toGiven).toList(),
                claims.findLatest(tenantId, Paging.at(0, SHOWN)).stream().map(mapper::toClaim).toList());
    }

    /** Records a claim. One manufacturer cannot be claimed twice for overlapping days. */
    @Transactional
    public SchemeClaimPageResponse add(SchemeClaimRequest in) {
        permissions.require(VIEW); // the answer shows every claim
        UUID tenantId = TenantContext.requireTenantId();
        if (in.id() == null || in.manufacturerId() == null || in.from() == null || in.to() == null || in.from().isAfter(in.to())
                || in.claimed() == null || in.claimed().signum() <= 0) {
            throw bad("Choose the manufacturer, the period and an amount above zero.");
        }
        if (claims.lockManufacturer(tenantId, in.manufacturerId()).isEmpty()) {
            throw bad("We couldn’t find that manufacturer.");
        }
        if (!claims.existsByTenantIdAndId(tenantId, in.id())) {
            if (claims.overlaps(tenantId, in.manufacturerId(), in.from(), in.to())) {
                throw bad("A claim already covers part of this period.");
            }
            claims.saveAndFlush(new SchemeClaim(in.id(), tenantId, references.of(SaleManufacturer.class, in.manufacturerId()),
                    in.from(), in.to(), in.claimed(), TenantContext.userId().orElse(null), clock.instant()));
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SCHEME_CLAIM, in.id().toString(), "Recorded a scheme claim"));
        }
        return page(in.from(), in.to());
    }

    /** Records what the manufacturer gave. A settled claim is not changed; the difference stays visible. */
    @Transactional
    public SchemeClaimPageResponse settle(UUID id, SchemeSettleRequest in) {
        permissions.require(VIEW); // the answer shows every claim
        UUID tenantId = TenantContext.requireTenantId();
        if (in.received() == null || in.received().signum() < 0 || in.reference() == null || in.reference().isBlank() || in.reference().trim().length() > 60) {
            throw bad("Enter the amount received and the credit note or payment reference.");
        }
        SchemeClaim claim = claims.findForUpdate(tenantId, id).orElseThrow(() ->
                new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_SCHEME_CLAIM_NOT_FOUND", "We couldn’t find that claim."));
        if (claim.getStatus() == SchemeClaim.Status.SUBMITTED) {
            claim.settle(in.received(), in.reference().trim(), TenantContext.userId().orElse(null), clock.instant());
            claims.flush();
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SCHEME_CLAIM, id.toString(), "Settled a scheme claim"));
        }
        return page(claim.getFrom(), claim.getTo());
    }
}
