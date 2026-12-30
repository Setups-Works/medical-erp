package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.List;

import com.setupsworks.marunthagam.modules.catalog.domain.Item;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Root;

import org.springframework.data.jpa.domain.Specification;

/** Found by Spring Data through its name. */
class ItemBatchesImpl implements ItemBatches {

    private final EntityManager entities;

    ItemBatchesImpl(EntityManager entities) {
        this.entities = entities;
    }

    @Override
    public List<Item> findRange(Specification<Item> which, int offset, int limit) {
        return query(which).setFirstResult(offset).setMaxResults(limit).getResultList();
    }

    @Override
    public List<Item> findAllForUpdate(Specification<Item> which) {
        return query(which).setLockMode(LockModeType.PESSIMISTIC_WRITE).getResultList();
    }

    private TypedQuery<Item> query(Specification<Item> which) {
        CriteriaBuilder cb = entities.getCriteriaBuilder();
        CriteriaQuery<Item> query = cb.createQuery(Item.class);
        Root<Item> item = query.from(Item.class);
        query.select(item).where(which.toPredicate(item, query, cb));
        return entities.createQuery(query);
    }

    @Override
    public void detach(Item item) {
        entities.detach(item);
    }
}
