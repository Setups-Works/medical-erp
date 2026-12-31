package com.setupsworks.marunthagam.modules.accounting.domain;

import java.io.Serializable;
import java.time.LocalDate;

import org.hibernate.annotations.Immutable;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** The platform's default posting rule, used until a business has its own. Only migrations write it. */
@Entity
@Immutable
@Table(name = "system_posting_rule")
public class SystemPostingRule {

    @Embeddable
    public record Key(@Column(name = "event_code") String event, @Column(name = "role_code") String role,
            @Column(name = "effective_from") LocalDate effectiveFrom) implements Serializable {
    }

    @EmbeddedId
    private Key key;

    @Column(name = "ledger_system_code", nullable = false)
    private String ledgerCode;

    protected SystemPostingRule() {
    }

    public String getEvent() {
        return key.event();
    }

    public String getRole() {
        return key.role();
    }

    public LocalDate getEffectiveFrom() {
        return key.effectiveFrom();
    }

    public String getLedgerCode() {
        return ledgerCode;
    }
}
