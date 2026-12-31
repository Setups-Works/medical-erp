package com.setupsworks.marunthagam.modules.compliance.repository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.compliance.domain.DestructionStatus;
import com.setupsworks.marunthagam.modules.compliance.domain.StockDestruction;
import com.setupsworks.marunthagam.modules.compliance.domain.StockDestructionLine;

import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;

import org.springframework.data.jpa.domain.Specification;

public final class StockDestructionSpecifications {

    private StockDestructionSpecifications() {
    }

    /** {@code q} looks in the record and write-off numbers, the place, and the medicines and batches; newest first. */
    public static Specification<StockDestruction> matching(UUID tenantId, Collection<UUID> branches,
            DestructionStatus status, UUID branchId, LocalDate from, LocalDate to, String q) {
        return (d, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            where.add(cb.equal(d.get("tenantId"), tenantId));
            where.add(d.get("branchId").in(branches));
            if (status != null) {
                where.add(cb.equal(d.get("status"), status));
            }
            if (branchId != null) {
                where.add(cb.equal(d.get("branchId"), branchId));
            }
            if (from != null) {
                where.add(cb.greaterThanOrEqualTo(d.get("destroyedOn"), from));
            }
            if (to != null) {
                where.add(cb.lessThanOrEqualTo(d.get("destroyedOn"), to));
            }
            if (q != null) {
                String contains = SearchText.contains(q);
                Subquery<Integer> lines = query.subquery(Integer.class);
                Root<StockDestructionLine> line = lines.from(StockDestructionLine.class);
                lines.select(cb.literal(1)).where(cb.equal(line.get("tenantId"), d.get("tenantId")),
                        cb.equal(line.get("destruction"), d),
                        cb.or(cb.like(cb.lower(line.get("itemName")), contains, SearchText.ESCAPE),
                                cb.like(cb.lower(line.get("batchNo")), contains, SearchText.ESCAPE)));
                where.add(cb.or(cb.like(cb.lower(d.get("docNo")), contains, SearchText.ESCAPE),
                        cb.like(cb.lower(d.get("adjustmentNo")), contains, SearchText.ESCAPE),
                        cb.like(cb.lower(d.get("location")), contains, SearchText.ESCAPE), cb.exists(lines)));
            }
            // Spring Data runs the same specification for the total, where an order is not allowed.
            if (StockDestruction.class.equals(query.getResultType())) {
                query.orderBy(cb.desc(d.get("destroyedOn")), cb.desc(d.get("createdAt")), cb.desc(d.get("id")));
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
    }
}
