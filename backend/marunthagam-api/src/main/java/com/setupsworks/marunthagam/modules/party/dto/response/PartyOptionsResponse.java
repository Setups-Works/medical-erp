package com.setupsworks.marunthagam.modules.party.dto.response;

import java.util.List;

import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem;

import io.swagger.v3.oas.annotations.media.Schema;

/** The option lists of the Add supplier and Add customer forms. */
@Schema(name = "PartyOptions")
public record PartyOptionsResponse(List<LookupItem> supplierTypes, List<LookupItem> customerTypes,
        List<RegistrationOption> registrationTypes, List<LookupItem> rateModes, List<LookupItem> contactTypes,
        List<LookupItem> addressTypes, List<LookupItem> licenceKinds, List<LookupItem> drugLicenceForms,
        List<StateOption> states) {

    /** {@code gstinRule}: REQUIRED, OPTIONAL or NOT_ALLOWED. {@code inputCredit}: null = not confirmed. */
    @Schema(name = "RegistrationOption")
    public record RegistrationOption(String code, String label, String gstinRule, Boolean inputCredit) {
    }

    @Schema(name = "StateOption")
    public record StateOption(String code, String name) {
    }
}
