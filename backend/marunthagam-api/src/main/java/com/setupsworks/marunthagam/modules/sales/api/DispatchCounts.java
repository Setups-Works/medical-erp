package com.setupsworks.marunthagam.modules.sales.api;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Deliveries of a business counted by stage, for the Wholesale dashboard (DSH-03). Implemented by the dispatch
 * module when it is built (challans DOC-01, dispatch WHS-05); until a bean exists the dashboard shows "Dispatch" as
 * not available. {@code today} is the business day in India time. Return every stage, zero included, in order. No
 * permission check: the caller does it.
 */
public interface DispatchCounts {

    List<DashboardCount> byStage(UUID tenantId, LocalDate today);
}
