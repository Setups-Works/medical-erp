package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.catalog.domain.Brand;

import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Predicate;

import org.springframework.data.jpa.domain.Specification;

/** The Brand list's filters and order. */
public final class BrandSpecifications {

    private BrandSpecifications() {
    }

    /**
     * Names containing {@code q}, names starting with it first, then by name. {@code companyId} matches the manufacturer
     * or the marketer. A null filter is left out.
     */
    public static Specification<Brand> matching(UUID tenantId, String q, UUID companyId, Boolean active) {
        return (brand, query, cb) -> {
            Expression<String> name = cb.lower(brand.get("name"));
            List<Predicate> where = new ArrayList<>();
            List<Order> order = new ArrayList<>();
            where.add(cb.equal(brand.get("tenantId"), tenantId));
            if (q != null) {
                where.add(cb.like(name, SearchText.contains(q), SearchText.ESCAPE));
                Expression<Integer> rank = cb.<Integer>selectCase()
                        .when(cb.like(name, SearchText.startsWith(q), SearchText.ESCAPE), 0).otherwise(1);
                order.add(cb.asc(rank));
            }
            if (companyId != null) {
                where.add(cb.or(cb.equal(brand.get("manufacturerId"), companyId),
                        cb.equal(brand.get("marketerId"), companyId)));
            }
            if (active != null) {
                where.add(cb.equal(brand.get("active"), active));
            }
            // Spring Data runs the same specification for the total, where an order is not allowed.
            if (query != null && Brand.class.equals(query.getResultType())) {
                order.add(cb.asc(name));
                order.add(cb.asc(brand.get("id")));
                query.orderBy(order);
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
    }
}
