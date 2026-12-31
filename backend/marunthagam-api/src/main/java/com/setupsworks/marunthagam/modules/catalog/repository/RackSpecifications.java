package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.catalog.domain.Rack;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Predicate;

import org.springframework.data.jpa.domain.Specification;

/** The Rack list's filters and order. */
public final class RackSpecifications {

    private RackSpecifications() {
    }

    /**
     * Codes or names containing {@code q}, those starting with it first, then by branch and code. A null filter is left
     * out. {@code branchOrder}: the branches in the order to show them (their names belong to the tenancy module).
     */
    public static Specification<Rack> matching(UUID tenantId, UUID branchId, String q, Boolean active,
            List<UUID> branchOrder) {
        return (rack, query, cb) -> {
            Expression<String> code = cb.lower(rack.get("code"));
            Expression<String> name = cb.lower(rack.get("name"));
            List<Predicate> where = new ArrayList<>();
            List<Order> order = new ArrayList<>();
            where.add(cb.equal(rack.get("tenantId"), tenantId));
            if (branchId != null) {
                where.add(cb.equal(rack.get("branchId"), branchId));
            }
            if (q != null) {
                String contains = SearchText.contains(q);
                String starts = SearchText.startsWith(q);
                where.add(cb.or(cb.like(code, contains, SearchText.ESCAPE), cb.like(name, contains, SearchText.ESCAPE)));
                Expression<Integer> rank = cb.<Integer>selectCase()
                        .when(cb.or(cb.like(code, starts, SearchText.ESCAPE), cb.like(name, starts, SearchText.ESCAPE)), 0)
                        .otherwise(1);
                order.add(cb.asc(rank));
            }
            if (active != null) {
                where.add(cb.equal(rack.get("active"), active));
            }
            // Spring Data runs the same specification for the total, where an order is not allowed.
            if (query != null && Rack.class.equals(query.getResultType())) {
                if (branchId == null && !branchOrder.isEmpty()) {
                    CriteriaBuilder.Case<Integer> place = cb.selectCase();
                    for (int n = 0; n < branchOrder.size(); n++) {
                        place = place.when(cb.equal(rack.get("branchId"), branchOrder.get(n)), n);
                    }
                    order.add(cb.asc(place.otherwise(branchOrder.size())));
                }
                order.add(cb.asc(rack.get("code")));
                order.add(cb.asc(rack.get("id")));
                query.orderBy(order);
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
    }
}
