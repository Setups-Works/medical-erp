package com.setupsworks.marunthagam.modules.purchase.repository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.purchase.domain.GoodsReceipt;
import com.setupsworks.marunthagam.modules.purchase.domain.GoodsReceiptStatus;

import jakarta.persistence.criteria.Predicate;

import org.springframework.data.jpa.domain.Specification;

/** The filters of the goods received note list. */
public final class GoodsReceiptSpecifications {

    private GoodsReceiptSpecifications() {
    }

    /** Every filter but the tenant may be null; {@code pattern} comes from {@link SearchText#contains}. */
    public static Specification<GoodsReceipt> matching(UUID tenantId, GoodsReceiptStatus status, UUID supplierId,
            UUID branchId, String pattern, LocalDate from, LocalDate to) {
        return (receipt, query, cb) -> {
            List<Predicate> all = new ArrayList<>(List.of(cb.equal(receipt.get("tenantId"), tenantId)));
            if (status != null) {
                all.add(cb.equal(receipt.get("status"), status));
            }
            if (supplierId != null) {
                all.add(cb.equal(receipt.get("supplier").get("id"), supplierId));
            }
            if (branchId != null) {
                all.add(cb.equal(receipt.get("branch").get("id"), branchId));
            }
            if (pattern != null) {
                all.add(cb.or(cb.like(cb.lower(receipt.get("docNo")), pattern, SearchText.ESCAPE),
                        cb.like(cb.lower(receipt.get("challanNo")), pattern, SearchText.ESCAPE),
                        cb.like(cb.lower(receipt.get("supplier").get("name")), pattern, SearchText.ESCAPE)));
            }
            if (from != null) {
                all.add(cb.greaterThanOrEqualTo(receipt.get("docDate"), from));
            }
            if (to != null) {
                all.add(cb.lessThanOrEqualTo(receipt.get("docDate"), to));
            }
            return cb.and(all.toArray(Predicate[]::new));
        };
    }
}
