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
import java.util.regex.Pattern;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.BillingItems;
import com.setupsworks.marunthagam.modules.catalog.api.ItemsMerged;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup.SupplierRef;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseOrderRules;
import com.setupsworks.marunthagam.modules.purchase.domain.SupplierOffer;
import com.setupsworks.marunthagam.modules.purchase.domain.SupplierOfferList;
import com.setupsworks.marunthagam.modules.purchase.domain.SupplierOfferRules;
import com.setupsworks.marunthagam.modules.purchase.dto.request.SupplierOfferLineRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.request.SupplierOfferListRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.request.SupplierOfferMatchRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.response.SupplierOfferLinePageResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.SupplierOfferLineResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.SupplierOfferListResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.SupplierOfferListsResponse;
import com.setupsworks.marunthagam.modules.purchase.mapper.SupplierOfferMapper;
import com.setupsworks.marunthagam.modules.purchase.repository.SupplierImportRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.SupplierOfferListRepository.ListRow;
import com.setupsworks.marunthagam.modules.purchase.repository.SupplierOfferListRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.SupplierOfferRepository.OfferRow;
import com.setupsworks.marunthagam.modules.purchase.repository.SupplierOfferRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.event.TransactionPhase;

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

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final Pattern PERCENT = Pattern.compile("^\\d{1,3}(\\.\\d{1,2})?$");
    private static final Pattern STOCK = Pattern.compile("^\\d{1,9}(\\.\\d{1,3})?$");
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final TypeReference<LinkedHashMap<String, String>> COLUMNS = new TypeReference<>() { };

    private final SupplierOfferListRepository lists;
    private final SupplierOfferRepository offers;
    private final SupplierImportRepository codes;
    private final SupplierOfferMapper mapper;
    private final SupplierLookup suppliers;
    private final BillingItems items;
    private final SupplierOfferProperties properties;
    private final AuditRecorder audit;
    private final JsonMapper json;
    private final Clock clock;

    SupplierOfferService(SupplierOfferListRepository lists, SupplierOfferRepository offers,
            SupplierImportRepository codes, SupplierOfferMapper mapper, SupplierLookup suppliers, BillingItems items,
            SupplierOfferProperties properties, AuditRecorder audit, JsonMapper json, Clock clock) {
        this.lists = lists;
        this.offers = offers;
        this.mapper = mapper;
        this.codes = codes;
        this.suppliers = suppliers;
        this.items = items;
        this.properties = properties;
        this.audit = audit;
        this.json = json;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public SupplierOfferListsResponse lists() {
        return new SupplierOfferListsResponse(lists.findRows(TenantContext.requireTenantId()).stream().map(this::view).toList(),
                properties.maxLines(), properties.validDays());
    }

    @Transactional(readOnly = true)
    public SupplierOfferLinePageResponse lines(UUID supplierId, boolean unmatchedOnly, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        ListRow list = lists.findRow(tenantId, supplierId).orElseThrow(SupplierOfferService::notFound);
        long total = unmatchedOnly ? list.getUnmatched() : list.getLineCount();
        return new SupplierOfferLinePageResponse(offers.findLines(tenantId, supplierId, unmatchedOnly, (long) page * size, size).stream()
                .map(mapper::toLine).toList(), page, size, total, (int) ((total + size - 1) / size));
    }

    /** Replaces the supplier's price list. */
    @Transactional
    public SupplierOfferListResponse load(UUID supplierId, SupplierOfferListRequest in) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElseThrow();
        SupplierRef supplier = suppliers.find(tenantId, supplierId).orElseThrow(() -> new MarunthagamException(
                ErrorKind.NOT_FOUND, "PARTY_SUPPLIER_NOT_FOUND", "This supplier doesn't exist."));
        if (!supplier.active() || supplier.merged()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "PURCHASE_OFFER_SUPPLIER_INACTIVE",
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
        List<SupplierOfferLineRequest> given = in.lines() == null ? List.of() : in.lines();
        if (given.isEmpty() || given.size() > properties.maxLines()) {
            throw bad("PURCHASE_OFFER_LINES_INVALID", "A price list has 1 to " + properties.maxLines() + " lines.", "lines");
        }
        Instant now = clock.instant();
        String fileName = text(in.fileName(), SupplierOfferRules.FILE_MAX, "fileName");
        lists.lock("supplier_offer_list:" + tenantId + ":" + supplierId);
        SupplierOfferList list = lists.findForUpdate(tenantId, supplierId)
                .orElseGet(() -> new SupplierOfferList(tenantId, supplierId, userId, now));
        list.load(in.asOf(), validTo, fileName, in.columns(), userId, now);
        UUID listId = lists.saveAndFlush(list).getId();
        Set<String> onFile = given.stream().map(SupplierOfferLineRequest::code).filter(Objects::nonNull)
                .map(c -> c.trim().toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
        Map<String, UUID> byCode = new HashMap<>();
        codes.findItemCodes(tenantId, supplierId).stream().filter(c -> onFile.contains(c.getSupplierCode()))
                .forEach(c -> byCode.put(c.getSupplierCode(), c.getItemId()));
        Map<String, UUID> byPerson = new HashMap<>();
        offers.findMatchedByPerson(tenantId, listId)
                .forEach(l -> byPerson.put(same(l.getName(), l.getPackLabel()), l.getItemId()));
        Set<UUID> known = new HashSet<>(byCode.values());
        known.addAll(byPerson.values());
        Set<UUID> usable = usable(tenantId, known);
        byCode.values().retainAll(usable);
        byPerson.values().retainAll(usable);
        List<SupplierOffer> lines = new ArrayList<>();
        for (int i = 0; i < given.size(); i++) {
            SupplierOffer.Content content = line(given.get(i), i);
            SupplierOffer offer = new SupplierOffer(tenantId, listId, i + 1, content, userId, now);
            UUID coded = content.code() == null ? null : byCode.get(content.code().toLowerCase(Locale.ROOT));
            UUID answered = byPerson.get(same(content.name(), content.packLabel()));
            if (coded != null) {
                offer.known(coded, SupplierOffer.MatchedBy.CODE);
            } else if (answered != null) {
                offer.known(answered, SupplierOffer.MatchedBy.PERSON);
            }
            lines.add(offer);
        }
        offers.deleteLines(tenantId, listId);
        offers.saveAllAndFlush(lines);
        offers.matchByName(tenantId, listId);
        ListRow saved = lists.findRow(tenantId, supplierId).orElseThrow();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SUPPLIER, supplierId,
                "Loaded the price list of " + supplier.name()).after(Map.of("asOf", saved.getAsOf().toString(),
                        "validTo", saved.getValidTo().toString(), "lines", saved.getLineCount(), "unmatched", saved.getUnmatched())));
        return view(saved);
    }

    /** Says which of our medicines a line is; remembered for the supplier's next list, and for its bills when it has a code. */
    @Transactional
    public SupplierOfferLineResponse match(UUID lineId, SupplierOfferMatchRequest request) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElseThrow();
        UUID itemId = request.itemId();
        SupplierOffer line = offers.findByTenantIdAndId(tenantId, lineId).orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND,
                "PURCHASE_OFFER_NOT_FOUND", "This line is gone. The supplier's price list was replaced."));
        if (itemId == null || usable(tenantId, Set.of(itemId)).isEmpty()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "PURCHASE_OFFER_ITEM_INVALID",
                    "Choose one of your active medicines.").setProperty("field", "itemId");
        }
        Instant now = clock.instant();
        OfferRow row = offers.findLine(tenantId, lineId).orElseThrow();
        line.answered(itemId, userId, now);
        offers.saveAndFlush(line);
        if (row.getCode() != null) {
            codes.saveItemCode(tenantId, row.getSupplierId(), row.getCode().toLowerCase(Locale.ROOT), itemId, userId, now);
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SUPPLIER, row.getSupplierId(),
                "Matched " + row.getName() + " on the price list of " + row.getSupplierName())
                .after(Map.of("itemId", itemId.toString())));
        return mapper.toLine(offers.findLine(tenantId, lineId).orElseThrow());
    }

    @Transactional
    public void remove(UUID supplierId, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        SupplierOfferList list = lists.findForUpdate(tenantId, supplierId).orElseThrow(SupplierOfferService::notFound);
        ListRow row = lists.findRow(tenantId, supplierId).orElseThrow();
        if (list.getVersion() != version) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        lists.delete(list);
        lists.flush();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SUPPLIER, supplierId,
                "Removed the price list of " + row.getSupplierName()).before(Map.of("asOf", row.getAsOf().toString(),
                        "lines", row.getLineCount())));
    }

    /** A merged medicine's offers follow it; the merge itself is audited by catalog. */
    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    void on(ItemsMerged e) {
        offers.repointItem(e.tenantId(), e.keepId(), e.mergedId());
    }

    private SupplierOffer.Content line(SupplierOfferLineRequest l, int i) {
        String at = "lines[" + i + "].";
        String name = text(l.name(), SupplierOfferRules.NAME_MAX, at + "name");
        if (name == null) {
            throw bad("PURCHASE_OFFER_LINE_INVALID", "Line " + (i + 1) + ": enter the medicine's name.", at + "name");
        }
        String code = text(l.code(), SupplierOfferRules.CODE_MAX, at + "code");
        String pack = text(l.packLabel(), SupplierOfferRules.PACK_MAX, at + "packLabel");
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
        return new SupplierOffer.Content(code, name, pack,
                text(l.manufacturer(), SupplierOfferRules.MAKER_MAX, at + "manufacturer"), rate,
                pct == null ? BigDecimal.ZERO : pct, buy, free, stock);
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

    private SupplierOfferListResponse view(ListRow l) {
        return mapper.toList(l, l.getValidTo().isBefore(LocalDate.now(clock.withZone(INDIA))),
                json.readValue(l.getColumnsJson(), COLUMNS));
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "PURCHASE_OFFER_LIST_NOT_FOUND", "This supplier has no price list.");
    }

    private static MarunthagamException bad(String code, String message, String field) {
        return new MarunthagamException(ErrorKind.INVALID, code, message).setProperty("field", field);
    }
}
