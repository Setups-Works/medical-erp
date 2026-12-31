package com.setupsworks.marunthagam.modules.taxation.service;

import com.setupsworks.marunthagam.modules.taxation.dto.response.GstRegistrationListResponse;
import com.setupsworks.marunthagam.modules.taxation.mapper.GstRegistrationMapper;
import com.setupsworks.marunthagam.modules.tenancy.api.CompanyDirectory;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The tenant's GST registrations, read-only (GST-09). They are the companies set up in onboarding; changing one stays
 * there. Composition shows only as the registration type (the composition settings are P6, not built).
 */
@Service
public class GstRegistrationService {

    private final CompanyDirectory companies;
    private final GstRegistrationMapper mapper;

    GstRegistrationService(CompanyDirectory companies, GstRegistrationMapper mapper) {
        this.companies = companies;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public GstRegistrationListResponse list() {
        return new GstRegistrationListResponse(companies.registrations().stream().map(mapper::toResponse).toList());
    }
}
