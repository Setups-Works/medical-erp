package com.setupsworks.marunthagam.modules.party.repository;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.domain.PartyType;

import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Predicate;

import org.springframework.data.jpa.domain.Specification;

/** The filters and order of the supplier list, the customer list and the merge pickers. */
public final class PartySpecifications {

    private PartySpecifications() {
    }

    /**
     * Names, codes, GSTINs and phones containing {@code q}, names starting with it first, then by name. A null filter is
     * left out.
     */
    public static Specification<Party> matching(UUID tenantId, Collection<PartyType> types, String q, Boolean active) {
        return (party, query, cb) -> {
            Expression<String> name = cb.lower(party.get("name"));
            List<Predicate> where = new ArrayList<>();
            List<Order> order = new ArrayList<>();
            where.add(cb.equal(party.get("tenantId"), tenantId));
            where.add(party.get("type").in(types));
            if (q != null) {
                String contains = SearchText.contains(q);
                where.add(cb.or(cb.like(name, contains, SearchText.ESCAPE),
                        cb.like(cb.lower(party.get("code")), contains, SearchText.ESCAPE),
                        cb.like(cb.lower(party.get("gstin")), contains, SearchText.ESCAPE),
                        cb.like(party.get("phone"), contains, SearchText.ESCAPE)));
                Expression<Integer> rank = cb.<Integer>selectCase()
                        .when(cb.like(name, SearchText.startsWith(q), SearchText.ESCAPE), 0).otherwise(1);
                order.add(cb.asc(rank));
            }
            if (active != null) {
                where.add(cb.equal(party.get("active"), active));
            }
            // Spring Data runs the same specification for the total, where an order is not allowed.
            if (query != null && Party.class.equals(query.getResultType())) {
                order.add(cb.asc(name));
                order.add(cb.asc(party.get("id")));
                query.orderBy(order);
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
    }

    public static Specification<Party> notMerged() {
        return (party, query, cb) -> cb.isNull(party.get("mergedIntoId"));
    }
}
