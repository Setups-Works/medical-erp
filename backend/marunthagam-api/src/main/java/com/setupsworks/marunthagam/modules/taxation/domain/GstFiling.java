package com.setupsworks.marunthagam.modules.taxation.domain;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

/** That a return of a month was filed on the portal, and when. Written by the repository. */
@Entity
@IdClass(GstFiling.Key.class)
@Table(name = "gst_filing_status")
public class GstFiling {

    public record Key(UUID tenantId, UUID companyId, String period, String returnType) implements Serializable {
    }

    @Id
    @Column(name = "tenant_id")
    private UUID tenantId;

    @Id
    @Column(name = "company_id")
    private UUID companyId;

    @Id
    @Column(columnDefinition = "bpchar(7)")
    private String period;

    @Id
    @Column(name = "return_type")
    private String returnType;

    @Column(name = "filed_on")
    private LocalDate filedOn;

    protected GstFiling() {
    }

    public String getReturnType() {
        return returnType;
    }

    public LocalDate getFiledOn() {
        return filedOn;
    }
}
