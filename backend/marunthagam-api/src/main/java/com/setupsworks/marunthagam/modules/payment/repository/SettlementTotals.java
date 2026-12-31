package com.setupsworks.marunthagam.modules.payment.repository;

import java.math.BigDecimal;
import java.util.List;

import com.setupsworks.marunthagam.modules.payment.domain.SettlementAllocation;
import com.setupsworks.marunthagam.modules.payment.domain.SettlementDocument;
import com.setupsworks.marunthagam.modules.payment.domain.SettlementStatus;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Root;

import org.springframework.stereotype.Repository;

/** Counts and sums of a filtered list of payments or receipts. */
@Repository
public class SettlementTotals {

    /** The documents of one status, split by whether their cheque is post-dated. */
    public record Group(SettlementStatus status, boolean postDated, long count, BigDecimal amount) {
    }

    private final EntityManager entities;

    SettlementTotals(EntityManager entities) {
        this.entities = entities;
    }

    public <T extends SettlementDocument> List<Group> groups(Class<T> type, SettlementFilter filter) {
        CriteriaBuilder cb = entities.getCriteriaBuilder();
        CriteriaQuery<Tuple> query = cb.createTupleQuery();
        Root<T> document = query.from(type);
        query.select(cb.tuple(document.get("status"), document.get("postDated"), cb.count(document),
                cb.sum(document.<BigDecimal>get("amount"))));
        query.where(filter.where(document, cb));
        query.groupBy(document.get("status"), document.get("postDated"));
        return entities.createQuery(query).getResultList().stream().map(t -> new Group(t.get(0, SettlementStatus.class),
                t.get(1, Boolean.class), t.get(2, Long.class), t.get(3, BigDecimal.class))).toList();
    }

    /** Allocated to bills by the documents that are not reversed. */
    public <T extends SettlementDocument, A extends SettlementAllocation> BigDecimal allocated(Class<T> type,
            Class<A> allocationType, SettlementFilter filter) {
        CriteriaBuilder cb = entities.getCriteriaBuilder();
        CriteriaQuery<BigDecimal> query = cb.createQuery(BigDecimal.class);
        Root<A> allocation = query.from(allocationType);
        Root<T> document = query.from(type);
        query.select(cb.sum(allocation.<BigDecimal>get("amount")));
        query.where(cb.equal(allocation.get("documentId"), document.get("id")),
                cb.equal(allocation.get("tenantId"), document.get("tenantId")),
                cb.notEqual(document.get("status"), SettlementStatus.REVERSED), filter.where(document, cb));
        BigDecimal sum = entities.createQuery(query).getSingleResult();
        return sum == null ? BigDecimal.ZERO : sum;
    }
}
