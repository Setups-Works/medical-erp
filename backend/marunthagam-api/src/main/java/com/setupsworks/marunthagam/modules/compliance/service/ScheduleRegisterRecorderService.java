package com.setupsworks.marunthagam.modules.compliance.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.compliance.api.ScheduleRegisterRecorder;
import com.setupsworks.marunthagam.modules.compliance.repository.PrescriptionStore;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes the register entry of a posted sale by capturing its prescription record (same sealed patient fields, drug
 * lines, retention copy and audit as a typed capture). Idempotent per sale and schedule.
 */
@Service
class ScheduleRegisterRecorderService implements ScheduleRegisterRecorder {

    private final PrescriptionService prescriptions;
    private final PrescriptionStore store;

    ScheduleRegisterRecorderService(PrescriptionService prescriptions, PrescriptionStore store) {
        this.prescriptions = prescriptions;
        this.store = store;
    }

    @Override
    @Transactional
    public Recorded record(Entry entry) {
        UUID tenantId = TenantContext.requireTenantId();
        if (entry == null || entry.invoiceId() == null || entry.schedule() == null || entry.schedule().isBlank()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMMON_VALIDATION_FAILED",
                    "A register entry needs the sale and the schedule.");
        }
        if (entry.supplies() == null || entry.supplies().isEmpty()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMMON_VALIDATION_FAILED",
                    "A register entry needs at least one drug.");
        }
        String schedule = entry.schedule().trim().toUpperCase(java.util.Locale.ROOT);
        Optional<UUID> existing = store.findByInvoice(tenantId, entry.invoiceId(), schedule);
        if (existing.isPresent()) {
            return new Recorded(existing.get(), false);
        }
        List<PrescriptionService.RegisterLine> lines = entry.supplies().stream().map(s -> new PrescriptionService.RegisterLine(0,
                s.drugName(), s.quantity(), s.manufacturer(), s.batchNo(), s.expiryDate())).toList();
        PrescriptionService.PrescriptionSummary created = prescriptions.capture(new PrescriptionService.NewPrescription(
                entry.branchId(), entry.invoiceId(), null, schedule, entry.rxNumber(), entry.supplyDate(),
                entry.patientName(), entry.doctorId(), entry.patientAddress(), lines));
        return new Recorded(created.id(), true);
    }
}
