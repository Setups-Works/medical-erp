package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.catalog.domain.Bundle;

import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;

import org.springframework.data.jpa.domain.Specification;

/** The Bundle list's filters and order. */
public final class BundleSpecifications {

    private BundleSpecifications() {
    }

    /**
     * Bundles whose name, code, barcode or a medicine's name contains {@code q}, names starting with it first, then by
     * name. A null filter is left out.
     */
    public static Specification<Bundle> matching(UUID tenantId, String q, Boolean active) {
        return (bundle, query, cb) -> {
            Expression<String> name = cb.lower(bundle.get("name"));
            List<Predicate> where = new ArrayList<>();
            List<Order> order = new ArrayList<>();
            where.add(cb.equal(bundle.get("tenantId"), tenantId));
            if (q != null) {
                String contains = SearchText.contains(q);
                Subquery<UUID> withItem = query.subquery(UUID.class);
                Root<Bundle> other = withItem.from(Bundle.class);
                Join<Object, Object> item = other.join("lines").join("item");
                withItem.select(other.get("id")).where(cb.equal(other.get("tenantId"), tenantId),
                        cb.like(cb.lower(item.get("name")), contains, SearchText.ESCAPE));
                where.add(cb.or(cb.like(name, contains, SearchText.ESCAPE),
                        cb.like(cb.lower(bundle.get("code")), contains, SearchText.ESCAPE),
                        cb.like(cb.lower(bundle.get("barcode")), contains, SearchText.ESCAPE),
                        bundle.get("id").in(withItem)));
                Expression<Integer> rank = cb.<Integer>selectCase()
                        .when(cb.like(name, SearchText.startsWith(q), SearchText.ESCAPE), 0).otherwise(1);
                order.add(cb.asc(rank));
            }
            if (active != null) {
                where.add(cb.equal(bundle.get("active"), active));
            }
            // Spring Data runs the same specification for the totals, where an order is not allowed.
            if (Bundle.class.equals(query.getResultType())) {
                order.add(cb.asc(name));
                order.add(cb.asc(bundle.get("id")));
                query.orderBy(order);
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
    }
}
