package com.setupsworks.marunthagam.modules.purchase.repository;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.purchase.domain.Indent;
import com.setupsworks.marunthagam.modules.purchase.domain.IndentStatus;

import jakarta.persistence.criteria.Predicate;

import org.springframework.data.jpa.domain.Specification;

/** The filters of the indent list. */
public final class IndentSpecifications {

    private IndentSpecifications() {
    }

    /** {@code onlyBranches} null: every branch. {@code pattern} is an escaped, lower-case LIKE pattern. */
    public static Specification<Indent> matching(UUID tenantId, IndentStatus status, UUID branchId,
            Collection<UUID> onlyBranches, String pattern) {
        return (indent, query, cb) -> {
            List<Predicate> all = new ArrayList<>();
            all.add(cb.equal(indent.get("tenantId"), tenantId));
            if (status != null) {
                all.add(cb.equal(indent.get("status"), status));
            }
            if (branchId != null) {
                all.add(cb.equal(indent.get("branch").get("id"), branchId));
            }
            if (onlyBranches != null) {
                all.add(onlyBranches.isEmpty() ? cb.disjunction() : indent.get("branch").get("id").in(onlyBranches));
            }
            if (pattern != null) {
                all.add(cb.like(cb.lower(indent.get("docNo")), pattern, SearchText.ESCAPE));
            }
            return cb.and(all.toArray(Predicate[]::new));
        };
    }
}
