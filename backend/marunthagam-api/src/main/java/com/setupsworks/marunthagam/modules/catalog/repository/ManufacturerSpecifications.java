package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.catalog.domain.Manufacturer;

import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Predicate;

import org.springframework.data.jpa.domain.Specification;

/** The Manufacturer list's filters and order. */
public final class ManufacturerSpecifications {

    private ManufacturerSpecifications() {
    }

    /**
     * Names, GSTINs and contact people containing {@code q}, names starting with it first, then by name. {@code role}
     * MANUFACTURER or MARKETER keeps only companies with that flag. A null filter is left out.
     */
    public static Specification<Manufacturer> matching(UUID tenantId, String q, String role, Boolean active) {
        return (company, query, cb) -> {
            Expression<String> name = cb.lower(company.get("name"));
            List<Predicate> where = new ArrayList<>();
            List<Order> order = new ArrayList<>();
            where.add(cb.equal(company.get("tenantId"), tenantId));
            if (q != null) {
                String contains = SearchText.contains(q);
                where.add(cb.or(cb.like(name, contains, SearchText.ESCAPE),
                        cb.like(cb.lower(company.get("gstin")), contains, SearchText.ESCAPE),
                        cb.like(cb.lower(company.get("contactPerson")), contains, SearchText.ESCAPE)));
                Expression<Integer> rank = cb.<Integer>selectCase()
                        .when(cb.like(name, SearchText.startsWith(q), SearchText.ESCAPE), 0).otherwise(1);
                order.add(cb.asc(rank));
            }
            if ("MANUFACTURER".equals(role)) {
                where.add(cb.isTrue(company.get("manufacturer")));
            }
            if ("MARKETER".equals(role)) {
                where.add(cb.isTrue(company.get("marketer")));
            }
            if (active != null) {
                where.add(cb.equal(company.get("active"), active));
            }
            // Spring Data runs the same specification for the total, where an order is not allowed.
            if (query != null && Manufacturer.class.equals(query.getResultType())) {
                order.add(cb.asc(name));
                order.add(cb.asc(company.get("id")));
                query.orderBy(order);
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
    }
}
