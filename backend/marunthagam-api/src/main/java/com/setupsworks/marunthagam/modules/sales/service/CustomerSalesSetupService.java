package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.modules.party.api.MergedParty;
import com.setupsworks.marunthagam.modules.sales.domain.CustomerSalesSetup;
import com.setupsworks.marunthagam.modules.sales.domain.MasterKind;
import com.setupsworks.marunthagam.modules.sales.dto.request.SalesSetupRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.RateLevelResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesChoiceResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesSetupResponse;
import com.setupsworks.marunthagam.modules.sales.mapper.DocumentMasterMapper;
import com.setupsworks.marunthagam.modules.sales.repository.CustomerSalesSetupRepository;
import com.setupsworks.marunthagam.modules.sales.repository.DocumentMasterRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A wholesale customer's price level, delivery route and salesman (PTY-03). Seeing it needs the customer view
 * permission, changing it the create permission; audited.
 */
@Service
public class CustomerSalesSetupService {

    private static final String LEVELS = "rate_level";

    private final CustomerSalesSetupRepository setups;
    private final DocumentMasterRepository masters;
    private final DocumentMasterMapper mapper;
    private final LookupLists lookups;
    private final CustomerLookup customers;
    private final AuditRecorder audit;
    private final Clock clock;

    CustomerSalesSetupService(CustomerSalesSetupRepository setups, DocumentMasterRepository masters,
            DocumentMasterMapper mapper, LookupLists lookups, CustomerLookup customers, AuditRecorder audit, Clock clock) {
        this.setups = setups;
        this.masters = masters;
        this.mapper = mapper;
        this.lookups = lookups;
        this.customers = customers;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public SalesSetupResponse get(UUID customerId) {
        UUID tenantId = TenantContext.requireTenantId();
        customer(tenantId, customerId);
        return view(tenantId, setups.findByTenantIdAndId(tenantId, customerId).orElse(null));
    }

    /** {@code version}: null while nothing is set. */
    @Transactional
    public SalesSetupResponse save(UUID customerId, SalesSetupRequest r, Long version) {
        UUID tenantId = TenantContext.requireTenantId();
        CustomerLookup.CustomerRef customer = customer(tenantId, customerId);
        if (customer.merged()) {
            throw MergedParty.refusal();
        }
        CustomerSalesSetup current = setups.findForUpdate(tenantId, customerId).orElse(null);
        if (!Objects.equals(current == null ? null : current.getVersion(), version)) {
            throw conflict();
        }
        String level = r.rateLevel() == null || r.rateLevel().isBlank() ? null : r.rateLevel();
        if (level != null && !lookups.contains(LEVELS, level)) {
            throw bad("SALES_RATE_LEVEL_INVALID", "Choose a price level from the list.");
        }
        pick(tenantId, MasterKind.ROUTES, r.routeId(), current == null ? null : current.getRouteId(),
                "SALES_ROUTE_INVALID", "Choose an active route.");
        pick(tenantId, MasterKind.SALESMEN, r.salesmanId(), current == null ? null : current.getSalesmanId(),
                "SALES_SALESMAN_INVALID", "Choose an active salesman.");
        pick(tenantId, MasterKind.AGENTS, r.agentId(), current == null ? null : current.getAgentId(),
                "SALES_AGENT_INVALID", "Choose an active agent.");
        var next = new CustomerSalesSetup.Details(level, r.routeId(), r.salesmanId(), r.agentId(),
                percent(r.salesmanCommissionPercent(), r.salesmanId(), "salesman"),
                percent(r.agentCommissionPercent(), r.agentId(), "agent"));
        Map<String, Object> before = values(current);
        UUID by = TenantContext.userId().orElse(null);
        CustomerSalesSetup saved = current;
        if (saved == null) {
            saved = new CustomerSalesSetup(tenantId, customerId, next, by, clock.instant());
            try {
                setups.saveAndFlush(saved);
            } catch (DataIntegrityViolationException e) {
                if (String.valueOf(e.getMostSpecificCause().getMessage()).contains("customer_sales_setup_pkey")) {
                    throw conflict(); // someone else set it at the same moment
                }
                throw e;
            }
        } else {
            saved.change(next, by, clock.instant());
            setups.flush();
        }
        audit.record(AuditEvent.of(current == null ? AuditAction.CREATE : AuditAction.UPDATE,
                AuditEntity.CUSTOMER_SALES_SETUP, customerId, "Set route and salesman of " + customer.name())
                .before(before).after(values(saved)));
        return view(tenantId, saved);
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
                .orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_CUSTOMER_NOT_FOUND",
                        "This wholesale customer doesn't exist."));
    }

    private void pick(UUID tenantId, MasterKind kind, UUID wanted, UUID kept, String code, String message) {
        if (wanted != null && !wanted.equals(kept)
                && masters.all(kind, tenantId).stream().noneMatch(m -> m.isActive() && m.getId().equals(wanted))) {
            throw bad(code, message);
        }
    }

    /** Inactive ones only when they are already set. */
    private List<SalesChoiceResponse> choices(UUID tenantId, MasterKind kind, UUID set) {
        return masters.all(kind, tenantId).stream().filter(m -> m.isActive() || m.getId().equals(set))
                .map(mapper::toChoice).toList();
    }

    private SalesSetupResponse view(UUID tenantId, CustomerSalesSetup s) {
        UUID route = s == null ? null : s.getRouteId();
        UUID salesman = s == null ? null : s.getSalesmanId();
        UUID agent = s == null ? null : s.getAgentId();
        return new SalesSetupResponse(s == null ? null : s.getRateLevel(), route, salesman,
                s == null ? null : s.getVersion(),
                lookups.options(LEVELS).stream().map(l -> new RateLevelResponse(l.code(), l.label())).toList(),
                choices(tenantId, MasterKind.ROUTES, route), choices(tenantId, MasterKind.SALESMEN, salesman), agent,
                text(s == null ? null : s.getSalesmanCommissionPercent()),
                text(s == null ? null : s.getAgentCommissionPercent()), choices(tenantId, MasterKind.AGENTS, agent));
    }

    private static Map<String, Object> values(CustomerSalesSetup s) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (s != null) {
            m.put("rateLevel", s.getRateLevel());
            m.put("routeId", s.getRouteId());
            m.put("salesmanId", s.getSalesmanId());
            m.put("agentId", s.getAgentId());
            m.put("salesmanCommissionPercent", text(s.getSalesmanCommissionPercent()));
            m.put("agentCommissionPercent", text(s.getAgentCommissionPercent()));
        }
        return m;
    }

    private static String text(BigDecimal v) {
        return v == null ? null : v.toPlainString();
    }

    private static MarunthagamException conflict() {
        return new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                "Someone else changed this just now. Reload to see the latest and try again.");
    }

    private static MarunthagamException bad(String code, String message) {
        return new MarunthagamException(ErrorKind.INVALID, code, message);
    }
}
