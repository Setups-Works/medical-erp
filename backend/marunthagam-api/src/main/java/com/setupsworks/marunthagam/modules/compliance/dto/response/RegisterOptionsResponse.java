package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.util.List;

import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "RegisterOptions")
public record RegisterOptionsResponse(List<CatalogFacade.ScheduleOption> schedules, String defaultSchedule,
        List<BranchDirectory.BranchSummary> branches, List<String> accessPurposes, String defaultPurpose,
        RegisterLimitsResponse limits) {
}
