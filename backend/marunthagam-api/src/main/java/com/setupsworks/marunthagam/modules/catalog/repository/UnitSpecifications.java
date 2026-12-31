package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.catalog.domain.Unit;

import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Predicate;

import org.springframework.data.jpa.domain.Specification;

/** The Unit list's filters and order. */
public final class UnitSpecifications {

    private UnitSpecifications() {
    }

    /** Codes or names containing {@code q}, those starting with it first, then by name. A null filter is left out. */
    public static Specification<Unit> matching(UUID tenantId, String q, Boolean active) {
        return (unit, query, cb) -> {
            Expression<String> code = cb.lower(unit.get("code"));
            Expression<String> name = cb.lower(unit.get("name"));
            List<Predicate> where = new ArrayList<>();
            List<Order> order = new ArrayList<>();
            where.add(cb.equal(unit.get("tenantId"), tenantId));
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
                where.add(cb.equal(unit.get("active"), active));
            }
            // Spring Data runs the same specification for the total, where an order is not allowed.
            if (query != null && Unit.class.equals(query.getResultType())) {
                order.add(cb.asc(name));
                order.add(cb.asc(unit.get("id")));
                query.orderBy(order);
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
    }
}
