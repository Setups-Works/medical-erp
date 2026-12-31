package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.Instant;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * What may be shown without a purpose: whether anything is recorded, whether consent is, the choices for the form,
 * and the wording of the current consent (the notice that comes before asking, DPDP s.5).
 */
@Schema(name = "HealthStatus")
public record HealthStatusResponse(boolean recorded, boolean consentRecorded, Instant consentAt, String consentVersion,
        String consentText, String currentConsentVersion, List<GenderOptionResponse> genders) {
}
