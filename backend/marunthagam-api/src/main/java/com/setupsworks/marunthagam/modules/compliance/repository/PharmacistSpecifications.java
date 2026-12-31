package com.setupsworks.marunthagam.modules.compliance.repository;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.compliance.domain.Pharmacist;
import com.setupsworks.marunthagam.modules.compliance.domain.PharmacistDetails;

import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;

import org.springframework.data.jpa.domain.Specification;

/** The Pharmacist list's filters and order. */
public final class PharmacistSpecifications {

    private PharmacistSpecifications() {
    }

    /**
     * Name or registration number containing {@code q}; names starting with it first, then by name. A branch keeps its own
     * pharmacists and those who work at every branch (branch null).
     */
    public static Specification<Pharmacist> matching(UUID tenantId, String q, Boolean active, UUID branchId) {
        return (pharmacist, query, cb) -> {
            Path<PharmacistDetails> details = pharmacist.get("details");
            Expression<String> name = cb.lower(details.get("name"));
            List<Predicate> where = new ArrayList<>();
            List<Order> order = new ArrayList<>();
            where.add(cb.equal(pharmacist.get("tenantId"), tenantId));
            if (q != null) {
                String contains = SearchText.contains(q);
                where.add(cb.or(cb.like(name, contains, SearchText.ESCAPE),
                        cb.like(cb.lower(details.get("regNo")), contains, SearchText.ESCAPE)));
                order.add(cb.asc(cb.<Integer>selectCase()
                        .when(cb.like(name, SearchText.startsWith(q), SearchText.ESCAPE), 0).otherwise(1)));
            }
            if (active != null) {
                where.add(cb.equal(details.get("active"), active));
            }
            if (branchId != null) {
                where.add(cb.or(cb.equal(details.get("branchId"), branchId), cb.isNull(details.get("branchId"))));
            }
            // Spring Data runs the same specification for the total, where an order is not allowed.
            if (query != null && Pharmacist.class.equals(query.getResultType())) {
                order.add(cb.asc(name));
                order.add(cb.asc(pharmacist.get("id")));
                query.orderBy(order);
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
    }
}
