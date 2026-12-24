package com.setupsworks.marunthagam.modules.tenancy.api;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * The business's own licences (drug retail / wholesale, FSSAI, narcotic) of its active companies, one row per company or branch licence, for the drug licence register (CMP-05,
 * in compliance). Read-only; no permission check, the caller's module does that. {@code branchId} is null for a licence held by the company.
 */
public interface OwnLicences {

    record OwnLicence(UUID id, UUID companyId, String companyName, UUID branchId, String branchName, String kind, String kindLabel, String number, LocalDate validTo) {
    }

    /** Company licences first, then by branch name; {@code validTo} may be null for kinds that do not expire. */
    List<OwnLicence> list(UUID tenantId);
}
