package com.setupsworks.marunthagam.modules.sales.api;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What a salesman in the field needs from sales (MOB-02): their customers with route and visit days, a customer's credit
 * position, what they usually buy, and orders by id. Prices and placing are {@link RetailerOrdering}. No permission
 * check: the caller has checked that the customer is this salesman's.
 */
public interface FieldSelling {

    /** {@code days}: 1 Monday to 7 Sunday, the days the customer's route is visited; empty without a route. */
    record FieldCustomer(UUID id, String name, String phone, String route, List<Integer> days) {
    }

    /** {@code limit} and {@code available} null: no credit limit is set. */
    record Credit(BigDecimal limit, BigDecimal outstanding, BigDecimal openOrders, BigDecimal available) {
    }

    /** The salesman's active customers, by route then name. */
    List<FieldCustomer> customersOf(UUID tenantId, UUID salesmanId);

    Credit credit(UUID tenantId, UUID customerId);

    /** Medicines this customer ordered or was billed for, most often first. */
    List<UUID> usualItems(UUID tenantId, UUID customerId, int limit);

    /** By order id, without their lines. */
    Map<UUID, RetailerOrdering.OrderView> orders(UUID tenantId, Collection<UUID> orderIds);
}
