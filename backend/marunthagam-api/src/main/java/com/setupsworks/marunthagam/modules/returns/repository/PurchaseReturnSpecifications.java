package com.setupsworks.marunthagam.modules.returns.repository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.returns.domain.PurchaseDebitNote;
import com.setupsworks.marunthagam.modules.returns.domain.PurchaseReturn;

import jakarta.persistence.criteria.Predicate;

import org.springframework.data.jpa.domain.Specification;

/** The filters of the purchase return and debit note lists, newest first. */
public final class PurchaseReturnSpecifications {

    /** Every one is optional; a debit note has no branch or reason filter. */
    public record Filter(Enum<?> status, UUID supplierId, UUID branchId, String reason, String search, LocalDate from,
            LocalDate to) {
    }

    private PurchaseReturnSpecifications() {
    }

    public static Specification<PurchaseReturn> returns(UUID tenantId, Filter f) {
        return matching(PurchaseReturn.class, tenantId, f);
    }

    public static Specification<PurchaseDebitNote> debitNotes(UUID tenantId, Filter f) {
        return matching(PurchaseDebitNote.class, tenantId, f);
    }

    /** {@code search} looks in the number and the supplier's name. */
    private static <T> Specification<T> matching(Class<T> type, UUID tenantId, Filter f) {
        return (r, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            where.add(cb.equal(r.get("tenantId"), tenantId));
            if (f.status() != null) {
                where.add(cb.equal(r.get("status"), f.status()));
            }
            if (f.supplierId() != null) {
                where.add(cb.equal(r.get("party").get("id"), f.supplierId()));
            }
            if (f.branchId() != null) {
                where.add(cb.equal(r.get("place").get("id"), f.branchId()));
            }
            if (f.reason() != null) {
                where.add(cb.equal(r.get("reason"), f.reason()));
            }
            if (f.search() != null) {
                String contains = SearchText.contains(f.search());
                where.add(cb.or(cb.like(cb.lower(r.get("docNo")), contains, SearchText.ESCAPE),
                        cb.like(cb.lower(r.get("party").get("name")), contains, SearchText.ESCAPE)));
            }
            if (f.from() != null) {
                where.add(cb.greaterThanOrEqualTo(r.get("docDate"), f.from()));
            }
            if (f.to() != null) {
                where.add(cb.lessThanOrEqualTo(r.get("docDate"), f.to()));
            }
            // Spring Data runs the same specification for the total, where an order is not allowed.
            if (type.equals(query.getResultType())) {
                query.orderBy(cb.desc(r.get("docDate")), cb.desc(r.get("createdAt")), cb.desc(r.get("id")));
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
    }
}
