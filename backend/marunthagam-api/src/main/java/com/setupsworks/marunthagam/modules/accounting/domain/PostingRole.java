package com.setupsworks.marunthagam.modules.accounting.domain;

import java.io.Serializable;
import java.util.List;

import org.hibernate.annotations.Immutable;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** One part of a document's voucher that a rule sends to a ledger, such as the output CGST of a sale. */
@Entity
@Immutable
@Table(name = "posting_role")
public class PostingRole {

    @Embeddable
    public record Key(@Column(name = "event_code") String event, @Column(name = "role_code") String role)
            implements Serializable {
    }

    @EmbeddedId
    private Key key;

    @Column(nullable = false)
    private String label;

    /** The ledger kinds it may post to, separated by commas. */
    @Column(name = "allowed_kinds", nullable = false)
    private String allowedKinds;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    protected PostingRole() {
    }

    public String getEvent() {
        return key.event();
    }

    public String getRole() {
        return key.role();
    }

    public String getLabel() {
        return label;
    }

    public List<String> getAllowedKinds() {
        return List.of(allowedKinds.split(","));
    }
}
