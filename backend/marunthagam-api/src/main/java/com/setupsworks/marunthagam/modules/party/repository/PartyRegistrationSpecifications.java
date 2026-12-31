package com.setupsworks.marunthagam.modules.party.repository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.party.domain.PartyRegistration;

import jakarta.persistence.criteria.Predicate;

import org.springframework.data.jpa.domain.Specification;

/** The filters and order of the registration links list. */
public final class PartyRegistrationSpecifications {

    private PartyRegistrationSpecifications() {
    }

    /** Newest first. EXPIRED is not stored: it is SENT past its time at {@code now}. A null filter is left out. */
    public static Specification<PartyRegistration> matching(UUID tenantId, String status, String q, Instant now) {
        return (link, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            where.add(cb.equal(link.get("tenantId"), tenantId));
            if (PartyRegistration.EXPIRED.equals(status)) {
                where.add(cb.equal(link.get("status"), PartyRegistration.SENT));
                where.add(cb.lessThanOrEqualTo(link.get("expiresAt"), now));
            } else if (status != null) {
                where.add(cb.equal(link.get("status"), status));
                if (PartyRegistration.SENT.equals(status)) {
                    where.add(cb.greaterThan(link.get("expiresAt"), now));
                }
            }
            if (q != null) {
                String contains = SearchText.contains(q);
                where.add(cb.or(cb.like(cb.lower(link.get("recipientName")), contains, SearchText.ESCAPE),
                        cb.like(cb.lower(link.get("submittedName")), contains, SearchText.ESCAPE),
                        cb.like(cb.lower(link.get("submittedGstin")), contains, SearchText.ESCAPE)));
            }
            // Spring Data runs the same specification for the total, where an order is not allowed.
            if (query != null && PartyRegistration.class.equals(query.getResultType())) {
                query.orderBy(cb.desc(link.get("createdAt")), cb.desc(link.get("id")));
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
    }
}
