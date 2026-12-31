package com.setupsworks.marunthagam.modules.payment.repository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.payment.domain.CollectionRules.Status;
import com.setupsworks.marunthagam.modules.payment.domain.CollectionSheet;

import jakarta.persistence.criteria.Predicate;

import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

/**
 * Which sheets a list shows; every part but the tenant is optional. {@code search} looks in the number;
 * {@code namedLike} are the salesmen whose name has the same text (they belong to another module).
 */
public record CollectionSheetFilter(UUID tenantId, Status status, UUID salesmanId, LocalDate from, LocalDate to,
        String search, Collection<UUID> namedLike) {

    public static final Sort NEWEST = Sort.by(Sort.Direction.DESC, "sheetDate", "id");

    public Specification<CollectionSheet> toSpecification() {
        return (sheet, query, cb) -> {
            List<Predicate> all = new ArrayList<>();
            all.add(cb.equal(sheet.get("tenantId"), tenantId));
            if (status != null) {
                all.add(cb.equal(sheet.get("status"), status));
            }
            if (salesmanId != null) {
                all.add(cb.equal(sheet.get("salesmanId"), salesmanId));
            }
            if (from != null) {
                all.add(cb.greaterThanOrEqualTo(sheet.<LocalDate>get("sheetDate"), from));
            }
            if (to != null) {
                all.add(cb.lessThanOrEqualTo(sheet.<LocalDate>get("sheetDate"), to));
            }
            if (search != null) {
                Predicate number = cb.like(cb.lower(sheet.get("docNo")), SearchText.contains(search), SearchText.ESCAPE);
                all.add(namedLike.isEmpty() ? number : cb.or(number, sheet.get("salesmanId").in(namedLike)));
            }
            return cb.and(all.toArray(Predicate[]::new));
        };
    }
}
