package com.setupsworks.marunthagam.modules.taxation.domain;

import java.io.Serializable;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

/** What the business said about one supplier invoice of a month (GST-14). Written by the repository. */
@Entity
@IdClass(ImsAction.Key.class)
@Table(name = "gst_ims_action")
public class ImsAction {

    public record Key(UUID tenantId, UUID companyId, String period, String supplierGstin, String invoiceKey) implements Serializable {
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
    @Column(name = "supplier_gstin")
    private String supplierGstin;

    @Id
    @Column(name = "invoice_key")
    private String invoiceKey;

    private String action;

    private String remarks;

    protected ImsAction() {
    }

    public String getSupplierGstin() {
        return supplierGstin;
    }

    public String getInvoiceKey() {
        return invoiceKey;
    }

    public String getAction() {
        return action;
    }

    public String getRemarks() {
        return remarks;
    }
}
