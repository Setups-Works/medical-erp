package com.setupsworks.marunthagam.modules.catalog.domain;

/** Where a bulk update job stands. APPLIED and REJECTED are final. */
public enum BulkStatus {
    PENDING_APPROVAL,
    APPLIED,
    REJECTED
}
