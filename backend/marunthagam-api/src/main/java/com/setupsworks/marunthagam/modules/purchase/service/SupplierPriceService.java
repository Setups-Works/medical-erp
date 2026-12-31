package com.setupsworks.marunthagam.modules.purchase.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade.ItemRef;
import com.setupsworks.marunthagam.modules.party.api.MergedParty;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.purchase.repository.SupplierRateStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The supplier price list (/masters/suppliers/[id]/prices, PTY-11): per medicine, the rate agreed with the supplier and
 * the last rate actually bought at (from posted purchases). Reading needs {@code purchase.supplierprice.view}, setting
 * or removing an agreed rate {@code purchase.supplierprice.manage}. Rules (this task's own, Prakalya to confirm): the
 * rate is the purchase rate (PTR) before GST, above 0 with up to 4 decimals; one agreed rate per supplier and medicine;
 * changing it needs the current version (If-Match); a medicine that is no longer active can't get a new agreed rate;
 * removing a rate deletes it (the audit trail keeps the old value). A supplier that is inactive can still be priced.
 */
@Service
public class SupplierPriceService {

    public static final String VIEW = "purchase.supplierprice.view";
    public static final String MANAGE = "purchase.supplierprice.manage";

    /** Up to 10 whole digits and 4 decimals; leading zeros only for 0.x (matches the column and its CHECK). */
    public static final String RATE_PATTERN = "^(0|[1-9][0-9]{0,9})(\\.[0-9]{1,4})?$";
    public static final String RATE_MESSAGE = "Enter a rate above 0, with up to 4 decimals.";
    private static final Pattern RATE = Pattern.compile(RATE_PATTERN);
    static final int MIN_SEARCH = 2;

    private final SupplierRateStore store;
    private final SupplierLookup suppliers;
    private final CatalogFacade catalog;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    SupplierPriceService(SupplierRateStore store, SupplierLookup suppliers, CatalogFacade catalog,
            PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.suppliers = suppliers;
        this.catalog = catalog;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /** Money as exact decimal strings ("98.5000"); a missing agreed or last rate is null. */
    public record SupplierPrice(UUID itemId, String itemCode, String itemName, String agreedRate, Long version,
            Instant agreedUpdatedAt, String lastRate, LocalDate lastDate, String lastDocNo) {
    }

    public record PriceSupplier(UUID id, String code, String name, boolean active) {
    }

    /** API_GUIDELINES.md page envelope plus the supplier the list is about. */
    public record SupplierPricePage(PriceSupplier supplier, List<SupplierPrice> items, int page, int size,
            long totalItems, int totalPages) {
    }

    @Transactional(readOnly = true)
    public SupplierPricePage list(UUID supplierId, String q, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        PriceSupplier supplier = supplier(tenantId, supplierId);
        String search = q == null ? null : q.trim().replaceAll("\\s+", " ");
        if (search != null && search.isEmpty()) {
            search = null;
        }
        if (search != null && search.length() < MIN_SEARCH) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_SEARCH_TOO_SHORT",
                    "Type at least " + MIN_SEARCH + " letters to search.");
        }
        long total = store.count(tenantId, supplierId, search);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<SupplierPrice> rows = offset >= total ? List.of()
                : store.page(tenantId, supplierId, search, (int) offset, size).stream()
                        .map(SupplierPriceService::view).toList();
        return new SupplierPricePage(supplier, rows, page, size, total, (int) ((total + size - 1) / size));
    }

    /** Sets (creates, or changes with the current version) the agreed rate of one medicine for the supplier. */
    @Transactional
    public SupplierPrice setAgreedRate(UUID supplierId, UUID itemId, String rateText, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        writable(tenantId, supplierId);
        BigDecimal rate = rate(rateText);
        UUID userId = TenantContext.userId().orElse(null);
        SupplierRateStore.Agreed current = store.findAgreed(tenantId, supplierId, itemId, true).orElse(null);
        ItemRef item = catalog.findItem(itemId).orElseThrow(SupplierPriceService::itemNotFound);
        if (current == null) {
            if (!item.active()) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PURCHASE_ITEM_INACTIVE",
                        "This medicine is not active, so it can't get a new agreed rate.");
            }
            try {
                UUID id = store.insert(tenantId, supplierId, itemId, rate, userId, clock.instant());
                audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SUPPLIER_PRICE, id,
                        "Agreed rate " + show(rate) + " for " + item.name()).after(snapshot(supplierId, itemId, rate)));
            } catch (DuplicateKeyException e) {
                throw conflict(); // another save took it between the check and the insert
            }
        } else {
            long version = Versions.fromIfMatch(ifMatch);
            if (version != current.version()) {
                throw conflict();
            }
            if (current.rate().compareTo(rate) == 0) {
                return one(tenantId, supplierId, itemId); // nothing changed: no new version, no audit entry
            }
            store.updateRate(tenantId, current.id(), rate, userId, clock.instant());
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SUPPLIER_PRICE, current.id(),
                    "Agreed rate for " + item.name() + " changed to " + show(rate))
                    .before(snapshot(supplierId, itemId, current.rate())).after(snapshot(supplierId, itemId, rate)));
        }
        return one(tenantId, supplierId, itemId);
    }

    @Transactional
    public void removeAgreedRate(UUID supplierId, UUID itemId, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        writable(tenantId, supplierId);
        SupplierRateStore.Agreed current = store.findAgreed(tenantId, supplierId, itemId, true)
                .orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "PURCHASE_PRICE_NOT_FOUND",
                        "There is no agreed rate to remove."));
        if (Versions.fromIfMatch(ifMatch) != current.version()) {
            throw conflict();
        }
        store.delete(tenantId, current.id());
        String name = catalog.findItem(itemId).map(ItemRef::name).orElse("this medicine");
        audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.SUPPLIER_PRICE, current.id(),
                "Removed the agreed rate for " + name).before(snapshot(supplierId, itemId, current.rate())));
    }

    private SupplierPrice one(UUID tenantId, UUID supplierId, UUID itemId) {
        return view(store.one(tenantId, supplierId, itemId).orElseThrow(SupplierPriceService::itemNotFound));
    }

    /** A supplier that was merged into another keeps its history but takes no price changes (PARTY_MERGED). */
    private void writable(UUID tenantId, UUID id) {
        if (suppliers.find(tenantId, id).map(SupplierLookup.SupplierRef::merged).orElse(false)) {
            throw MergedParty.refusal();
        }
        supplier(tenantId, id);
    }

    private PriceSupplier supplier(UUID tenantId, UUID id) {
        SupplierLookup.SupplierRef s = suppliers.find(tenantId, id).orElseThrow(() -> new MarunthagamException(
                HttpStatus.NOT_FOUND, "PARTY_SUPPLIER_NOT_FOUND", "This supplier doesn't exist."));
        return new PriceSupplier(s.id(), s.code(), s.name(), s.active());
    }

    private static BigDecimal rate(String text) {
        if (text == null || !RATE.matcher(text).matches() || new BigDecimal(text).signum() <= 0) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_RATE_INVALID", RATE_MESSAGE)
                    .setProperty("field", "agreedRate");
        }
        return new BigDecimal(text).setScale(4, RoundingMode.UNNECESSARY);
    }

    private static String show(BigDecimal v) {
        return v.setScale(4, RoundingMode.HALF_UP).toPlainString();
    }

    private static Map<String, Object> snapshot(UUID supplierId, UUID itemId, BigDecimal rate) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("supplierId", supplierId.toString());
        m.put("itemId", itemId.toString());
        m.put("agreedRate", show(rate));
        return m;
    }

    private static SupplierPrice view(SupplierRateStore.Row r) {
        return new SupplierPrice(r.itemId(), r.itemCode(), r.itemName(),
                r.agreedRate() == null ? null : show(r.agreedRate()), r.rateVersion(), r.rateUpdatedAt(),
                r.lastRate() == null ? null : show(r.lastRate()), r.lastDate(), r.lastDocNo());
    }

    private static MarunthagamException itemNotFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "PURCHASE_ITEM_NOT_FOUND", "This medicine doesn't exist.");
    }

    private static MarunthagamException conflict() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                "Someone else changed this just now. Reload to see the latest and try again.");
    }
}
