package com.setupsworks.marunthagam.modules.party.api;

import java.util.List;
import java.util.UUID;

/** MSME facts of suppliers for the MSME payables report (PTY-23, in reporting). Read-only; the tenant is the current one. */
public interface PartyTaxFacts {

    /** An active supplier that is a micro or small enterprise; {@code agreementDays} is null without a written agreement. */
    record MsmeSupplier(UUID id, String name, String category, String udyamNo, Integer agreementDays) {
    }

    List<MsmeSupplier> msmeSuppliers(UUID tenantId);
}
