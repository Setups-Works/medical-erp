package com.setupsworks.marunthagam.modules.purchase.repository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseInvoice;

import jakarta.persistence.criteria.Predicate;

import org.springframework.data.jpa.domain.Specification;

/** The filters of the invoice list. */
public final class PurchaseInvoiceSpecifications {

    private PurchaseInvoiceSpecifications() {
    }

    /** Every filter but the tenant may be null; {@code pattern} comes from {@link SearchText#contains}. */
    public static Specification<PurchaseInvoice> matching(UUID tenantId, String status, UUID supplierId, UUID branchId,
            String pattern, LocalDate from, LocalDate to) {
        return (invoice, query, cb) -> {
            List<Predicate> all = new ArrayList<>(List.of(cb.equal(invoice.get("tenantId"), tenantId)));
            if (status != null) {
                all.add(cb.equal(invoice.get("status"), status));
            }
            if (supplierId != null) {
                all.add(cb.equal(invoice.get("supplier").get("id"), supplierId));
            }
            if (branchId != null) {
                all.add(cb.equal(invoice.get("branch").get("id"), branchId));
            }
            if (pattern != null) {
                all.add(cb.or(cb.like(cb.lower(invoice.get("docNo")), pattern, SearchText.ESCAPE),
                        cb.like(cb.lower(invoice.get("supplierInvoiceNo")), pattern, SearchText.ESCAPE),
                        cb.like(cb.lower(invoice.get("supplier").get("name")), pattern, SearchText.ESCAPE)));
            }
            if (from != null) {
                all.add(cb.greaterThanOrEqualTo(invoice.get("docDate"), from));
            }
            if (to != null) {
                all.add(cb.lessThanOrEqualTo(invoice.get("docDate"), to));
            }
            return cb.and(all.toArray(Predicate[]::new));
        };
    }
}
