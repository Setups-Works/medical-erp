package com.setupsworks.marunthagam.modules.purchase.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.BillingItems;
import com.setupsworks.marunthagam.modules.catalog.api.ItemsMerged;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup.SupplierRef;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseOrderRules;
import com.setupsworks.marunthagam.modules.purchase.repository.SupplierImportStore;
import com.setupsworks.marunthagam.modules.purchase.repository.SupplierOfferStore;
import com.setupsworks.marunthagam.modules.purchase.repository.SupplierOfferStore.Line;
import com.setupsworks.marunthagam.modules.purchase.repository.SupplierOfferStore.LineRow;
import com.setupsworks.marunthagam.modules.purchase.repository.SupplierOfferStore.ListRow;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * The price lists of distributors who are not on Marunthagam (PUR-18): the rate, scheme and stock they send as a file, read in
 * the browser and stored line by line. A new list replaces the supplier's old one. Each line is matched to one of our
 * medicines by the supplier's code (the purchase import's memory), by an earlier answer, or by name; the rest wait for a
 * person. Nothing is ordered here: the marketplace reads the lists through {@code SupplierOffers}.
 */
@Service
public class SupplierOfferService {

    public static final String MANAGE = "purchase.offer.manage";
    public static final int NAME_MAX = 250;
    public static final int CODE_MAX = 60;
    public static final int PACK_MAX = 60;
    public static final int MAKER_MAX = 200;
    public static final int FILE_MAX = 200;

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final Pattern PERCENT = Pattern.compile("^\\d{1,3}(\\.\\d{1,2})?$");
    private static final Pattern STOCK = Pattern.compile("^\\d{1,9}(\\.\\d{1,3})?$");
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final TypeReference<LinkedHashMap<String, String>> COLUMNS = new TypeReference<>() { };

    private final SupplierOfferStore store;
    private final SupplierImportStore codes;
    private final SupplierLookup suppliers;
    private final BillingItems items;
    private final SupplierOfferProperties properties;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final JsonMapper json;
    private final Clock clock;

    SupplierOfferService(SupplierOfferStore store, SupplierImportStore codes, SupplierLookup suppliers,
            BillingItems items, SupplierOfferProperties properties, PermissionChecker permissions, AuditRecorder audit,
            JsonMapper json, Clock clock) {
        this.store = store;
        this.codes = codes;
        this.suppliers = suppliers;
        this.items = items;
        this.properties = properties;
        this.permissions = permissions;
        this.audit = audit;
        this.json = json;
        this.clock = clock;
    }

    /** Decimal text as read from the file; blank means the list doesn't say. */
    public record NewLine(String code, String name, String packLabel, String manufacturer, String rate,
            String discountPct, String schemeBuy, String schemeFree, String stockQty) {
    }

    public record NewList(LocalDate asOf, LocalDate validTo, String fileName, Map<String, String> columns, List<NewLine> lines) {
    }

    @Schema(name = "SupplierOfferList", description = "unmatched: lines that are not one of our medicines yet. expired: no longer compared. columns: which file column was which field last time")
    public record OfferList(UUID supplierId, String supplierName, LocalDate asOf, LocalDate validTo, boolean expired,
            String fileName, Map<String, String> columns, int lineCount, int unmatched, Instant updatedAt, long version) {
    }

    @Schema(name = "SupplierOfferLists")
    public record OfferLists(List<OfferList> lists, int maxLines, int validDays) {
    }

    @Schema(name = "SupplierOfferLine", description = "itemId empty: say which of our medicines it is. matchedBy: CODE, NAME or PERSON. stockQty empty: not known")
    public record OfferLine(UUID id, int lineNo, String code, String name, String packLabel, String manufacturer,
            UUID itemId, String itemName, String matchedBy, String rate, String discountPct, String schemeBuy,
            String schemeFree, String stockQty) {
    }

    @Schema(name = "SupplierOfferLinePage")
    public record LinePage(List<OfferLine> items, int page, int size, long totalItems, int totalPages) {
    }

    @Transactional(readOnly = true)
    public OfferLists lists() {
        permissions.require(MANAGE);
        return new OfferLists(store.lists(TenantContext.requireTenantId()).stream().map(this::view).toList(),
                properties.maxLines(), properties.validDays());
    }

    @Transactional(readOnly = true)
    public LinePage lines(UUID supplierId, boolean unmatchedOnly, int page, int size) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        ListRow list = store.list(tenantId, supplierId).orElseThrow(SupplierOfferService::notFound);
        long total = unmatchedOnly ? list.unmatched() : list.lineCount();
        return new LinePage(store.lines(tenantId, supplierId, unmatchedOnly, (long) page * size, size).stream()
                .map(SupplierOfferService::view).toList(), page, size, total, (int) ((total + size - 1) / size));
    }

    /** Replaces the supplier's price list. */
    @Transactional
    public OfferList load(UUID supplierId, NewList in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        SupplierRef supplier = suppliers.find(tenantId, supplierId).orElseThrow(() -> new MarunthagamException(
                HttpStatus.NOT_FOUND, "PARTY_SUPPLIER_NOT_FOUND", "This supplier doesn't exist."));
        if (!supplier.active() || supplier.merged()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PURCHASE_OFFER_SUPPLIER_INACTIVE",
                    supplier.name() + " is not active. Choose an active supplier.").setProperty("field", "supplierId");
        }
        LocalDate today = LocalDate.now(clock.withZone(INDIA));
        if (in.asOf() == null || in.asOf().isAfter(today)) {
            throw bad("PURCHASE_OFFER_DATE_INVALID", "Enter the date of the price list, today or earlier.", "asOf");
        }
        LocalDate validTo = in.validTo() == null ? in.asOf().plusDays(properties.validDays()) : in.validTo();
        if (validTo.isBefore(today)) {
            throw bad("PURCHASE_OFFER_DATE_INVALID", "This price list has already ended. Enter how long the prices count.", "validTo");
        }
        List<NewLine> given = in.lines() == null ? List.of() : in.lines();
        if (given.isEmpty() || given.size() > properties.maxLines()) {
            throw bad("PURCHASE_OFFER_LINES_INVALID", "A price list has 1 to " + properties.maxLines() + " lines.", "lines");
        }
        Instant now = clock.instant();
        UUID listId = store.saveList(Uuids.v7(), tenantId, supplierId, in.asOf(), validTo, text(in.fileName(), FILE_MAX, "fileName"),
                json.writeValueAsString(in.columns() == null ? Map.of() : in.columns()), userId, now);
        Set<String> onFile = given.stream().map(NewLine::code).filter(Objects::nonNull)
                .map(c -> c.trim().toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
        Map<String, UUID> byCode = new HashMap<>();
        codes.items(tenantId, supplierId).stream().filter(c -> onFile.contains(c.supplierCode()))
                .forEach(c -> byCode.put(c.supplierCode(), c.itemId()));
        Map<String, UUID> byPerson = new HashMap<>();
        store.matchedByPerson(tenantId, listId).forEach(l -> byPerson.put(same(l.name(), l.packLabel()), l.itemId()));
        Set<UUID> known = new HashSet<>(byCode.values());
        known.addAll(byPerson.values());
        Set<UUID> usable = usable(tenantId, known);
        byCode.values().retainAll(usable);
        byPerson.values().retainAll(usable);
        List<Line> lines = new ArrayList<>();
        for (int i = 0; i < given.size(); i++) {
            lines.add(line(given.get(i), i, byCode, byPerson));
        }
        store.replaceLines(tenantId, listId, lines, userId, now);
        store.matchByName(tenantId, listId);
        ListRow saved = store.list(tenantId, supplierId).orElseThrow();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SUPPLIER, supplierId,
                "Loaded the price list of " + supplier.name()).after(Map.of("asOf", saved.asOf().toString(),
                        "validTo", saved.validTo().toString(), "lines", saved.lineCount(), "unmatched", saved.unmatched())));
        return view(saved);
    }

    /** Says which of our medicines a line is; remembered for the supplier's next list, and for its bills when it has a code. */
    @Transactional
    public OfferLine match(UUID lineId, UUID itemId) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        LineRow row = store.line(tenantId, lineId).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PURCHASE_OFFER_NOT_FOUND", "This line is gone. The supplier's price list was replaced."));
        if (itemId == null || usable(tenantId, Set.of(itemId)).isEmpty()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PURCHASE_OFFER_ITEM_INVALID",
                    "Choose one of your active medicines.").setProperty("field", "itemId");
        }
        Instant now = clock.instant();
        store.match(tenantId, lineId, itemId, userId, now);
        if (row.line().code() != null) {
            codes.saveItem(tenantId, row.supplierId(), new SupplierImportStore.ItemCode(
                    row.line().code().toLowerCase(Locale.ROOT), itemId), userId, now);
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SUPPLIER, row.supplierId(),
                "Matched " + row.line().name() + " on the price list of " + row.supplierName())
                .after(Map.of("itemId", itemId.toString())));
        return view(store.line(tenantId, lineId).orElseThrow());
    }

    @Transactional
    public void remove(UUID supplierId, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        long version = Versions.fromIfMatch(ifMatch);
        ListRow list = store.list(tenantId, supplierId).orElseThrow(SupplierOfferService::notFound);
        if (!store.delete(tenantId, supplierId, version)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SUPPLIER, supplierId,
                "Removed the price list of " + list.supplierName()).before(Map.of("asOf", list.asOf().toString(),
                        "lines", list.lineCount())));
    }

    /** A merged medicine's offers follow it; the merge itself is audited by catalog. */
    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    void on(ItemsMerged e) {
        store.repointItem(e.tenantId(), e.keepId(), e.mergedId());
    }

    private Line line(NewLine l, int i, Map<String, UUID> byCode, Map<String, UUID> byPerson) {
        String at = "lines[" + i + "].";
        String name = text(l.name(), NAME_MAX, at + "name");
        if (name == null) {
            throw bad("PURCHASE_OFFER_LINE_INVALID", "Line " + (i + 1) + ": enter the medicine's name.", at + "name");
        }
        String code = text(l.code(), CODE_MAX, at + "code");
        String pack = text(l.packLabel(), PACK_MAX, at + "packLabel");
        BigDecimal rate = number(l.rate(), Pattern.compile(PurchaseOrderRules.RATE_PATTERN), i, at + "rate", "rate");
        if (rate == null || rate.signum() == 0) {
            throw bad("PURCHASE_OFFER_LINE_INVALID", "Line " + (i + 1) + ": enter a rate above 0.", at + "rate");
        }
        BigDecimal pct = number(l.discountPct(), PERCENT, i, at + "discountPct", "discount");
        if (pct != null && pct.compareTo(HUNDRED) > 0) {
            throw bad("PURCHASE_OFFER_LINE_INVALID", "Line " + (i + 1) + ": the discount is 0 to 100.", at + "discountPct");
        }
        Pattern qty = Pattern.compile(PurchaseOrderRules.QTY_PATTERN);
        BigDecimal buy = number(l.schemeBuy(), qty, i, at + "schemeBuy", "scheme");
        BigDecimal free = number(l.schemeFree(), qty, i, at + "schemeFree", "scheme");
        if ((buy == null) != (free == null) || (buy != null && (buy.signum() == 0 || free.signum() == 0))) {
            throw bad("PURCHASE_OFFER_LINE_INVALID", "Line " + (i + 1) + ": a scheme needs the quantity bought and the free quantity.",
                    at + "schemeBuy");
        }
        BigDecimal stock = number(l.stockQty(), STOCK, i, at + "stockQty", "stock");
        UUID item = code == null ? null : byCode.get(code.toLowerCase(Locale.ROOT));
        String how = item == null ? null : "CODE";
        if (item == null) {
            item = byPerson.get(same(name, pack));
            how = item == null ? null : "PERSON";
        }
        return new Line(Uuids.v7(), i + 1, code, name, pack, text(l.manufacturer(), MAKER_MAX, at + "manufacturer"), item, how,
                rate, pct == null ? BigDecimal.ZERO : pct, buy, free, stock);
    }

    private Set<UUID> usable(UUID tenantId, Set<UUID> itemIds) {
        return items.find(tenantId, itemIds).stream().filter(i -> !i.discontinued()).map(BillingItems.Item::id)
                .collect(Collectors.toSet());
    }

    private static String same(String name, String pack) {
        return name.toLowerCase(Locale.ROOT) + "|" + (pack == null ? "" : pack.toLowerCase(Locale.ROOT));
    }

    private static BigDecimal number(String text, Pattern pattern, int i, String field, String what) {
        if (text == null || text.isBlank()) {
            return null;
        }
        if (!pattern.matcher(text.trim()).matches()) {
            throw bad("PURCHASE_OFFER_LINE_INVALID", "Line " + (i + 1) + ": the " + what + " isn't a valid number.", field);
        }
        return new BigDecimal(text.trim());
    }

    private static String text(String value, int max, String field) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String t = value.trim().replaceAll("[\\p{Cntrl}\\s]+", " ");
        if (t.length() > max) {
            throw bad("PURCHASE_OFFER_LINE_INVALID", "Keep this under " + max + " characters.", field);
        }
        return t;
    }

    private OfferList view(ListRow l) {
        return new OfferList(l.supplierId(), l.supplierName(), l.asOf(), l.validTo(),
                l.validTo().isBefore(LocalDate.now(clock.withZone(INDIA))), l.fileName(), json.readValue(l.columns(), COLUMNS),
                l.lineCount(), l.unmatched(), l.updatedAt(), l.version());
    }

    private static OfferLine view(LineRow r) {
        Line l = r.line();
        return new OfferLine(l.id(), l.lineNo(), l.code(), l.name(), l.packLabel(), l.manufacturer(), l.itemId(), r.itemName(),
                l.matchedBy(), plain(l.rate()), plain(l.discountPct()), plain(l.schemeBuy()), plain(l.schemeFree()), plain(l.stockQty()));
    }

    private static String plain(BigDecimal v) {
        return v == null ? null : v.signum() == 0 ? "0" : v.stripTrailingZeros().toPlainString();
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "PURCHASE_OFFER_LIST_NOT_FOUND", "This supplier has no price list.");
    }

    private static MarunthagamException bad(String code, String message, String field) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message).setProperty("field", field);
    }
}
