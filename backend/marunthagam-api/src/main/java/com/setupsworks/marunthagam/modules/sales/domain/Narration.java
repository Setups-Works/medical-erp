package com.setupsworks.marunthagam.modules.sales.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A ready text for a voucher or document. */
@Entity
@Table(name = "narration")
@AttributeOverride(name = "name", column = @Column(name = "text", nullable = false))
public class Narration extends DocumentMaster {

    protected Narration() {
    }

    public Narration(UUID tenantId, UUID by, Instant now) {
        super(tenantId, by, now);
    }
}
