package com.setupsworks.marunthagam.modules.tenancy.api;

import java.util.List;
import java.util.UUID;

/** One integrity check of the data health page (ADM-14). Each module supplies the checks over its own tables. */
public interface DataHealthCheck {

    /** One record to fix; {@code href} is the screen that fixes it. */
    @io.swagger.v3.oas.annotations.media.Schema(name = "DataHealthFinding")
    record Finding(String label, String detail, String href) {
    }

    /** @param total every record the check found; {@code rows} is at most the limit asked for */
    record Found(long total, List<Finding> rows) {
    }

    String code();

    String title();

    /** Position on the page, smallest first. */
    int order();

    /** Read only; called inside the tenant's transaction. */
    Found run(UUID tenantId, int limit);
}
