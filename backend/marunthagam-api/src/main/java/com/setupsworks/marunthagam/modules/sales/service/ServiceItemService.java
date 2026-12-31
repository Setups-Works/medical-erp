package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.sales.domain.ServiceItem;
import com.setupsworks.marunthagam.modules.sales.dto.request.ServiceItemRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.ServiceItemListResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.ServiceItemResponse;
import com.setupsworks.marunthagam.modules.sales.mapper.SalesText;
import com.setupsworks.marunthagam.modules.sales.mapper.ServiceItemMapper;
import com.setupsworks.marunthagam.modules.sales.repository.ServiceItemRepository;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The services a shop bills (POS-26). The SAC code and GST rate are the owner's entries: whether a service is exempt
 * depends on the shop (RESEARCHED_ANSWERS R-34), so nothing is suggested. A service is switched off, never deleted.
 */
@Service
public class ServiceItemService {

    public static final String MANAGE = "sales.service.manage";

    private final ServiceItemRepository items;
    private final ServiceItemMapper mapper;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    ServiceItemService(ServiceItemRepository items, ServiceItemMapper mapper, PermissionChecker permissions,
            AuditRecorder audit, Clock clock) {
        this.items = items;
        this.mapper = mapper;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /** Whoever bills sees the ones in use; the whole list is for whoever keeps it. */
    @Transactional(readOnly = true)
    public ServiceItemListResponse list(boolean activeOnly) {
        permissions.require(activeOnly ? PosBillService.CREATE : MANAGE);
        return new ServiceItemListResponse(items.findByName(TenantContext.requireTenantId(), activeOnly).stream()
                .map(mapper::toResponse).toList());
    }

    @Transactional
    public ServiceItemResponse create(ServiceItemRequest in) {
        ServiceItem item = new ServiceItem(TenantContext.requireTenantId(), details(in),
                TenantContext.userId().orElse(null), clock.instant());
        save(item);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SERVICE_ITEM, item.getId(),
                "Added service " + item.getName()).after(snapshot(item)));
        return mapper.toResponse(item);
    }

    @Transactional
    public ServiceItemResponse update(UUID id, ServiceItemRequest in, long version) {
        ServiceItem item = items.findForUpdate(TenantContext.requireTenantId(), id)
                .orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_SERVICE_NOT_FOUND",
                        "This service doesn't exist."));
        if (item.getVersion() != version) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        Map<String, Object> before = snapshot(item);
        item.change(details(in), TenantContext.userId().orElse(null), clock.instant());
        save(item);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SERVICE_ITEM, id, "Changed service " + item.getName())
                .before(before).after(snapshot(item)));
        return mapper.toResponse(item);
    }

    private void save(ServiceItem item) {
        try {
            if (item.isNew()) {
                items.save(item);
            }
            items.flush();
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains("ux_service_item_name")) {
                throw nameTaken();
            }
            throw e;
        }
    }

    private static ServiceItem.Details details(ServiceItemRequest in) {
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
        return new ServiceItem.Details(name, sac, rate, gst, in.gstExempt(), in.active());
    }

    private static BigDecimal number(String text, String field, String message) {
        if (text == null || !text.strip().matches("[0-9]{1,8}([.][0-9]{1,2})?")) {
            throw bad(field, message);
        }
        return new BigDecimal(text.strip());
    }

    private static MarunthagamException bad(String field, String message) {
        return new MarunthagamException(ErrorKind.INVALID, "SALES_SERVICE_INVALID", message).setProperty("field", field);
    }

    private static MarunthagamException nameTaken() {
        return new MarunthagamException(ErrorKind.CONFLICT, "SALES_SERVICE_NAME_TAKEN",
                "You already have a service with this name.").setProperty("field", "name");
    }

    private static Map<String, Object> snapshot(ServiceItem v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", v.getName());
        m.put("sacCode", v.getSacCode());
        m.put("rate", SalesText.amount(v.getRate()));
        m.put("gstRate", SalesText.plain(v.getGstRate()));
        m.put("gstExempt", v.isGstExempt());
        m.put("active", v.isActive());
        return m;
    }
}
