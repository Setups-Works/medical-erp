package com.setupsworks.marunthagam.modules.returns.repository;

import java.math.BigDecimal;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Root;

import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;

/** The figures above a list of returns or credit notes: over everything the filter finds, not just the page. */
@Component
public class NetTotals {

    /** {@code net} counts posted documents only. */
    public record Totals(long count, BigDecimal net, long drafts) {
    }

    private final EntityManager em;

    NetTotals(EntityManager em) {
        this.em = em;
    }

    public <T> Totals of(Class<T> type, Specification<T> filter, Enum<?> posted, Enum<?> draft) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<Tuple> query = cb.createTupleQuery();
        Root<T> r = query.from(type);
        Expression<BigDecimal> net = cb.<BigDecimal>selectCase()
                .when(cb.equal(r.get("status"), posted), r.get("totals").<BigDecimal>get("grand"))
                .otherwise(BigDecimal.ZERO);
        Expression<Long> drafts = cb.<Long>selectCase().when(cb.equal(r.get("status"), draft), 1L).otherwise(0L);
        query.multiselect(cb.count(r), cb.sum(net), cb.sum(drafts)).where(filter.toPredicate(r, query, cb));
        Tuple row = em.createQuery(query).getSingleResult();
        BigDecimal sum = row.get(1, BigDecimal.class);
        Long open = row.get(2, Long.class);
        return new Totals(row.get(0, Long.class), sum == null ? BigDecimal.ZERO : sum, open == null ? 0 : open);
    }
}
