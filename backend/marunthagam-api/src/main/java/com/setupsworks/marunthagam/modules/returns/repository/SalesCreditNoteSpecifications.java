package com.setupsworks.marunthagam.modules.returns.repository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.returns.domain.SalesCreditNote;
import com.setupsworks.marunthagam.modules.returns.domain.SalesCreditNoteStatus;

import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;

import org.springframework.data.jpa.domain.Specification;

/** The filters of the credit note list, newest first. */
public final class SalesCreditNoteSpecifications {

    /** Every one is optional. */
    public record Filter(SalesCreditNoteStatus status, UUID partyId, UUID branchId, String settleMode, String search,
            LocalDate from, LocalDate to) {
    }

    private SalesCreditNoteSpecifications() {
    }

    /** {@code search} looks in the number, the customer's name and the number of the sales return. */
    public static Specification<SalesCreditNote> matching(UUID tenantId, Filter f) {
        return (r, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            where.add(cb.equal(r.get("tenantId"), tenantId));
            if (f.status() != null) {
                where.add(cb.equal(r.get("status"), f.status()));
            }
            if (f.partyId() != null) {
                where.add(cb.equal(r.get("party").get("id"), f.partyId()));
            }
            if (f.branchId() != null) {
                where.add(cb.equal(r.get("place").get("id"), f.branchId()));
            }
            if (f.settleMode() != null) {
                where.add(cb.equal(r.get("settleMode"), f.settleMode()));
            }
            if (f.search() != null) {
                String contains = SearchText.contains(f.search());
                Expression<String> name = cb.coalesce(r.get("customerName"), r.join("party", JoinType.LEFT).get("name"));
                where.add(cb.or(cb.like(cb.lower(r.get("docNo")), contains, SearchText.ESCAPE),
                        cb.like(cb.lower(name), contains, SearchText.ESCAPE), cb.like(cb.lower(
                                r.join("salesReturn", JoinType.LEFT).get("returnNo")), contains, SearchText.ESCAPE)));
            }
            if (f.from() != null) {
                where.add(cb.greaterThanOrEqualTo(r.get("docDate"), f.from()));
            }
            if (f.to() != null) {
                where.add(cb.lessThanOrEqualTo(r.get("docDate"), f.to()));
            }
            // The total and the figures above the list run the same specification, where an order is not allowed.
            if (SalesCreditNote.class.equals(query.getResultType())) {
                query.orderBy(cb.desc(r.get("docDate")), cb.desc(r.get("createdAt")), cb.desc(r.get("id")));
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
    }
}
