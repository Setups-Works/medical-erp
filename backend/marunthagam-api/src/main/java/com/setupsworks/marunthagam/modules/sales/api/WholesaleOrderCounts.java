package com.setupsworks.marunthagam.modules.sales.api;

import java.util.List;
import java.util.UUID;

/**
 * Sales orders of a business counted by status, for the Wholesale dashboard (DSH-03). Implemented by the sales order
 * module when it is built (WHS-01, /sales/orders); until a bean exists the dashboard shows "Orders by status" as not
 * available. Return every status the order lifecycle has, zero included, in lifecycle order. No permission check:
 * the caller does it.
 */
public interface WholesaleOrderCounts {

    List<DashboardCount> byStatus(UUID tenantId);
}
