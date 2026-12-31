package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** What the counter bills without stock (POS-26): a check, an injection, a delivery. Switched off, never deleted. */
@Entity
@Table(name = "service_item")
public class ServiceItem extends TenantScopedEntity {

    /** Checked by the service. */
    public record Details(String name, String sacCode, BigDecimal rate, BigDecimal gstRate, boolean gstExempt,
            boolean active) {
    }

    @Column(nullable = false)
    private String name;

    @Column(name = "sac_code", nullable = false)
    private String sacCode;

    @Column(nullable = false)
    private BigDecimal rate;

    @Column(name = "gst_rate", nullable = false)
    private BigDecimal gstRate;

    @Column(name = "gst_exempt", nullable = false)
    private boolean gstExempt;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    protected ServiceItem() {
    }

    public ServiceItem(UUID tenantId, Details d, UUID by, Instant now) {
        super(tenantId, by, now);
        put(d);
    }

    public void change(Details d, UUID by, Instant now) {
        touched(by, now);
        put(d);
    }

    private void put(Details d) {
        this.name = d.name();
        this.sacCode = d.sacCode();
        this.rate = d.rate();
        this.gstRate = d.gstRate();
        this.gstExempt = d.gstExempt();
        this.active = d.active();
    }

    public String getName() {
        return name;
    }

    public String getSacCode() {
        return sacCode;
    }

    public BigDecimal getRate() {
        return rate;
    }

    public BigDecimal getGstRate() {
        return gstRate;
    }

    public boolean isGstExempt() {
        return gstExempt;
    }

    public boolean isActive() {
        return active;
    }
}
