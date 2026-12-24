package com.setupsworks.marunthagam.modules.pricing.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.approval.api.ApprovalGate;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.api.PriceLists;
import com.setupsworks.marunthagam.modules.pricing.api.PriceListRates;
import com.setupsworks.marunthagam.modules.pricing.repository.PriceListStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Price lists (PRC-02): named lists of selling rates before GST. Read needs {@code pricing.pricelist.view}, change needs
 * {@code pricing.pricelist.manage}. A list is never deleted, only switched off; a rate may be removed. Audited.
 */
@Service
public class PriceListService implements PriceLists, PriceListRates {

    public static final String VIEW = "pricing.pricelist.view";
    public static final String MANAGE = "pricing.pricelist.manage";

    private static final Pattern RATE = Pattern.compile("^\\d{1,10}(\\.\\d{1,4})?$");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");

    private final PriceListStore store;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;
    private final ApprovalGate approvals;

    PriceListService(PriceListStore store, PermissionChecker permissions, AuditRecorder audit, Clock clock, ApprovalGate approvals) {
        this.approvals = approvals;
        this.store = store;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    public record PriceList(UUID id, String name, boolean active, long items, long version) {
    }

    public record PriceListSet(List<PriceList> priceLists) {
    }

    public record PriceRate(UUID itemId, String itemCode, String itemName, String rate) {
    }

    public record PriceRatePage(List<PriceRate> items, int page, int size, long totalItems, int totalPages) {
    }

    @Transactional(readOnly = true)
    public PriceListSet lists() {
        permissions.require(VIEW);
        return new PriceListSet(store.lists(TenantContext.requireTenantId()).stream().map(PriceListService::view)
                .toList());
    }

    @Transactional
    public PriceList create(String rawName) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        String name = name(rawName);
        UUID id = Uuids.v7();
        if (!store.insert(tenantId, id, name, TenantContext.userId().orElse(null), clock.instant())) {
            throw nameTaken();
        }
        approvals.requireSecondPerson("SETTING_PRICE", "ADD|" + name, "Add price list " + name);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.PRICE_LIST, id, "Added price list " + name)
                .after(values(name, true)));
        return view(require(tenantId, id));
    }

    @Transactional
    public PriceList update(UUID id, String rawName, boolean active, long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        PriceListStore.PriceList before = require(tenantId, id);
        String name = name(rawName);
        if (before.version() == version && (!name.equals(before.name()) || active != before.active())) {
            approvals.requireSecondPerson("SETTING_PRICE", "EDIT|" + id + "|" + version + "|" + active + "|" + name,
                    "Change price list " + before.name() + " to " + name + (active ? ", in use" : ", not in use"));
        }
        try {
            if (!store.update(tenantId, id, name, active, version, TenantContext.userId().orElse(null),
                    clock.instant())) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                        "Someone else changed this just now. Reload to see the latest and try again.");
            }
        } catch (DataIntegrityViolationException e) {
            throw nameTaken();
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PRICE_LIST, id, "Changed price list " + name)
                .before(values(before.name(), before.active())).after(values(name, active)));
        return view(require(tenantId, id));
    }

    @Transactional(readOnly = true)
    public PriceRatePage rates(UUID id, String q, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        require(tenantId, id);
        String like = q == null || q.isBlank() ? null
                : "%" + q.trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
                        + "%";
        long total = store.countRates(tenantId, id, like);
        List<PriceRate> rows = store.rates(tenantId, id, like, (long) page * size, size).stream()
                .map(r -> new PriceRate(r.itemId(), r.itemCode(), r.itemName(), text(r.rate()))).toList();
        return new PriceRatePage(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional
    public void setRate(UUID id, UUID itemId, String raw) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        PriceListStore.PriceList list = require(tenantId, id);
        String s = raw == null ? "" : raw.trim();
        if (!RATE.matcher(s).matches() || new BigDecimal(s).signum() <= 0) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PRICING_RATE_INVALID",
                    "Enter a rate above zero, with up to 4 decimals.").setProperty("field", "rate");
        }
        if (!store.itemExists(tenantId, itemId)) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "PRICING_ITEM_NOT_FOUND", "This medicine doesn't exist.");
        }
        BigDecimal rate = new BigDecimal(s);
        BigDecimal old = store.rate(tenantId, id, itemId).orElse(null);
        if (old != null && old.compareTo(rate) == 0) {
            return;
        }
        approvals.requireSecondPerson("SETTING_PRICE", "RATE|" + id + "|" + itemId + "|" + show(old) + "|" + show(rate),
                list.name() + ": rate of " + store.itemName(tenantId, itemId) + " from " + show(old) + " to " + show(rate));
        store.setRate(tenantId, id, itemId, rate, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PRICE_LIST, id, "Set a rate on " + list.name())
                .before(rateValues(itemId, old)).after(rateValues(itemId, rate)));
    }

    private static String show(BigDecimal rate) {
        return rate == null ? "none" : rate.stripTrailingZeros().toPlainString();
    }

    @Transactional
    public void removeRate(UUID id, UUID itemId) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        PriceListStore.PriceList list = require(tenantId, id);
        BigDecimal old = store.rate(tenantId, id, itemId).orElse(null);
        if (old == null) {
            return;
        }
        approvals.requireSecondPerson("SETTING_PRICE", "RATE|" + id + "|" + itemId + "|" + show(old) + "|none",
                list.name() + ": remove the rate of " + store.itemName(tenantId, itemId) + " (" + show(old) + ")");
        store.removeRate(tenantId, id, itemId);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PRICE_LIST, id, "Removed a rate from " + list.name())
                .before(rateValues(itemId, old)).after(rateValues(itemId, null)));
    }

    @Override
    @Transactional(readOnly = true)
    public List<PriceListRef> all(UUID tenantId) {
        return store.lists(tenantId).stream().map(l -> new PriceListRef(l.id(), l.name(), l.active())).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> name(UUID tenantId, UUID priceListId) {
        return store.list(tenantId, priceListId).filter(PriceListStore.PriceList::active)
                .map(PriceListStore.PriceList::name);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<BigDecimal> rate(UUID tenantId, UUID priceListId, UUID itemId) {
        return store.activeRate(tenantId, priceListId, itemId);
    }

    private PriceListStore.PriceList require(UUID tenantId, UUID id) {
        return store.list(tenantId, id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PRICING_PRICE_LIST_NOT_FOUND", "This price list doesn't exist."));
    }

    private static String name(String raw) {
        String name = raw == null ? "" : raw.trim().replaceAll("\\s+", " ");
        if (name.isEmpty() || name.length() > 80 || CONTROL.matcher(name).find()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PRICING_PRICE_LIST_NAME_INVALID",
                    "Enter a name of up to 80 characters.").setProperty("field", "name");
        }
        return name;
    }

    private static MarunthagamException nameTaken() {
        return new MarunthagamException(HttpStatus.CONFLICT, "PRICING_PRICE_LIST_NAME_TAKEN",
                "You already have a price list with this name.").setProperty("field", "name");
    }

    private static String text(BigDecimal v) {
        return v.setScale(Math.max(2, v.stripTrailingZeros().scale()), RoundingMode.HALF_UP).toPlainString();
    }

    private static PriceList view(PriceListStore.PriceList l) {
        return new PriceList(l.id(), l.name(), l.active(), l.items(), l.version());
    }

    private static Map<String, Object> values(String name, boolean active) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        m.put("active", active);
        return m;
    }

    private static Map<String, Object> rateValues(UUID itemId, BigDecimal rate) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("itemId", itemId.toString());
        m.put("rate", rate == null ? null : text(rate));
        return m;
    }
}
