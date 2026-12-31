package com.setupsworks.marunthagam.modules.sales.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A delivery route of wholesale customers. */
@Entity
@Table(name = "sales_route")
public class SalesRoute extends DocumentMaster {

    protected SalesRoute() {
    }

    public SalesRoute(UUID tenantId, UUID by, Instant now) {
        super(tenantId, by, now);
    }
}
