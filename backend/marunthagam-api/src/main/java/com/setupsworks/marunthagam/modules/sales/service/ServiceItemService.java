package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.sales.repository.ServiceItemStore;
import com.setupsworks.marunthagam.modules.sales.repository.ServiceItemStore.Row;
import com.setupsworks.marunthagam.modules.sales.repository.ServiceItemStore.Values;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The services a shop bills (POS-26). The SAC code and GST rate are the owner's entries: whether a service is exempt
 * depends on the shop (RESEARCHED_ANSWERS R-34), so nothing is suggested. A service is switched off, never deleted.
 */
@Service
public class ServiceItemService {

    public static final String MANAGE = "sales.service.manage";

    private final ServiceItemStore store;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    ServiceItemService(ServiceItemStore store, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /** Amounts and rates as text. */
    public record ServiceItemView(UUID id, String name, String sacCode, String rate, String gstRate, boolean gstExempt,
            boolean active, long version) {
    }

    public record ServiceItemList(List<ServiceItemView> items) {
    }

    public record ServiceItemInput(String name, String sacCode, String rate, String gstRate, boolean gstExempt,
            boolean active) {
    }

    @Transactional(readOnly = true)
    public ServiceItemList list(boolean activeOnly) {
        permissions.require(activeOnly ? PosBillService.CREATE : MANAGE);
        return new ServiceItemList(store.all(TenantContext.requireTenantId(), activeOnly).stream()
                .map(ServiceItemService::view).toList());
    }

    @Transactional
    public ServiceItemView create(ServiceItemInput in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Values v = values(in);
        UUID id = Uuids.v7();
        try {
            store.insert(tenantId, id, v, TenantContext.userId().orElse(null), clock.instant());
        } catch (DuplicateKeyException e) {
            throw nameTaken();
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SERVICE_ITEM, id, "Added service " + v.name())
                .after(snapshot(v)));
        return view(new Row(id, v, 0));
    }

    @Transactional
    public ServiceItemView update(UUID id, ServiceItemInput in, long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Row now = store.lock(tenantId, id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "SALES_SERVICE_NOT_FOUND", "This service doesn't exist."));
        if (now.version() != version) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        Values v = values(in);
        try {
            store.update(tenantId, id, v, TenantContext.userId().orElse(null), clock.instant());
        } catch (DuplicateKeyException e) {
            throw nameTaken();
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SERVICE_ITEM, id, "Changed service " + v.name())
                .before(snapshot(now.values())).after(snapshot(v)));
        return view(new Row(id, v, version + 1));
    }

    private static Values values(ServiceItemInput in) {
        String name = in.name() == null ? "" : in.name().strip();
        if (name.isEmpty() || name.length() > 100 || name.chars().anyMatch(Character::isISOControl)) {
            throw bad("name", "Enter a name of up to 100 characters.");
        }
        String sac = in.sacCode() == null ? "" : in.sacCode().strip();
        if (!sac.matches("99[0-9]{4}")) {
            throw bad("sacCode", "Enter the 6-digit SAC code; it starts with 99.");
        }
        BigDecimal rate = number(in.rate(), "rate", "Enter a price above 0, with up to 2 decimals.");
        if (rate.signum() <= 0 || rate.precision() - rate.scale() > 7) {
            throw bad("rate", "Enter a price above 0, with up to 2 decimals.");
        }
        BigDecimal gst = in.gstExempt() ? BigDecimal.ZERO
                : number(in.gstRate(), "gstRate", "Enter the GST rate from 0 to 100.");
        if (gst.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw bad("gstRate", "Enter the GST rate from 0 to 100.");
        }
        return new Values(name, sac, rate, gst, in.gstExempt(), in.active());
    }

    private static BigDecimal number(String text, String field, String message) {
        if (text == null || !text.strip().matches("[0-9]{1,8}([.][0-9]{1,2})?")) {
            throw bad(field, message);
        }
        return new BigDecimal(text.strip());
    }

    private static MarunthagamException bad(String field, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_SERVICE_INVALID", message).setProperty("field", field);
    }

    private static MarunthagamException nameTaken() {
        return new MarunthagamException(HttpStatus.CONFLICT, "SALES_SERVICE_NAME_TAKEN",
                "You already have a service with this name.").setProperty("field", "name");
    }

    private static ServiceItemView view(Row r) {
        Values v = r.values();
        return new ServiceItemView(r.id(), v.name(), v.sacCode(), PosBillService.amount(v.rate()),
                PosBillService.plain(v.gstRate()), v.gstExempt(), v.active(), r.version());
    }

    private static Map<String, Object> snapshot(Values v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", v.name());
        m.put("sacCode", v.sacCode());
        m.put("rate", PosBillService.amount(v.rate()));
        m.put("gstRate", PosBillService.plain(v.gstRate()));
        m.put("gstExempt", v.gstExempt());
        m.put("active", v.active());
        return m;
    }
}
