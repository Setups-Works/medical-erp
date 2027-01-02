package com.setupsworks.marunthagam.modules.purchase.repository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseOrder;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseOrderStatus;

import jakarta.persistence.criteria.Predicate;

import org.springframework.data.jpa.domain.Specification;

/** The filters of the purchase order list. */
public final class PurchaseOrderSpecifications {

    private PurchaseOrderSpecifications() {
    }

    /** Every filter but the tenant may be null; {@code pattern} comes from {@link SearchText#contains}. */
    public static Specification<PurchaseOrder> matching(UUID tenantId, PurchaseOrderStatus status, UUID supplierId,
            UUID branchId, String pattern, LocalDate from, LocalDate to) {
        return (order, query, cb) -> {
            List<Predicate> all = new ArrayList<>(List.of(cb.equal(order.get("tenantId"), tenantId)));
            if (status != null) {
                all.add(cb.equal(order.get("status"), status));
            }
            if (supplierId != null) {
                all.add(cb.equal(order.get("supplier").get("id"), supplierId));
            }
            if (branchId != null) {
                all.add(cb.equal(order.get("branch").get("id"), branchId));
            }
            if (pattern != null) {
                all.add(cb.or(cb.like(cb.lower(order.get("docNo")), pattern, SearchText.ESCAPE),
                        cb.like(cb.lower(order.get("supplier").get("name")), pattern, SearchText.ESCAPE)));
            }
            if (from != null) {
                all.add(cb.greaterThanOrEqualTo(order.get("docDate"), from));
            }
            if (to != null) {
                all.add(cb.lessThanOrEqualTo(order.get("docDate"), to));
            }
            return cb.and(all.toArray(Predicate[]::new));
        };
    }
}
