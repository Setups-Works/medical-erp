package com.setupsworks.meno.modules.party.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.meno.common.error.MenoException;
import com.setupsworks.meno.common.persistence.Uuids;
import com.setupsworks.meno.modules.audit.api.AuditAction;
import com.setupsworks.meno.modules.audit.api.AuditEntity;
import com.setupsworks.meno.modules.audit.api.AuditEvent;
import com.setupsworks.meno.modules.audit.api.AuditRecorder;
import com.setupsworks.meno.modules.party.repository.PartyGroupStore;
import com.setupsworks.meno.modules.party.repository.PartyGroupStore.Group;
import com.setupsworks.meno.security.PermissionChecker;
import com.setupsworks.meno.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Customer groups (PTY-12): a name with the default discount and credit terms of its customers. Never deleted, only
 * switched off. Money and percent are decimal strings. Audited; edits are optimistic (If-Match = version).
 */
@Service
public class CustomerGroupService {

    public static final String VIEW = "party.group.view";
    public static final String MANAGE = "party.group.manage";

    private static final Pattern PERCENT = Pattern.compile("^\\d{1,3}(\\.\\d{1,2})?$");
    private static final Pattern MONEY = Pattern.compile("^\\d{1,12}(\\.\\d{1,2})?$");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final PartyGroupStore store;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    CustomerGroupService(PartyGroupStore store, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    public record CustomerGroup(UUID id, String name, String discountPct, String maxDiscountPct, String creditLimit,
            Integer creditDays, boolean active, long customers, long version) {
    }

    public record CustomerGroups(List<CustomerGroup> groups) {
    }

    public record GroupInput(String name, String discountPct, String maxDiscountPct, String creditLimit,
            Integer creditDays, boolean active) {
    }

    @Transactional(readOnly = true)
    public CustomerGroups list() {
        permissions.require(VIEW);
        return new CustomerGroups(
                store.groups(TenantContext.requireTenantId()).stream().map(CustomerGroupService::view).toList());
    }

    @Transactional
    public CustomerGroup create(GroupInput in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Group group = checked(Uuids.v7(), in, 0);
        if (!store.insert(tenantId, group, TenantContext.userId().orElse(null), clock.instant())) {
            throw nameTaken();
        }
        Group saved = require(tenantId, group.id());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.CUSTOMER_GROUP, saved.id(),
                "Added customer group " + saved.name()).after(values(saved)));
        return view(saved);
    }

    @Transactional
    public CustomerGroup update(UUID id, GroupInput in, long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Group before = require(tenantId, id);
        Group next = checked(id, in, version);
        try {
            if (!store.update(tenantId, next, TenantContext.userId().orElse(null), clock.instant())) {
                throw conflict();
            }
        } catch (DataIntegrityViolationException e) {
            throw nameTaken();
        }
        Group saved = require(tenantId, id);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CUSTOMER_GROUP, id,
                "Changed customer group " + saved.name()).before(values(before)).after(values(saved)));
        return view(saved);
    }

    private Group require(UUID tenantId, UUID id) {
        return store.group(tenantId, id).orElseThrow(() -> new MenoException(HttpStatus.NOT_FOUND,
                "PARTY_GROUP_NOT_FOUND", "This customer group doesn't exist."));
    }

    private static Group checked(UUID id, GroupInput in, long version) {
        String name = in.name() == null ? "" : in.name().trim().replaceAll("\\s+", " ");
        if (name.isEmpty() || name.length() > 100 || CONTROL.matcher(name).find()) {
            throw bad("PARTY_GROUP_NAME_INVALID", "Enter a name of up to 100 characters.");
        }
        BigDecimal discount = decimal(in.discountPct(), PERCENT, "PARTY_GROUP_DISCOUNT_INVALID",
                "Enter a discount from 0 to 100, with up to 2 decimals.");
        if (discount != null && discount.compareTo(HUNDRED) > 0) {
            throw bad("PARTY_GROUP_DISCOUNT_INVALID", "Enter a discount from 0 to 100, with up to 2 decimals.");
        }
        BigDecimal maxDiscount = decimal(in.maxDiscountPct(), PERCENT, "PARTY_GROUP_MAX_DISCOUNT_INVALID",
                "Enter a maximum discount from 0 to 100, with up to 2 decimals.");
        if (maxDiscount != null && maxDiscount.compareTo(HUNDRED) > 0) {
            throw bad("PARTY_GROUP_MAX_DISCOUNT_INVALID",
                    "Enter a maximum discount from 0 to 100, with up to 2 decimals.");
        }
        BigDecimal limit = decimal(in.creditLimit(), MONEY, "PARTY_GROUP_LIMIT_INVALID",
                "Enter a credit limit in rupees, with up to 2 decimals.");
        if (in.creditDays() != null && (in.creditDays() < 0 || in.creditDays() > 365)) {
            throw bad("PARTY_GROUP_DAYS_INVALID", "Enter credit days from 0 to 365.");
        }
        return new Group(id, name, discount, maxDiscount, limit, in.creditDays(), in.active(), version, 0);
    }

    private static BigDecimal decimal(String raw, Pattern pattern, String code, String message) {
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty()) {
            return null;
        }
        if (!pattern.matcher(s).matches()) {
            throw bad(code, message);
        }
        return new BigDecimal(s);
    }

    private static String text(BigDecimal v) {
        return v == null ? null : v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static CustomerGroup view(Group g) {
        return new CustomerGroup(g.id(), g.name(), text(g.discountPct()), text(g.maxDiscountPct()),
                text(g.creditLimit()), g.creditDays(), g.active(), g.members(), g.version());
    }

    private static Map<String, Object> values(Group g) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", g.name());
        m.put("discountPct", text(g.discountPct()));
        m.put("maxDiscountPct", text(g.maxDiscountPct()));
        m.put("creditLimit", text(g.creditLimit()));
        m.put("creditDays", g.creditDays());
        m.put("active", g.active());
        return m;
    }

    private static MenoException nameTaken() {
        return new MenoException(HttpStatus.CONFLICT, "PARTY_GROUP_NAME_TAKEN",
                "You already have a group with this name.");
    }

    static MenoException conflict() {
        return new MenoException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                "Someone else changed this just now. Reload to see the latest and try again.");
    }

    static MenoException bad(String code, String message) {
        return new MenoException(HttpStatus.BAD_REQUEST, code, message);
    }
}
