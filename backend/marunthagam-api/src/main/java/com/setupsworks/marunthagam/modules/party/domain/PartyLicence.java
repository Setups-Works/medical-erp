package com.setupsworks.marunthagam.modules.party.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** A licence a {@link Party} trades under, with its scan. */
@Entity
@Table(name = "party_licence")
public class PartyLicence extends TenantScopedEntity {

    /** {@code form}: a drug licence only. Already checked; null = not given. */
    public record Details(String kind, String form, String number, LocalDate validFrom, LocalDate validTo) {
    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "party_id", nullable = false)
    private Party party;

    @Column(nullable = false)
    private String kind;

    private String form;

    @Column(nullable = false)
    private String number;

    @Column(name = "valid_from")
    private LocalDate validFrom;

    @Column(name = "valid_to", nullable = false)
    private LocalDate validTo;

    /** A file of the files module. */
    @Column(name = "scan_file_id")
    private UUID scanFileId;

    protected PartyLicence() {
    }

    public PartyLicence(Party party, Details d, UUID by, Instant now) {
        super(party.getTenantId(), by, now);
        this.party = party;
        this.kind = d.kind();
        this.form = d.form();
        this.number = d.number();
        this.validFrom = d.validFrom();
        this.validTo = d.validTo();
    }

    public void changeScan(UUID fileId, UUID by, Instant now) {
        this.scanFileId = fileId;
        touched(by, now);
    }

    public Party getParty() {
        return party;
    }

    public String getKind() {
        return kind;
    }

    public String getForm() {
        return form;
    }

    public String getNumber() {
        return number;
    }

    public LocalDate getValidFrom() {
        return validFrom;
    }

    public LocalDate getValidTo() {
        return validTo;
    }

    public UUID getScanFileId() {
        return scanFileId;
    }
}
