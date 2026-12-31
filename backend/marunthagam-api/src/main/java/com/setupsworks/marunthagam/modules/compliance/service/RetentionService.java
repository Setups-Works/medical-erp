package com.setupsworks.marunthagam.modules.compliance.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.compliance.domain.DataDeletionRequest;
import com.setupsworks.marunthagam.modules.compliance.domain.DeletionStatus;
import com.setupsworks.marunthagam.modules.compliance.domain.TenantRetentionPolicy;
import com.setupsworks.marunthagam.modules.compliance.dto.request.DeletionDecisionRequest;
import com.setupsworks.marunthagam.modules.compliance.dto.request.DeletionOpenRequest;
import com.setupsworks.marunthagam.modules.compliance.dto.request.RetentionPolicyRequest;
import com.setupsworks.marunthagam.modules.compliance.dto.response.RetentionOverviewResponse;
import com.setupsworks.marunthagam.modules.compliance.mapper.RetentionMapper;
import com.setupsworks.marunthagam.modules.compliance.repository.DataDeletionRequestRepository;
import com.setupsworks.marunthagam.modules.compliance.repository.RetentionPolicyRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Retention periods per kind of record (ADM-09) and patients' deletion requests (CMP-07). */
@Service
public class RetentionService {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final int MAX_YEARS = 30;

    private final RetentionPolicyRepository policies;
    private final DataDeletionRequestRepository requests;
    private final RetentionMapper mapper;
    private final AuditRecorder audit;
    private final CustomerHealthService health;
    private final Clock clock;

    RetentionService(RetentionPolicyRepository policies, DataDeletionRequestRepository requests, RetentionMapper mapper,
            AuditRecorder audit, CustomerHealthService health, Clock clock) {
        this.policies = policies;
        this.requests = requests;
        this.mapper = mapper;
        this.audit = audit;
        this.health = health;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public RetentionOverviewResponse overview() {
        UUID tenantId = TenantContext.requireTenantId();
        return new RetentionOverviewResponse(policies.policies(tenantId).stream().map(mapper::toPolicy).toList(),
                requests.latest(tenantId).stream().map(mapper::toRequest).toList());
    }

    @Transactional
    public void savePolicy(String code, RetentionPolicyRequest in) {
        UUID tenantId = TenantContext.requireTenantId();
        int minimum = policies.minimumYears(code)
                .orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "COMPLIANCE_RETENTION_UNKNOWN",
                        "That record type was not found."));
        if (in.keepYears() < minimum || in.keepYears() > MAX_YEARS) {
            throw new MarunthagamException(ErrorKind.INVALID, "COMPLIANCE_RETENTION_TOO_SHORT",
                    "Keep these records for " + minimum + " to " + MAX_YEARS + " years.");
        }
        UUID by = TenantContext.userId().orElse(null);
        policies.lock("retention:" + tenantId + ":" + code);
        TenantRetentionPolicy.Key key = new TenantRetentionPolicy.Key(tenantId, code);
        TenantRetentionPolicy policy = policies.findById(key)
                .orElseGet(() -> new TenantRetentionPolicy(key, by, clock.instant()));
        policy.set(in.keepYears(), in.legalHold(), by, clock.instant());
        policies.saveAndFlush(policy);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.RETENTION_POLICY, code, "Retention for " + code
                + " set to " + in.keepYears() + " years" + (in.legalHold() ? ", legal hold" : "")));
    }

    @Transactional
    public UUID open(DeletionOpenRequest in) {
        UUID tenantId = TenantContext.requireTenantId();
        if (!requests.customerExists(tenantId, in.customerId())) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "COMPLIANCE_CUSTOMER_NOT_FOUND", "That customer was not found.");
        }
        if (requests.existsByTenantIdAndCustomerIdAndStatus(tenantId, in.customerId(), DeletionStatus.OPEN)) {
            throw alreadyOpen();
        }
        DataDeletionRequest request = new DataDeletionRequest(tenantId, in.customerId(),
                LocalDate.now(clock.withZone(INDIA)), blankToNull(in.note()), TenantContext.userId().orElse(null),
                clock.instant());
        try {
            requests.saveAndFlush(request);
        } catch (DataIntegrityViolationException e) {
            // Two people recorded the same request at the same moment.
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains("uq_data_deletion_open")) {
                throw alreadyOpen();
            }
            throw e;
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.DATA_DELETION_REQUEST, request.getId(),
                "Data deletion request recorded"));
        return request.getId();
    }

    /**
     * DONE removes the health profile and its consent; bills and statutory registers stay for their retention period.
     * REFUSED needs the reason.
     */
    @Transactional
    public void decide(UUID id, DeletionDecisionRequest in) {
        UUID tenantId = TenantContext.requireTenantId();
        String note = blankToNull(in.note());
        if (!in.done() && note == null) {
            throw new MarunthagamException(ErrorKind.INVALID, "COMPLIANCE_DELETION_REASON", "Say why it is refused.");
        }
        DataDeletionRequest request = requests.findOpenForUpdate(tenantId, id)
                .orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "COMPLIANCE_DELETION_NOT_FOUND",
                        "That open request was not found."));
        if (in.done() && health.withRecord(tenantId).contains(request.getCustomerId())) {
            health.withdrawConsent(request.getCustomerId());
        }
        request.decide(in.done() ? DeletionStatus.DONE : DeletionStatus.REFUSED, note,
                TenantContext.userId().orElse(null), clock.instant());
        requests.saveAndFlush(request);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.DATA_DELETION_REQUEST, id,
                "Data deletion request " + (in.done() ? "completed" : "refused")));
    }

    private static MarunthagamException alreadyOpen() {
        return new MarunthagamException(ErrorKind.CONFLICT, "COMPLIANCE_DELETION_ALREADY_OPEN",
                "This customer already has an open request.");
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }
}
