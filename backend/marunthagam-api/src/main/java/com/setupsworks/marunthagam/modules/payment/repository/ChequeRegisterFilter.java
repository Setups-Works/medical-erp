package com.setupsworks.marunthagam.modules.payment.repository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.payment.domain.ChequeLeaf;

import jakarta.persistence.criteria.Predicate;

import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

/** Which used leaves the register shows; every part but the tenant is optional. {@code search}: payee, number or note. */
public record ChequeRegisterFilter(UUID tenantId, ChequeLeaf.Status status, UUID bookId, String search, LocalDate from,
        LocalDate to) {

    /** Newest cheque date first; a void leaf has none and comes before them, as PostgreSQL sorts. */
    public static final Sort NEWEST = Sort.by(Sort.Order.desc("chequeDate"), Sort.Order.desc("leafNo"),
            Sort.Order.asc("id"));

    public Specification<ChequeLeaf> toSpecification() {
        return (leaf, query, cb) -> {
            List<Predicate> all = new ArrayList<>();
            all.add(cb.equal(leaf.get("tenantId"), tenantId));
            all.add(status == null ? cb.notEqual(leaf.get("status"), ChequeLeaf.Status.UNUSED)
                    : cb.equal(leaf.get("status"), status));
            if (bookId != null) {
                all.add(cb.equal(leaf.get("book").get("id"), bookId));
            }
            if (search != null) {
                String like = SearchText.contains(search);
                all.add(cb.or(cb.like(cb.lower(leaf.get("payee")), like, SearchText.ESCAPE),
                        cb.like(leaf.get("leafNo").cast(String.class), like, SearchText.ESCAPE),
                        cb.like(cb.lower(leaf.get("memo")), like, SearchText.ESCAPE)));
            }
            if (from != null) {
                all.add(cb.greaterThanOrEqualTo(leaf.<LocalDate>get("chequeDate"), from));
            }
            if (to != null) {
                all.add(cb.lessThanOrEqualTo(leaf.<LocalDate>get("chequeDate"), to));
            }
            return cb.and(all.toArray(Predicate[]::new));
        };
    }
}
