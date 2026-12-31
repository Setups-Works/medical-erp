package com.setupsworks.marunthagam.modules.returns.repository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.returns.domain.ReturnInspectionFilter;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturn;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnLine;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnStatus;

import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;

import org.springframework.data.jpa.domain.Specification;

/** The filters of the inspection worklist, newest return first. */
public final class ReturnInspectionSpecifications {

    /** Every one is optional. */
    public record Filter(UUID branchId, String search, LocalDate from, LocalDate to) {
    }

    private ReturnInspectionSpecifications() {
    }

    /** {@code search} looks in the return and invoice numbers, the customer, the medicine and the batch. */
    public static Specification<SalesReturnLine> matching(UUID tenantId, ReturnInspectionFilter tab, Filter f) {
        return (l, query, cb) -> {
            Join<SalesReturnLine, SalesReturn> r = l.join("salesReturn");
            List<Predicate> where = new ArrayList<>();
            where.add(cb.equal(l.get("tenantId"), tenantId));
            Predicate draft = cb.equal(r.get("status"), SalesReturnStatus.DRAFT);
            Predicate inspected = cb.isNotNull(l.get("inspectionResult"));
            where.add(switch (tab) {
                case PENDING -> cb.and(draft, cb.not(inspected));
                case INSPECTED -> inspected;
                case ALL -> cb.or(draft, inspected);
            });
            if (f.branchId() != null) {
                where.add(cb.equal(r.get("place").get("id"), f.branchId()));
            }
            if (f.search() != null) {
                String contains = SearchText.contains(f.search());
                Expression<String> name = cb.coalesce(r.get("customerName"), r.join("party", JoinType.LEFT).get("name"));
                where.add(cb.or(cb.like(cb.lower(r.get("returnNo")), contains, SearchText.ESCAPE),
                        cb.like(cb.lower(name), contains, SearchText.ESCAPE),
                        cb.like(cb.lower(r.join("bill", JoinType.LEFT).get("docNo")), contains, SearchText.ESCAPE),
                        cb.like(cb.lower(l.get("itemName")), contains, SearchText.ESCAPE),
                        cb.like(cb.lower(l.get("batchNo")), contains, SearchText.ESCAPE)));
            }
            if (f.from() != null) {
                where.add(cb.greaterThanOrEqualTo(r.get("returnDate"), f.from()));
            }
            if (f.to() != null) {
                where.add(cb.lessThanOrEqualTo(r.get("returnDate"), f.to()));
            }
            // Spring Data runs the same specification for the total, where an order is not allowed.
            if (SalesReturnLine.class.equals(query.getResultType())) {
                query.orderBy(cb.desc(r.get("returnDate")), cb.desc(r.get("createdAt")), cb.desc(r.get("id")),
                        cb.asc(l.get("lineNo")));
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
    }
}
