package com.setupsworks.marunthagam.modules.compliance.service;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.compliance.api.ScheduleRegisterRecorder;
import com.setupsworks.marunthagam.modules.compliance.domain.Prescription;
import com.setupsworks.marunthagam.modules.compliance.dto.request.PrescriptionCaptureRequest;
import com.setupsworks.marunthagam.modules.compliance.dto.request.RegisterLineRequest;
import com.setupsworks.marunthagam.modules.compliance.dto.response.PrescriptionSummaryResponse;
import com.setupsworks.marunthagam.modules.compliance.repository.PrescriptionRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes the register entry of a posted sale by capturing its prescription record (same sealed patient fields, drug
 * lines, retention copy and audit as a typed capture). Idempotent per sale and schedule.
 */
@Service
class ScheduleRegisterRecorderService implements ScheduleRegisterRecorder {

    private final PrescriptionService service;
    private final PrescriptionRepository prescriptions;

    ScheduleRegisterRecorderService(PrescriptionService service, PrescriptionRepository prescriptions) {
        this.service = service;
        this.prescriptions = prescriptions;
    }

    @Override
    @Transactional
    public Recorded record(Entry entry) {
        UUID tenantId = TenantContext.requireTenantId();
        if (entry == null || entry.invoiceId() == null || entry.schedule() == null || entry.schedule().isBlank()) {
            throw new MarunthagamException(ErrorKind.INVALID, "COMMON_VALIDATION_FAILED",
                    "A register entry needs the sale and the schedule.");
        }
        if (entry.supplies() == null || entry.supplies().isEmpty()) {
            throw new MarunthagamException(ErrorKind.INVALID, "COMMON_VALIDATION_FAILED",
                    "A register entry needs at least one drug.");
        }
        String schedule = entry.schedule().trim().toUpperCase(Locale.ROOT);
        Optional<Prescription> existing = prescriptions
                .findFirstByTenantIdAndInvoiceIdAndScheduleCodeOrderByCreatedAtAscIdAsc(tenantId, entry.invoiceId(), schedule);
        if (existing.isPresent()) {
            return new Recorded(existing.get().getId(), false);
        }
        List<RegisterLineRequest> lines = entry.supplies().stream().map(s -> new RegisterLineRequest(s.drugName(),
                s.quantity(), s.manufacturer(), s.batchNo(), s.expiryDate())).toList();
        PrescriptionSummaryResponse created = service.capture(new PrescriptionCaptureRequest(entry.branchId(),
                entry.invoiceId(), null, schedule, entry.rxNumber(), entry.supplyDate(), entry.patientName(),
                entry.doctorId(), entry.patientAddress(), lines));
        return new Recorded(created.id(), true);
    }
}
