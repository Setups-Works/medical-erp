package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * What counter billing needs when it opens with a prescription. No patient identity field exists on this type
 * (no name, address or phone), by design.
 */
@Schema(name = "PrescriptionBillingView")
public record PrescriptionBillingResponse(UUID id, UUID branchId, String branchName, String rxNumber, LocalDate rxDate,
        String schedule, String scheduleLabel, String doctorName, List<PrescriptionBillingLineResponse> lines,
        PrescriptionBillingInvoiceResponse linkedInvoice, boolean canLink, boolean canUnlink, List<PrescriptionRemovedLinkResponse> removedLinks, long version) {
}
