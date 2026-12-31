package com.setupsworks.marunthagam.modules.returns.repository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.returns.domain.Claim;
import com.setupsworks.marunthagam.modules.returns.domain.CustomerClaim;
import com.setupsworks.marunthagam.modules.returns.domain.SupplierClaim;

import jakarta.persistence.criteria.Predicate;

import org.springframework.data.jpa.domain.Specification;

/** The filters the two claim lists share, newest first. */
public final class ClaimSpecifications {

    /** Every one is optional. */
    public record Filter(Enum<?> status, UUID partyId, UUID branchId, String claimType, String search, LocalDate from,
            LocalDate to) {
    }

    private ClaimSpecifications() {
    }

    /** {@code search} looks in the claim and credit note numbers and the supplier's name. */
    public static Specification<SupplierClaim> supplier(UUID tenantId, Filter f) {
        return matching(SupplierClaim.class, tenantId, f, List.of("docNo", "creditNoteNo"));
    }

    /** {@code search} looks in the claim, credit note and bill numbers and the customer's name. */
    public static Specification<CustomerClaim> customer(UUID tenantId, Filter f) {
        return matching(CustomerClaim.class, tenantId, f, List.of("docNo", "creditNoteNo", "invoiceRef"));
    }

    private static <T extends Claim> Specification<T> matching(Class<T> type, UUID tenantId, Filter f,
            List<String> numbers) {
        return (c, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            where.add(cb.equal(c.get("tenantId"), tenantId));
            if (f.status() != null) {
                where.add(cb.equal(c.get("status"), f.status()));
            }
            if (f.partyId() != null) {
                where.add(cb.equal(c.get("party").get("id"), f.partyId()));
            }
            if (f.branchId() != null) {
                where.add(cb.equal(c.get("place").get("id"), f.branchId()));
            }
            if (f.claimType() != null) {
                where.add(cb.equal(c.get("claimType"), f.claimType()));
            }
            if (f.search() != null) {
                String contains = SearchText.contains(f.search());
                List<Predicate> any = new ArrayList<>();
                any.add(cb.like(cb.lower(c.get("party").get("name")), contains, SearchText.ESCAPE));
                numbers.forEach(n -> any.add(cb.like(cb.lower(c.get(n)), contains, SearchText.ESCAPE)));
                where.add(cb.or(any.toArray(Predicate[]::new)));
            }
            if (f.from() != null) {
                where.add(cb.greaterThanOrEqualTo(c.get("docDate"), f.from()));
            }
            if (f.to() != null) {
                where.add(cb.lessThanOrEqualTo(c.get("docDate"), f.to()));
            }
            // Spring Data runs the same specification for the total, where an order is not allowed.
            if (type.equals(query.getResultType())) {
                query.orderBy(cb.desc(c.get("docDate")), cb.desc(c.get("createdAt")), cb.desc(c.get("id")));
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
    }
}
