package com.setupsworks.marunthagam.modules.party.service;

import java.util.Optional;
import com.setupsworks.marunthagam.modules.party.repository.PartyGroupStore.GroupType;
import com.setupsworks.marunthagam.modules.party.api.PriceLists.PriceListRef;
import com.setupsworks.marunthagam.modules.party.api.PriceLists;
import com.setupsworks.marunthagam.modules.party.api.CustomerPriceList;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.repository.PartyGroupStore;
import com.setupsworks.marunthagam.modules.party.repository.PartyGroupStore.Group;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Customer groups (PTY-12): a name with the default discount and credit terms of its customers. Never deleted, only
 * switched off. Money and percent are decimal strings. Audited; edits are optimistic (If-Match = version).
 */
@Service
public class CustomerGroupService implements CustomerPriceList {

    public static final String VIEW = "party.group.view";
    public static final String MANAGE = "party.group.manage";

    private static final Pattern PERCENT = Pattern.compile("^\\d{1,3}(\\.\\d{1,2})?$");
    private static final Pattern MONEY = Pattern.compile("^\\d{1,12}(\\.\\d{1,2})?$");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final PartyGroupStore store;
    private final PermissionChecker permissions;
    private final PriceLists priceLists;
    private final AuditRecorder audit;
    private final Clock clock;

    CustomerGroupService(PartyGroupStore store, PriceLists priceLists, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.priceLists = priceLists;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    public record CustomerGroup(UUID id, String name, String discountPct, String maxDiscountPct, String creditLimit,
            Integer creditDays, boolean active, long customers, long version, String groupType, UUID priceListId,
            String priceListName) {
    }

    public record CustomerGroups(List<CustomerGroup> groups) {
    }

    public record GroupInput(String name, String discountPct, String maxDiscountPct, String creditLimit,
            Integer creditDays, boolean active, String groupType, UUID priceListId) {
    }

    public record GroupOptions(List<GroupType> types, List<PriceListRef> priceLists) {
    }

    @Transactional(readOnly = true)
    public CustomerGroups list() {
        permissions.require(VIEW);
        return new CustomerGroups(
                store.groups(TenantContext.requireTenantId()).stream().map(this::view).toList());
    }

    /** The group types and the active price lists to choose from. */
    @Transactional(readOnly = true)
    public GroupOptions options() {
        permissions.require(VIEW);
        return new GroupOptions(store.types(),
                priceLists.all(TenantContext.requireTenantId()).stream().filter(PriceListRef::active).toList());
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UUID> priceListOf(UUID tenantId, UUID partyId) {
        return store.priceListOf(tenantId, partyId);
    }

    @Transactional
    public CustomerGroup create(GroupInput in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Group group = checked(Uuids.v7(), in, 0);
        checkChoices(tenantId, group, null);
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
        checkChoices(tenantId, next, before);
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

    /** A type and a price list must be ones on offer; a list already on the group may stay after it is switched off. */
    private void checkChoices(UUID tenantId, Group next, Group before) {
        if (next.groupType() != null && store.types().stream().noneMatch(t -> t.code().equals(next.groupType()))) {
            throw bad("PARTY_GROUP_TYPE_INVALID", "Choose a group type from the list.");
        }
        UUID list = next.priceListId();
        if (list != null && !(before != null && list.equals(before.priceListId()))
                && priceLists.all(tenantId).stream().noneMatch(l -> l.id().equals(list) && l.active())) {
            throw bad("PARTY_GROUP_PRICE_LIST_INVALID", "Choose an active price list.");
        }
    }

    private Group require(UUID tenantId, UUID id) {
        return store.group(tenantId, id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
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
        return new Group(id, name, discount, maxDiscount, limit, in.creditDays(), in.active(), version, 0,
                in.groupType() == null || in.groupType().isBlank() ? null : in.groupType(), in.priceListId());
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

    private CustomerGroup view(Group g) {
        String list = g.priceListId() == null ? null
                : priceLists.all(TenantContext.requireTenantId()).stream().filter(l -> l.id().equals(g.priceListId()))
                        .map(PriceListRef::name).findFirst().orElse(null);
        return new CustomerGroup(g.id(), g.name(), text(g.discountPct()), text(g.maxDiscountPct()),
                text(g.creditLimit()), g.creditDays(), g.active(), g.members(), g.version(), g.groupType(), g.priceListId(), list);
    }

    private static Map<String, Object> values(Group g) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", g.name());
        m.put("discountPct", text(g.discountPct()));
        m.put("maxDiscountPct", text(g.maxDiscountPct()));
        m.put("creditLimit", text(g.creditLimit()));
        m.put("creditDays", g.creditDays());
        m.put("active", g.active());
        m.put("groupType", g.groupType());
        m.put("priceListId", g.priceListId() == null ? null : g.priceListId().toString());
        return m;
    }

    private static MarunthagamException nameTaken() {
        return new MarunthagamException(HttpStatus.CONFLICT, "PARTY_GROUP_NAME_TAKEN",
                "You already have a group with this name.");
    }

    static MarunthagamException conflict() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                "Someone else changed this just now. Reload to see the latest and try again.");
    }

    static MarunthagamException bad(String code, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message);
    }
}
