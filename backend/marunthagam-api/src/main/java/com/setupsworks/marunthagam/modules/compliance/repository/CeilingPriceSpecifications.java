package com.setupsworks.marunthagam.modules.compliance.repository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.compliance.domain.CeilingPrice;
import com.setupsworks.marunthagam.modules.compliance.domain.ComplianceMedicine;

import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;

import org.springframework.data.jpa.domain.Specification;

/** The ceiling price list's filters and order. */
public final class CeilingPriceSpecifications {

    private CeilingPriceSpecifications() {
    }

    /**
     * Medicine name or notification number containing {@code q}; {@code active} true = in force on {@code today}, false =
     * not (ended or not started yet). A null filter is left out. Newest start first.
     */
    public static Specification<CeilingPrice> matching(UUID tenantId, String q, Boolean active, UUID itemId,
            LocalDate today) {
        return (price, query, cb) -> {
            Join<CeilingPrice, ComplianceMedicine> item = price.join("item", JoinType.INNER);
            List<Predicate> where = new ArrayList<>();
            where.add(cb.equal(price.get("tenantId"), tenantId));
            if (q != null) {
                String contains = SearchText.contains(q);
                where.add(cb.or(cb.like(cb.lower(item.get("name")), contains, SearchText.ESCAPE),
                        cb.like(cb.lower(price.get("notificationNo")), contains, SearchText.ESCAPE)));
            }
            if (itemId != null) {
                where.add(cb.equal(item.get("id"), itemId));
            }
            if (active != null) {
                where.add(active
                        ? cb.and(cb.lessThanOrEqualTo(price.get("validFrom"), today),
                                cb.or(cb.isNull(price.get("validTo")), cb.greaterThanOrEqualTo(price.get("validTo"), today)))
                        : cb.or(cb.greaterThan(price.get("validFrom"), today), cb.lessThan(price.get("validTo"), today)));
            }
            // Spring Data runs the same specification for the total, where an order is not allowed.
            if (query != null && CeilingPrice.class.equals(query.getResultType())) {
                query.orderBy(cb.desc(price.get("validFrom")), cb.asc(cb.lower(item.get("name"))), cb.asc(price.get("id")));
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
    }
}
