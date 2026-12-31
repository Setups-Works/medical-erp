package com.setupsworks.marunthagam.modules.pricing.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * How a {@link PriceList} works out a rate it doesn't name (PRC-03): MRP less a percent, or cost plus a percent, for all
 * medicines, one manufacturer's or one medicine. The list and the scope are fixed. Never deleted, only switched off.
 */
@Entity
@Table(name = "price_rule")
public class PriceRule extends TenantScopedEntity {

    @Column(name = "price_list_id", nullable = false, updatable = false)
    private UUID priceListId;

    @Column(name = "scope_type", nullable = false, updatable = false)
    private String scopeType;

    /** The medicine or the manufacturer; null for all medicines. */
    @Column(name = "scope_id", updatable = false)
    private UUID scopeId;

    @Column(nullable = false)
    private String kind;

    @Column(nullable = false, precision = 7, scale = 4)
    private BigDecimal pct;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    protected PriceRule() {
    }

    public PriceRule(UUID tenantId, UUID priceListId, String scopeType, UUID scopeId, String kind, BigDecimal pct, UUID by,
            Instant now) {
        super(tenantId, by, now);
        this.priceListId = priceListId;
        this.scopeType = scopeType;
        this.scopeId = scopeId;
        this.kind = kind;
        this.pct = pct;
        this.active = true;
    }

    /** It always raises the version. */
    public void change(String kind, BigDecimal pct, boolean active, UUID by, Instant now) {
        this.kind = kind;
        this.pct = pct;
        this.active = active;
        touched(by, now);
    }

    public boolean covers(UUID itemId, UUID manufacturerId) {
        return switch (scopeType) {
            case "ALL" -> true;
            case "ITEM" -> scopeId.equals(itemId);
            case "MANUFACTURER" -> scopeId.equals(manufacturerId);
            default -> false;
        };
    }

    /** "MRP less 20%" or "Cost plus 12% for Dolo 650", for the screen and the audit trail. */
    public String describe(String scopeName) {
        return (PriceRuleMaths.MRP_LESS_PCT.equals(kind) ? "MRP less " : "Cost plus ")
                + pct.stripTrailingZeros().toPlainString() + "%" + (scopeName == null ? "" : " for " + scopeName);
    }

    public UUID getPriceListId() {
        return priceListId;
    }

    public String getScopeType() {
        return scopeType;
    }

    public UUID getScopeId() {
        return scopeId;
    }

    public String getKind() {
        return kind;
    }

    public BigDecimal getPct() {
        return pct;
    }

    public boolean isActive() {
        return active;
    }
}
