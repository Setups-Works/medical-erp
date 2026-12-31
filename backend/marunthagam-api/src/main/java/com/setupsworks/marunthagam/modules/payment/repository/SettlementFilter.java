package com.setupsworks.marunthagam.modules.payment.repository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.payment.domain.SettlementDocument;
import com.setupsworks.marunthagam.modules.payment.domain.SettlementStatus;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;

import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

/**
 * Which payments or receipts a list shows; every part but the tenant is optional. {@code search} looks in the number,
 * the reference and the cheque number; {@code createdBy} holds a field collector to their own.
 */
public record SettlementFilter(UUID tenantId, UUID partyId, SettlementStatus status, LocalDate from, LocalDate to,
        String search, UUID createdBy) {

    /** Newest day first; ties by the moment it was recorded. */
    public static final Sort NEWEST = Sort.by(Sort.Direction.DESC, "docDate", "createdAt", "id");

    public <T extends SettlementDocument> Specification<T> toSpecification() {
        return (document, query, cb) -> where(document, cb);
    }

    /** The same rows whatever their status: the tabs of a list count every status. */
    public SettlementFilter anyStatus() {
        return new SettlementFilter(tenantId, partyId, null, from, to, search, createdBy);
    }

    Predicate where(Path<? extends SettlementDocument> document, CriteriaBuilder cb) {
        List<Predicate> all = new ArrayList<>();
        all.add(cb.equal(document.get("tenantId"), tenantId));
        if (partyId != null) {
            all.add(cb.equal(document.get("partyId"), partyId));
        }
        if (status != null) {
            all.add(cb.equal(document.get("status"), status));
        }
        if (from != null) {
            all.add(cb.greaterThanOrEqualTo(document.<LocalDate>get("docDate"), from));
        }
        if (to != null) {
            all.add(cb.lessThanOrEqualTo(document.<LocalDate>get("docDate"), to));
        }
        if (search != null) {
            String like = SearchText.contains(search);
            all.add(cb.or(cb.like(cb.lower(document.get("docNo")), like, SearchText.ESCAPE),
                    cb.like(cb.lower(document.get("reference")), like, SearchText.ESCAPE),
                    cb.like(cb.lower(document.get("cheque").get("chequeNo")), like, SearchText.ESCAPE)));
        }
        if (createdBy != null) {
            all.add(cb.equal(document.get("createdBy"), createdBy));
        }
        return cb.and(all.toArray(Predicate[]::new));
    }
}
