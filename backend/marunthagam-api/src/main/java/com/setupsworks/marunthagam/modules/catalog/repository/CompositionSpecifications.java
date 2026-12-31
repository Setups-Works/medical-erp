package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.catalog.domain.Composition;

import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;

import org.springframework.data.jpa.domain.Specification;

/** The Composition list's filters and order. */
public final class CompositionSpecifications {

    private CompositionSpecifications() {
    }

    /** Compositions with a salt whose name contains {@code q}, newest first. A null filter is left out. */
    public static Specification<Composition> matching(UUID tenantId, String q, Boolean active) {
        return (composition, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            where.add(cb.equal(composition.get("tenantId"), tenantId));
            if (q != null) {
                Subquery<UUID> withSalt = query.subquery(UUID.class);
                Root<Composition> other = withSalt.from(Composition.class);
                Join<Object, Object> salt = other.join("lines").join("salt");
                withSalt.select(other.get("id")).where(cb.equal(other.get("tenantId"), tenantId),
                        cb.like(cb.lower(salt.get("name")), SearchText.contains(q), SearchText.ESCAPE));
                where.add(composition.get("id").in(withSalt));
            }
            if (active != null) {
                where.add(cb.equal(composition.get("active"), active));
            }
            // Spring Data runs the same specification for the total, where an order is not allowed.
            if (Composition.class.equals(query.getResultType())) {
                query.orderBy(cb.desc(composition.get("createdAt")), cb.desc(composition.get("id")));
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
    }
}
