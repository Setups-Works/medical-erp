package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.catalog.domain.Salt;

import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Predicate;

import org.springframework.data.jpa.domain.Specification;

/** The Salt list's filters and order. */
public final class SaltSpecifications {

    private SaltSpecifications() {
    }

    /** Names containing {@code q}, those starting with it first, then by name. A null filter is left out. */
    public static Specification<Salt> matching(UUID tenantId, String q, Boolean active) {
        return (salt, query, cb) -> {
            Expression<String> name = cb.lower(salt.get("name"));
            List<Predicate> where = new ArrayList<>();
            List<Order> order = new ArrayList<>();
            where.add(cb.equal(salt.get("tenantId"), tenantId));
            if (q != null) {
                where.add(cb.like(name, SearchText.contains(q), SearchText.ESCAPE));
                Expression<Integer> rank = cb.<Integer>selectCase()
                        .when(cb.like(name, SearchText.startsWith(q), SearchText.ESCAPE), 0).otherwise(1);
                order.add(cb.asc(rank));
            }
            if (active != null) {
                where.add(cb.equal(salt.get("active"), active));
            }
            // Spring Data runs the same specification for the total, where an order is not allowed.
            if (query != null && Salt.class.equals(query.getResultType())) {
                order.add(cb.asc(name));
                order.add(cb.asc(salt.get("id")));
                query.orderBy(order);
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
    }
}
