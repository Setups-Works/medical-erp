package com.setupsworks.marunthagam.modules.purchase.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** The current price list of a distributor who is not on Marunthagam: one per supplier, a new one replaces it (PUR-18). */
@Entity
@Table(name = "supplier_offer_list")
public class SupplierOfferList extends TenantScopedEntity {

    @Column(name = "party_id", nullable = false)
    private UUID supplierId;

    @Column(name = "as_of", nullable = false)
    private LocalDate asOf;

    @Column(name = "valid_to", nullable = false)
    private LocalDate validTo;

    @Column(name = "file_name")
    private String fileName;

    /** Which file column was which field, for the next file. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private Map<String, String> columns;

    protected SupplierOfferList() {
    }

    public SupplierOfferList(UUID tenantId, UUID supplierId, UUID by, Instant now) {
        super(tenantId, by, now);
        this.supplierId = supplierId;
    }

    public void load(LocalDate from, LocalDate until, String file, Map<String, String> fileColumns, UUID by, Instant now) {
        this.asOf = from;
        this.validTo = until;
        this.fileName = file;
        this.columns = fileColumns == null ? Map.of() : fileColumns;
        touched(by, now);
    }

    public UUID getSupplierId() {
        return supplierId;
    }

    public LocalDate getAsOf() {
        return asOf;
    }

    public LocalDate getValidTo() {
        return validTo;
    }

    public String getFileName() {
        return fileName;
    }

    public Map<String, String> getColumns() {
        return columns;
    }
}
