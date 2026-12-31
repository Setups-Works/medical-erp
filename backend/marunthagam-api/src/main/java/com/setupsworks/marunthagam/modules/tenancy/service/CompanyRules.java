package com.setupsworks.marunthagam.modules.tenancy.service;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.gst.Gstin;
import com.setupsworks.marunthagam.modules.tenancy.api.TenantFacade;
import com.setupsworks.marunthagam.modules.tenancy.domain.Company;
import com.setupsworks.marunthagam.modules.tenancy.domain.ReferenceData;
import com.setupsworks.marunthagam.modules.tenancy.repository.LookupOptionRepository;
import com.setupsworks.marunthagam.modules.tenancy.repository.RegistrationTypeRuleRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * The rules a company's registration details must pass, in one place for onboarding's Company &amp; GST step and for
 * the Firms page (PLT-02): registration type from the list, an active state, a GSTIN when the type needs one (and none
 * when it must not have one), the GSTIN's check character, and its state and PAN matching the details.
 */
@Component
class CompanyRules {

    private final LookupOptionRepository options;
    private final RegistrationTypeRuleRepository registrationTypes;
    private final TenantFacade tenants;

    CompanyRules(LookupOptionRepository options, RegistrationTypeRuleRepository registrationTypes,
            TenantFacade tenants) {
        this.options = options;
        this.registrationTypes = registrationTypes;
        this.tenants = tenants;
    }

    void check(Company.Details d) {
        if (!options.existsByListCodeAndCodeAndActiveTrue("registration_type", d.registrationType())) {
            throw invalid("TENANCY_OPTION_INVALID", "Choose a valid value for registrationType.");
        }
        boolean gstinRequired = gstinRequired(d.registrationType());
        if (!tenants.isActiveState(d.stateCode())) {
            throw invalid("TENANCY_STATE_UNKNOWN", "Choose your state.");
        }
        if (gstinRequired && d.gstin() == null) {
            throw invalid("TENANCY_GSTIN_REQUIRED", "Enter the GSTIN for a registered business.");
        }
        if (!gstinRequired && d.gstin() != null) {
            throw invalid("TENANCY_GSTIN_NOT_ALLOWED", "Remove the GSTIN or choose a registered type.");
        }
        if (d.gstin() != null) {
            if (!Gstin.hasValidCheckCharacter(d.gstin())) {
                throw invalid("TENANCY_GSTIN_INVALID", "This GSTIN is not valid. Check it on the GST certificate.");
            }
            // The most common set-up mistake (ONBOARDING.md): the state must be the GSTIN's state.
            if (!Gstin.stateCode(d.gstin()).equals(d.stateCode())) {
                throw invalid("TENANCY_GSTIN_STATE_MISMATCH", "The state must match the GSTIN (first two digits).");
            }
            if (!Gstin.pan(d.gstin()).equals(d.pan())) {
                throw invalid("TENANCY_PAN_GSTIN_MISMATCH", "PAN must match characters 3–12 of the GSTIN.");
            }
        }
    }

    /** Whether this registration type must carry a GSTIN (an unknown type is treated as needing one). */
    boolean gstinRequired(String registrationType) {
        return registrationTypes.findById(registrationType).map(ReferenceData.RegistrationTypeRule::isGstinRequired)
                .orElse(true);
    }

    private static MarunthagamException invalid(String code, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message);
    }
}
