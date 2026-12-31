package com.setupsworks.marunthagam.modules.sales.repository;

import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.springframework.stereotype.Component;

/** Links from a sales document to rows other modules keep. The caller has already checked that the row may be used. */
@Component
public class SaleReferences {

    private final EntityManager em;

    SaleReferences(EntityManager em) {
        this.em = em;
    }

    /** Null for a null id; the row itself is read when its name is first needed. */
    public <T> T of(Class<T> type, UUID id) {
        return id == null ? null : em.getReference(type, id);
    }
}
