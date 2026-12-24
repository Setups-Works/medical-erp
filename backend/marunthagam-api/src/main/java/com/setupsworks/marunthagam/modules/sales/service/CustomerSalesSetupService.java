package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.api.MergedParty;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.modules.sales.repository.CustomerSalesSetupStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A wholesale customer's price level, delivery route and salesman (PTY-03). Seeing it needs the customer view
 * permission, changing it the create permission; audited.
 */
@Service
public class CustomerSalesSetupService {

    static final String VIEW = "party.customer.view";
    static final String EDIT = "party.customer.create";

    private final CustomerSalesSetupStore store;
    private final CustomerLookup customers;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    CustomerSalesSetupService(CustomerSalesSetupStore store, CustomerLookup customers, PermissionChecker permissions,
            AuditRecorder audit, Clock clock) {
        this.store = store;
        this.customers = customers;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /** What is set, and what can be picked (inactive routes and salesmen only when already set). */
    public record SalesSetup(String rateLevel, UUID routeId, UUID salesmanId, Long version,
            List<CustomerSalesSetupStore.Level> rateLevels, List<CustomerSalesSetupStore.Choice> routes,
            List<CustomerSalesSetupStore.Choice> salesmen, UUID agentId, String salesmanCommissionPercent,
            String agentCommissionPercent, List<CustomerSalesSetupStore.Choice> agents) {
    }

    @Transactional(readOnly = true)
    public SalesSetup get(UUID customerId) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        customer(tenantId, customerId);
        return view(tenantId, store.find(tenantId, customerId).orElse(null));
    }

    @Transactional
    public SalesSetup save(UUID customerId, String rateLevel, UUID routeId, UUID salesmanId, Long version, UUID agentId,
            BigDecimal salesmanPercent, BigDecimal agentPercent) {
        permissions.require(EDIT);
        UUID tenantId = TenantContext.requireTenantId();
        CustomerLookup.CustomerRef customer = customer(tenantId, customerId);
        if (customer.merged()) {
            throw MergedParty.refusal();
        }
        CustomerSalesSetupStore.Row current = store.find(tenantId, customerId).orElse(null);
        if (!Objects.equals(current == null ? null : current.version(), version)) {
            throw conflict();
        }
        String level = rateLevel == null || rateLevel.isBlank() ? null : rateLevel;
        if (level != null && store.levels().stream().noneMatch(l -> l.code().equals(level))) {
            throw bad("SALES_RATE_LEVEL_INVALID", "Choose a price level from the list.");
        }
        pick(store.routes(tenantId), routeId, current == null ? null : current.routeId(), "SALES_ROUTE_INVALID",
                "Choose an active route.");
        pick(store.salesmen(tenantId), salesmanId, current == null ? null : current.salesmanId(),
                "SALES_SALESMAN_INVALID", "Choose an active salesman.");
        pick(store.agents(tenantId), agentId, current == null ? null : current.agentId(), "SALES_AGENT_INVALID",
                "Choose an active agent.");
        var next = new CustomerSalesSetupStore.Row(level, routeId, salesmanId, 0, agentId,
                percent(salesmanPercent, salesmanId, "salesman"), percent(agentPercent, agentId, "agent"));
        if (!store.save(tenantId, customerId, next, version, TenantContext.userId().orElse(null), clock.instant())) {
            throw conflict();
        }
        audit.record(AuditEvent.of(current == null ? AuditAction.CREATE : AuditAction.UPDATE,
                AuditEntity.CUSTOMER_SALES_SETUP, customerId, "Set route and salesman of " + customer.name())
                .before(values(current)).after(values(next)));
        return view(tenantId, store.find(tenantId, customerId).orElseThrow());
    }

    /** A customer's own commission %: 0 to 100 with up to 2 decimals, only with the person it belongs to. */
    private static BigDecimal percent(BigDecimal value, UUID person, String who) {
        if (value == null) {
            return null;
        }
        if (person == null) {
            throw bad("SALES_COMMISSION_INVALID", "Choose the " + who + " before giving a commission percent.");
        }
        if (value.signum() < 0 || value.compareTo(BigDecimal.valueOf(100)) > 0 || value.stripTrailingZeros().scale() > 2) {
            throw bad("SALES_COMMISSION_INVALID", "Enter a percent from 0 to 100, with up to 2 decimals.");
        }
        return value.setScale(2);
    }

    private CustomerLookup.CustomerRef customer(UUID tenantId, UUID id) {
        return customers.find(tenantId, id).filter(c -> !customers.isRetail(tenantId, id))
                .orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_CUSTOMER_NOT_FOUND",
                        "This wholesale customer doesn't exist."));
    }

    private static void pick(List<CustomerSalesSetupStore.Choice> choices, UUID wanted, UUID kept, String code,
            String message) {
        if (wanted != null && !wanted.equals(kept)
                && choices.stream().noneMatch(c -> c.active() && c.id().equals(wanted))) {
            throw bad(code, message);
        }
    }

    private SalesSetup view(UUID tenantId, CustomerSalesSetupStore.Row row) {
        UUID route = row == null ? null : row.routeId();
        UUID salesman = row == null ? null : row.salesmanId();
        UUID agent = row == null ? null : row.agentId();
        return new SalesSetup(row == null ? null : row.rateLevel(), route, salesman, row == null ? null : row.version(),
                store.levels(), store.routes(tenantId).stream().filter(c -> c.active() || c.id().equals(route)).toList(),
                store.salesmen(tenantId).stream().filter(c -> c.active() || c.id().equals(salesman)).toList(), agent,
                text(row == null ? null : row.salesmanPercent()), text(row == null ? null : row.agentPercent()),
                store.agents(tenantId).stream().filter(c -> c.active() || c.id().equals(agent)).toList());
    }

    private static Map<String, Object> values(CustomerSalesSetupStore.Row row) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (row != null) {
            m.put("rateLevel", row.rateLevel());
            m.put("routeId", row.routeId());
            m.put("salesmanId", row.salesmanId());
            m.put("agentId", row.agentId());
            m.put("salesmanCommissionPercent", text(row.salesmanPercent()));
            m.put("agentCommissionPercent", text(row.agentPercent()));
        }
        return m;
    }

    private static String text(BigDecimal v) {
        return v == null ? null : v.toPlainString();
    }

    private static MarunthagamException conflict() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                "Someone else changed this just now. Reload to see the latest and try again.");
    }

    private static MarunthagamException bad(String code, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message);
    }
}
