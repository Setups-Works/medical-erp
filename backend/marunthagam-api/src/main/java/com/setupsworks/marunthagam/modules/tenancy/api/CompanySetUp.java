package com.setupsworks.marunthagam.modules.tenancy.api;

import java.util.UUID;

/** Published when a business's company or books are saved during set-up; listeners create what every company needs. */
public record CompanySetUp(UUID tenantId) {
}
