package com.setupsworks.marunthagam.modules.compliance.repository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.compliance.domain.Prescription;
import com.setupsworks.marunthagam.modules.compliance.domain.PrescriptionLine;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Nulls;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;

import org.springframework.data.jpa.domain.Specification;

/** Filters over captured prescriptions. Patient names are sealed, so they are never searched. */
public final class PrescriptionSpecifications {

    private PrescriptionSpecifications() {
    }

    /** The register: one schedule at the given branches; {@code q} looks in the Rx number and the drug names. */
    public static Specification<Prescription> register(UUID tenantId, Collection<UUID> branchIds, String schedule,
            LocalDate from, LocalDate to, String q) {
        return (rx, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            where.add(cb.equal(rx.get("tenantId"), tenantId));
            where.add(rx.get("branchId").in(branchIds));
            where.add(cb.equal(rx.get("scheduleCode"), schedule));
            if (from != null) {
                where.add(cb.greaterThanOrEqualTo(rx.get("rxDate"), from));
            }
            if (to != null) {
                where.add(cb.lessThanOrEqualTo(rx.get("rxDate"), to));
            }
            if (q != null) {
                String contains = SearchText.contains(q);
                Subquery<Integer> lines = query.subquery(Integer.class);
                Root<PrescriptionLine> line = lines.from(PrescriptionLine.class);
                lines.select(cb.literal(1)).where(cb.equal(line.get("tenantId"), rx.get("tenantId")),
                        cb.equal(line.get("prescriptionId"), rx.get("id")),
                        cb.like(cb.lower(line.get("drugName")), contains, SearchText.ESCAPE));
                where.add(cb.or(cb.like(cb.lower(rx.get("rxNumber")), contains, SearchText.ESCAPE), cb.exists(lines)));
            }
            newestFirst(rx, query, cb);
            return cb.and(where.toArray(Predicate[]::new));
        };
    }

    /** The prescription list at the given branches; {@code q} looks in the Rx number and the bill number. */
    public static Specification<Prescription> list(UUID tenantId, Collection<UUID> branchIds, String q,
            String schedule, LocalDate from, LocalDate to) {
        return (rx, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            where.add(cb.equal(rx.get("tenantId"), tenantId));
            where.add(rx.get("branchId").in(branchIds));
            if (q != null) {
                String contains = SearchText.contains(q);
                where.add(cb.or(cb.like(cb.lower(rx.get("rxNumber")), contains, SearchText.ESCAPE),
                        cb.like(cb.lower(rx.get("invoiceNumber")), contains, SearchText.ESCAPE)));
            }
            if (schedule != null) {
                where.add(cb.equal(rx.get("scheduleCode"), schedule));
            }
            if (from != null) {
                where.add(cb.greaterThanOrEqualTo(rx.get("rxDate"), from));
            }
            if (to != null) {
                where.add(cb.lessThanOrEqualTo(rx.get("rxDate"), to));
            }
            newestFirst(rx, query, cb);
            return cb.and(where.toArray(Predicate[]::new));
        };
    }

    /** Prescriptions linked to any of these sales, at the given branches. */
    public static Specification<Prescription> linkedTo(UUID tenantId, Collection<UUID> invoiceIds,
            Collection<UUID> branchIds) {
        return (rx, query, cb) -> {
            newestFirst(rx, query, cb);
            return cb.and(cb.equal(rx.get("tenantId"), tenantId), rx.get("invoiceId").in(invoiceIds),
                    rx.get("branchId").in(branchIds));
        };
    }

    /** Newest prescription date first; a stable tie-break so paging never repeats a row. */
    private static void newestFirst(Root<Prescription> rx, CriteriaQuery<?> query, CriteriaBuilder cb) {
        // Spring Data runs the same specification for the total, where an order is not allowed.
        if (Prescription.class.equals(query.getResultType())) {
            query.orderBy(cb.desc(rx.get("rxDate"), Nulls.LAST), cb.desc(rx.get("createdAt")), cb.asc(rx.get("id")));
        }
    }
}
