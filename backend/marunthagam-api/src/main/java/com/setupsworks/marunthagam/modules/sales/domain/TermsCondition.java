package com.setupsworks.marunthagam.modules.sales.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Terms printed on a document, under a title. */
@Entity
@Table(name = "terms_condition")
@AttributeOverride(name = "name", column = @Column(name = "title", nullable = false))
public class TermsCondition extends DocumentMaster {

    @Column(nullable = false)
    private String body;

    protected TermsCondition() {
    }

    public TermsCondition(UUID tenantId, UUID by, Instant now) {
        super(tenantId, by, now);
    }

    @Override
    protected void put(MasterDetails d) {
        this.body = d.body();
    }

    @Override
    public MasterDetails details() {
        return new MasterDetails(null, getName(), null, null, null, null, body, isActive(), null);
    }
}
