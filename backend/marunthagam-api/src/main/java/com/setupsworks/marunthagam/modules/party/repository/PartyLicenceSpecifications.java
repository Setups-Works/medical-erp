package com.setupsworks.marunthagam.modules.party.repository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.domain.PartyLicence;

import jakarta.persistence.criteria.From;
import jakarta.persistence.criteria.Predicate;

import org.springframework.data.jpa.domain.Specification;

/** The filters and order of the licences of active parties. */
public final class PartyLicenceSpecifications {

    private PartyLicenceSpecifications() {
    }

    /** {@code like}: a lower-case pattern over party names and licence numbers, escaped with a backslash. */
    public static Specification<PartyLicence> ofActiveParties(UUID tenantId, String like, LocalDate endsFrom,
            LocalDate endsTo) {
        return (licence, query, cb) -> {
            boolean rows = query != null && PartyLicence.class.equals(query.getResultType());
            From<?, ?> party = rows ? (From<?, ?>) licence.fetch("party") : licence.join("party");
            List<Predicate> where = new ArrayList<>();
            where.add(cb.equal(licence.get("tenantId"), tenantId));
            where.add(cb.isTrue(party.get("active")));
            if (like != null) {
                where.add(cb.or(cb.like(cb.lower(party.get("name")), like, '\\'),
                        cb.like(cb.lower(licence.get("number")), like, '\\')));
            }
            if (endsFrom != null) {
                where.add(cb.greaterThanOrEqualTo(licence.get("validTo"), endsFrom));
            }
            if (endsTo != null) {
                where.add(cb.lessThanOrEqualTo(licence.get("validTo"), endsTo));
            }
            if (rows) {
                query.orderBy(cb.asc(licence.get("validTo")), cb.asc(party.get("name")), cb.asc(licence.get("id")));
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
    }
}
