package com.setupsworks.marunthagam.modules.sales.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** How the business prints one document type (DOC-05): the fields, its own terms, the copies and what each says. */
@Entity
@Table(name = "print_design")
public class PrintDesign extends TenantScopedEntity {

    @Column(name = "doc_type", nullable = false, updatable = false)
    private String docType;

    /** The codes of the fields shown, in the order of the reference list. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private List<String> fields;

    /** Instead of the terms in Settings. */
    private String terms;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(nullable = false)
    private int copies;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "copy_labels", nullable = false)
    private List<String> copyLabels;

    @Column(name = "logo_file_id")
    private UUID logoFileId;

    protected PrintDesign() {
    }

    public PrintDesign(UUID tenantId, String docType, UUID by, Instant now) {
        super(tenantId, by, now);
        this.docType = docType;
    }

    /** One label per copy. */
    public void change(List<String> shown, String ownTerms, List<String> labels, UUID by, Instant now) {
        touched(by, now);
        this.fields = shown;
        this.terms = ownTerms;
        this.copies = labels.size();
        this.copyLabels = labels;
    }

    public void changeLogo(UUID fileId, UUID by, Instant now) {
        touched(by, now);
        this.logoFileId = fileId;
    }

    public boolean hasLogo() {
        return logoFileId != null;
    }

    public String getDocType() {
        return docType;
    }

    public List<String> getFields() {
        return fields;
    }

    public String getTerms() {
        return terms;
    }

    public int getCopies() {
        return copies;
    }

    public List<String> getCopyLabels() {
        return copyLabels;
    }

    public UUID getLogoFileId() {
        return logoFileId;
    }
}
