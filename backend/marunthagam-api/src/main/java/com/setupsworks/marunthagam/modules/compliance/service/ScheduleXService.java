package com.setupsworks.marunthagam.modules.compliance.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.compliance.domain.Prescription;
import com.setupsworks.marunthagam.modules.compliance.domain.ScheduleXCopy;
import com.setupsworks.marunthagam.modules.compliance.dto.request.ScheduleXCopyRequest;
import com.setupsworks.marunthagam.modules.compliance.dto.response.ScheduleXCopyResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.ScheduleXReceiptResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.ScheduleXRecordsResponse;
import com.setupsworks.marunthagam.modules.compliance.mapper.ScheduleXMapper;
import com.setupsworks.marunthagam.modules.compliance.repository.PrescriptionRepository;
import com.setupsworks.marunthagam.modules.compliance.repository.ScheduleXCopyRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CMP-02: the duplicate copy of each Schedule X prescription (where it is filed and how long it is kept) and the
 * receipts side of the register. No patient data here, so reading it opens no access log.
 */
@Service
public class ScheduleXService {

    private final ScheduleXCopyRepository retained;
    private final PrescriptionRepository prescriptions;
    private final ScheduleXMapper mapper;
    private final AuditRecorder audit;
    private final Clock clock;
    private final int retentionYears;

    ScheduleXService(ScheduleXCopyRepository retained, PrescriptionRepository prescriptions, ScheduleXMapper mapper,
            AuditRecorder audit, Clock clock,
            @Value("${meno.compliance.schedule-x.retention-years:2}") int retentionYears) {
        this.retained = retained;
        this.prescriptions = prescriptions;
        this.mapper = mapper;
        this.audit = audit;
        this.clock = clock;
        this.retentionYears = retentionYears;
    }

    @Transactional(readOnly = true)
    public ScheduleXRecordsResponse records() {
        return read(TenantContext.requireTenantId());
    }

    private ScheduleXRecordsResponse read(UUID tenantId) {
        List<ScheduleXCopyResponse> copies = retained.copies(tenantId).stream().map(mapper::toCopy).toList();
        List<ScheduleXReceiptResponse> receipts = retained.receipts(tenantId).stream().map(mapper::toReceipt).toList();
        return new ScheduleXRecordsResponse(copies.stream().filter(c -> c.fileReference() == null).count(), copies, receipts);
    }

    /** Recorded once; it is evidence, so it is never changed. */
    @Transactional
    public ScheduleXRecordsResponse keepCopy(ScheduleXCopyRequest in) {
        UUID tenantId = TenantContext.requireTenantId();
        // The lock makes a second request for the same prescription wait, and then find the copy.
        Prescription p = prescriptions.findForUpdate(tenantId, in.prescriptionId())
                .filter(x -> "X".equalsIgnoreCase(x.getScheduleCode()))
                .orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "COMPLIANCE_PRESCRIPTION_NOT_FOUND",
                        "We couldn’t find that Schedule X prescription."));
        ScheduleXCopy.Key key = new ScheduleXCopy.Key(tenantId, p.getId());
        if (!retained.existsById(key)) {
            LocalDate day = p.getRxDate() != null ? p.getRxDate()
                    : LocalDate.ofInstant(p.getCreatedAt(), ZoneId.systemDefault());
            int years = Math.max(p.getRetentionYears() == null ? 0 : p.getRetentionYears(), retentionYears);
            retained.saveAndFlush(new ScheduleXCopy(key, in.fileReference().strip(), day.plusYears(years),
                    TenantContext.userId().orElse(null), clock.instant()));
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SCHEDULE_X_COPY, p.getId(),
                    "Recorded the retained Schedule X prescription copy"));
        }
        return read(tenantId);
    }
}
