package com.setupsworks.marunthagam.modules.sales.api;

import java.util.Map;
import java.util.UUID;

/** Which delivery route and salesman each customer is set up with (for grouped reports). The caller checks permission. */
public interface CustomerRouting {

    /** Either name is null when none is set. */
    record Routing(String route, String salesman) {
    }

    /** By customer id; customers with no setup are absent. */
    Map<UUID, Routing> all(UUID tenantId);
}
