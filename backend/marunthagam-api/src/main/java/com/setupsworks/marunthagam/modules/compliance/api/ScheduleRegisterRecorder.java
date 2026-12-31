package com.setupsworks.marunthagam.modules.compliance.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * The call sale posting makes to write the Schedule H / H1 / X register entry of a sale (CMP-01). The register is read
 * from captured prescriptions, so recording a supply captures the prescription record of that sale, linked to the sale
 * and its bill number. Call it inside the posting transaction, once per schedule present on the bill.
 * <p>
 * Safe to repeat: a second call for the same sale and schedule returns the first entry and writes nothing. The caller
 * is posting a bill, so no screen permission is checked here; the branch must belong to the tenant, the sale must exist
 * in it and the schedule must be in the tenant's drug schedule list. Nothing here is a sign-off of the statutory format.
 */
public interface ScheduleRegisterRecorder {

    /** One supply: the batch the drug came from. All fields are required (the register carries them). */
    record Supply(String drugName, BigDecimal quantity, String manufacturer, String batchNo, LocalDate expiryDate) { }

    /** {@code doctorId} and {@code patientAddress} are optional; {@code supplies} has 1 to 50 rows. */
    record Entry(UUID branchId, UUID invoiceId, String schedule, String rxNumber, LocalDate supplyDate,
            String patientName, String patientAddress, UUID doctorId, List<Supply> supplies) { }

    /** {@code created} is false when the entry for this sale and schedule already existed. */
    record Recorded(UUID id, boolean created) { }

    Recorded record(Entry entry);
}
