package com.setupsworks.marunthagam.modules.compliance.repository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.compliance.domain.BannedDrug;
import com.setupsworks.marunthagam.modules.compliance.domain.BannedDrugRules.Kind;
import com.setupsworks.marunthagam.modules.compliance.domain.BannedDrugRules.Status;
import com.setupsworks.marunthagam.modules.compliance.domain.ComplianceMedicine;

import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;

import org.springframework.data.jpa.domain.Specification;

/** The banned drug list's filters and order. */
public final class BannedDrugSpecifications {

    /** A null filter is left out. */
    public record Filter(String q, Kind kind, Status status, UUID itemId, LocalDate from, LocalDate to) {
    }

    private BannedDrugSpecifications() {
    }

    /** {@code q} is found in the title, reference, batch and medicine name. Newest notice first. */
    public static Specification<BannedDrug> matching(UUID tenantId, Filter f) {
        return (drug, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            where.add(cb.equal(drug.get("tenantId"), tenantId));
            if (f.q() != null) {
                String contains = SearchText.contains(f.q());
                Join<BannedDrug, ComplianceMedicine> item = drug.join("item", JoinType.LEFT);
                where.add(cb.or(cb.like(cb.lower(drug.get("title")), contains, SearchText.ESCAPE),
                        cb.like(cb.lower(drug.get("referenceNo")), contains, SearchText.ESCAPE),
                        cb.like(cb.lower(drug.get("batchNo")), contains, SearchText.ESCAPE),
                        cb.like(cb.lower(item.get("name")), contains, SearchText.ESCAPE)));
            }
            if (f.kind() != null) {
                where.add(cb.equal(drug.get("kind"), f.kind()));
            }
            if (f.status() != null) {
                where.add(cb.equal(drug.get("status"), f.status()));
            }
            if (f.itemId() != null) {
                where.add(cb.equal(drug.get("item").get("id"), f.itemId()));
            }
            if (f.from() != null) {
                where.add(cb.greaterThanOrEqualTo(drug.get("notifiedOn"), f.from()));
            }
            if (f.to() != null) {
                where.add(cb.lessThanOrEqualTo(drug.get("notifiedOn"), f.to()));
            }
            // Spring Data runs the same specification for the total, where an order is not allowed.
            if (query != null && BannedDrug.class.equals(query.getResultType())) {
                query.orderBy(cb.desc(drug.get("notifiedOn")), cb.desc(drug.get("createdAt")), cb.desc(drug.get("id")));
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
    }
}
