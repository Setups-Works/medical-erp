package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import org.springframework.data.domain.Persistable;

/** How a posted invoice's goods travelled (WHS-16): the buyer's order, the L.R., the transporter and the load. */
@Entity
@Table(name = "sales_invoice_dispatch")
public class InvoiceDispatch implements Persistable<UUID> {

    /** Every part may be null. */
    @Embeddable
    public record Details(
            @Column(name = "order_no") String orderNo, @Column(name = "order_date") LocalDate orderDate, @Column(name = "lr_no") String lrNo,
            @Column(name = "lr_date") LocalDate lrDate, @Column(name = "transporter_id") UUID transporterId,
            @Column(name = "transporter_name") String transporterName, @Column(name = "vehicle_no") String vehicleNo, Integer cases,
            @Column(name = "weight_kg") BigDecimal weightKg) {
    }

    @Id
    @Column(name = "invoice_id")
    private UUID invoiceId;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Embedded
    private Details details;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "updated_by")
    private UUID updatedBy;

    @Version
    @Column(nullable = false)
    private Long version;

    protected InvoiceDispatch() {
    }

    public InvoiceDispatch(SalesInvoice invoice) {
        this.invoiceId = invoice.getId();
        this.tenantId = invoice.getTenantId();
    }

    public void change(Details to, UUID by, Instant now) {
        details = to;
        updatedAt = now;
        updatedBy = by;
    }

    @Override
    public UUID getId() {
        return invoiceId;
    }

    @Override
    public boolean isNew() {
        return version == null;
    }

    /** Null when nothing was filled in. */
    public Details getDetails() {
        return details;
    }

    public long getVersion() {
        return version == null ? 0 : version;
    }
}
