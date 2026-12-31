package com.setupsworks.marunthagam.modules.returns.repository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.returns.domain.Replacement;
import com.setupsworks.marunthagam.modules.returns.domain.ReplacementLine;
import com.setupsworks.marunthagam.modules.returns.domain.ReplacementStatus;

import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;

import org.springframework.data.jpa.domain.Specification;

/** The filters of the replacement list, newest first. */
public final class ReplacementSpecifications {

    /** Every one is optional. */
    public record Filter(ReplacementStatus status, UUID customerId, String search, LocalDate from, LocalDate to) {
    }

    private ReplacementSpecifications() {
    }

    /** {@code search} looks in the number, the customer's name and the medicines on its lines. */
    public static Specification<Replacement> matching(UUID tenantId, Filter f) {
        return (r, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            where.add(cb.equal(r.get("tenantId"), tenantId));
            if (f.status() != null) {
                where.add(cb.equal(r.get("status"), f.status()));
            }
            if (f.customerId() != null) {
                where.add(cb.equal(r.get("customer").get("id"), f.customerId()));
            }
            if (f.search() != null) {
                String contains = SearchText.contains(f.search());
                Subquery<Integer> line = query.subquery(Integer.class);
                Root<ReplacementLine> l = line.from(ReplacementLine.class);
                line.select(cb.literal(1)).where(cb.equal(l.get("replacement"), r), cb.equal(l.get("tenantId"), tenantId),
                        cb.like(cb.lower(l.get("itemName")), contains, SearchText.ESCAPE));
                where.add(cb.or(cb.like(cb.lower(r.get("docNo")), contains, SearchText.ESCAPE),
                        cb.like(cb.lower(r.get("customer").get("name")), contains, SearchText.ESCAPE), cb.exists(line)));
            }
            if (f.from() != null) {
                where.add(cb.greaterThanOrEqualTo(r.get("docDate"), f.from()));
            }
            if (f.to() != null) {
                where.add(cb.lessThanOrEqualTo(r.get("docDate"), f.to()));
            }
            // Spring Data runs the same specification for the total, where an order is not allowed.
            if (Replacement.class.equals(query.getResultType())) {
                query.orderBy(cb.desc(r.get("docDate")), cb.desc(r.get("docNo")), cb.desc(r.get("id")));
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
    }
}
