package com.setupsworks.marunthagam.modules.catalog.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** How medicines are stored (CAT-06): an optional range in °C and the cold-chain flag. Only ever made inactive. */
@Entity
@Table(name = "storage_condition")
public class StorageCondition extends TenantScopedEntity {

    @Column(nullable = false)
    private String name;

    @Column(name = "min_temp_c", precision = 4, scale = 1)
    private BigDecimal minTempC;

    @Column(name = "max_temp_c", precision = 4, scale = 1)
    private BigDecimal maxTempC;

    @Column(name = "cold_chain", nullable = false)
    private boolean coldChain;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    protected StorageCondition() {
    }

    public StorageCondition(UUID tenantId, String name, BigDecimal minTempC, BigDecimal maxTempC, boolean coldChain,
            boolean active, UUID by, Instant now) {
        super(tenantId, by, now);
        set(name, minTempC, maxTempC, coldChain, active);
    }

    /** The whole set of values. Call it only when something differs: it always raises the version. */
    public void change(String name, BigDecimal minTempC, BigDecimal maxTempC, boolean coldChain, boolean active,
            UUID by, Instant now) {
        set(name, minTempC, maxTempC, coldChain, active);
        touched(by, now);
    }

    private void set(String name, BigDecimal minTempC, BigDecimal maxTempC, boolean coldChain, boolean active) {
        this.name = name;
        this.minTempC = oneDecimal(minTempC);
        this.maxTempC = oneDecimal(maxTempC);
        this.coldChain = coldChain;
        this.active = active;
    }

    /** As the column keeps it, so the answer to a save reads 2.0 like the next read. More decimals are refused. */
    private static BigDecimal oneDecimal(BigDecimal temperature) {
        return temperature == null ? null : temperature.setScale(1);
    }

    public String getName() {
        return name;
    }

    public BigDecimal getMinTempC() {
        return minTempC;
    }

    public BigDecimal getMaxTempC() {
        return maxTempC;
    }

    public boolean isColdChain() {
        return coldChain;
    }

    public boolean isActive() {
        return active;
    }
}
