package com.setupsworks.marunthagam.modules.compliance.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/** A salt that belongs to an allergy family (for example the penicillins). Shared reference data, read only. */
@Entity
@Immutable
@Table(name = "allergy_family")
public class AllergyFamily {

    @Embeddable
    public record Key(@Column(name = "family") String family, @Column(name = "salt") String salt) {
    }

    @EmbeddedId
    private Key id;

    protected AllergyFamily() {
    }

    public String getFamily() {
        return id.family();
    }

    public String getSalt() {
        return id.salt();
    }
}
