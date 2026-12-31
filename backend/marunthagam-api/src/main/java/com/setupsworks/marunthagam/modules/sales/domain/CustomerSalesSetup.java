package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A wholesale customer's price level, route, salesman and agent (PTY-03): one row per customer, whose id is its key. */
@Entity
@Table(name = "customer_sales_setup")
@AttributeOverride(name = "id", column = @Column(name = "party_id"))
public class CustomerSalesSetup extends TenantScopedEntity {

    /** Checked by the service. A commission is only there with the person who gets it. */
    public record Details(String rateLevel, UUID routeId, UUID salesmanId, UUID agentId,
            BigDecimal salesmanCommissionPercent, BigDecimal agentCommissionPercent) {
    }

    @Column(name = "rate_level")
    private String rateLevel;

    @Column(name = "route_id")
    private UUID routeId;

    @Column(name = "salesman_id")
    private UUID salesmanId;

    @Column(name = "agent_id")
    private UUID agentId;

    @Column(name = "salesman_commission_percent")
    private BigDecimal salesmanCommissionPercent;

    @Column(name = "agent_commission_percent")
    private BigDecimal agentCommissionPercent;

    protected CustomerSalesSetup() {
    }

    public CustomerSalesSetup(UUID tenantId, UUID customerId, Details d, UUID by, Instant now) {
        super(customerId, tenantId, by, now);
        put(d);
    }

    public void change(Details d, UUID by, Instant now) {
        touched(by, now);
        put(d);
    }

    private void put(Details d) {
        this.rateLevel = d.rateLevel();
        this.routeId = d.routeId();
        this.salesmanId = d.salesmanId();
        this.agentId = d.agentId();
        this.salesmanCommissionPercent = d.salesmanCommissionPercent();
        this.agentCommissionPercent = d.agentCommissionPercent();
    }

    public String getRateLevel() {
        return rateLevel;
    }

    public UUID getRouteId() {
        return routeId;
    }

    public UUID getSalesmanId() {
        return salesmanId;
    }

    public UUID getAgentId() {
        return agentId;
    }

    public BigDecimal getSalesmanCommissionPercent() {
        return salesmanCommissionPercent;
    }

    public BigDecimal getAgentCommissionPercent() {
        return agentCommissionPercent;
    }
}
