package com.setupsworks.marunthagam.modules.taxation.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.tenancy.api.CompanyDirectory;
import com.setupsworks.marunthagam.security.PermissionChecker;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The tenant's GST registrations, read-only (GST-09). They are the companies set up in onboarding; changing one stays
 * there. Composition shows only as the registration type (the composition settings are P6, not built).
 */
@Service
public class GstRegistrationService {

    private final CompanyDirectory companies;
    private final PermissionChecker permissions;

    GstRegistrationService(CompanyDirectory companies, PermissionChecker permissions) {
        this.companies = companies;
        this.permissions = permissions;
    }

    public record GstRegistration(UUID id, String legalName, String tradeName, String gstin, String registrationType,
            String registrationTypeLabel, String stateCode, String stateName, String pan, boolean primary) {
    }

    public record GstRegistrationList(List<GstRegistration> items) {
    }

    @Transactional(readOnly = true)
    public GstRegistrationList list() {
        permissions.require(TaxRateService.MANAGE);
        return new GstRegistrationList(companies.registrations().stream()
                .map(c -> new GstRegistration(c.id(), c.legalName(), c.tradeName(), c.gstin(), c.registrationType(),
                        c.registrationTypeLabel(), c.stateCode(), c.stateName(), c.pan(), c.primary()))
                .toList());
    }
}
