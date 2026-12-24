package com.setupsworks.marunthagam.modules.tenancy.api;

import java.util.List;
import java.util.UUID;

/** Read-only list of the current tenant's companies (GST registrations) for other modules, e.g. the GST configuration page. */
public interface CompanyDirectory {

    /** The current tenant's companies, the primary one first, then in the order they were added. */
    List<CompanyRegistration> registrations();

    /**
     * One company with its GST registration. {@code gstin} is null for an unregistered business; the type label and
     * state name are the platform lists' labels (a saved value keeps showing even if its list entry is retired).
     */
    record CompanyRegistration(UUID id, String legalName, String tradeName, String gstin, String registrationType,
            String registrationTypeLabel, String stateCode, String stateName, String pan, boolean primary) {
    }
}
