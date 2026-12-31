package com.setupsworks.marunthagam.modules.party.api;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * The customers a counter may bill while it is cut off (POS-15): name, phone and what it needs to hold a credit sale to
 * their terms. No health, address or purchase details. No permission check: the caller checks its own.
 */
public interface OfflineCustomers {

    /**
     * @param stateCode      the state their GST goes by, null when unknown
     * @param creditLeft     what they may still buy on credit, 0 when another credit rule stops them; null without any rule
     * @param maxDiscountPct their own discount cap, null without one
     */
    record Customer(UUID id, String name, String phone, String stateCode, BigDecimal creditLeft, BigDecimal maxDiscountPct) {
    }

    /** Active customers, not merged into another; the most recently changed first when there are more than {@code limit}. */
    List<Customer> list(UUID tenantId, int limit);
}
