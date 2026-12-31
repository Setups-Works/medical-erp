package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.util.List;

import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PrescriptionOptions")
public record PrescriptionOptionsResponse(List<CatalogFacade.ScheduleOption> schedules,
        List<BranchDirectory.BranchSummary> branches, List<String> accessPurposes) {
}
