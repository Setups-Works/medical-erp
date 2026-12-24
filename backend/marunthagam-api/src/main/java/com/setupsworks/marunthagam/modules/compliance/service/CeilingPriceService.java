package com.setupsworks.marunthagam.modules.compliance.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.compliance.domain.CeilingRules;
import com.setupsworks.marunthagam.modules.compliance.domain.CeilingRules.Result;
import com.setupsworks.marunthagam.modules.compliance.repository.CeilingPriceStore;
import com.setupsworks.marunthagam.modules.compliance.repository.CeilingPriceStore.BatchFact;
import com.setupsworks.marunthagam.modules.compliance.repository.CeilingPriceStore.Row;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * NPPA / DPCO ceiling prices (/compliance/ceiling-prices, CMP-12). Read needs {@code compliance.ceiling.view}, change
 * needs {@code compliance.ceiling.manage}.
 *
 * <p>RULES NOT CONFIRMED (R-21, CALCULATIONS.md section 19; every point is the builder's, Prakalya to confirm): the
 * pharmacy types the prices in from an NPPA notification (number and date required), Marunthagam ships none; a ceiling is per
 * the medicine's pack, excluding GST, in the unit of the batch MRP; one medicine has at most one ceiling on any day; a
 * saved entry can only be ended, never edited or deleted; the check is advisory, nothing blocks a purchase or a sale.
 * Entries are audited; ending uses If-Match; creating accepts an Idempotency-Key.
 */
@Service
public class CeilingPriceService {

    static final String VIEW = "compliance.ceiling.view";
    static final String MANAGE = "compliance.ceiling.manage";
    /** The check only advises today; wiring warn / block waits for the confirmed rule. */
    public static final String MODE = "ADVISORY";
    private static final int PRICE_SCALE = 4;

    private final CeilingPriceStore store;
    private final CatalogFacade catalog;
    private final CeilingProperties properties;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    /** The business day is India's, so a ceiling that ended yesterday is gone after midnight IST, not after midnight UTC. */
    private static final java.time.ZoneId BUSINESS_ZONE = java.time.ZoneId.of("Asia/Kolkata");

    private final Clock clock;

    CeilingPriceService(CeilingPriceStore store, CatalogFacade catalog, CeilingProperties properties,
            PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.catalog = catalog;
        this.properties = properties;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /** Prices are decimal text with 4 decimals (numeric(18,4)). {@code status}: ACTIVE, UPCOMING or ENDED today. */
    public record CeilingEntry(UUID id, UUID itemId, String itemName, String ceilingPrice, LocalDate validFrom,
            LocalDate validTo, String status, String notificationNo, LocalDate notificationDate, String note,
            Instant updatedAt, long version) {
    }

    public record CeilingSummary(long activeCount, long upcomingCount, long endedCount) {
    }

    /** API_GUIDELINES.md page envelope plus the counts over all entries. */
    public record CeilingEntryPage(List<CeilingEntry> items, int page, int size, long totalItems, int totalPages, CeilingSummary summary) {
    }

    public record CeilingLimits(int notificationNoMax, int noteMax, String maxPrice, LocalDate earliestDate,
            int maxFutureDays, int searchMinChars) {
    }

    public record CeilingOptions(String mode, CeilingLimits limits) {
    }

    public record NewCeilingEntry(UUID itemId, BigDecimal ceilingPrice, LocalDate validFrom, String notificationNo,
            LocalDate notificationDate, String note) {
    }

    public record CeilingCreated(CeilingEntry entry, boolean replayed) {
    }

    /** {@code entry} is null when the medicine has no ceiling on the date. */
    public record CeilingCheck(UUID itemId, LocalDate date, CeilingEntry entry) {
    }

    public record CeilingBatchResult(UUID itemId, String itemName, UUID batchId, UUID branchId, String branchName,
            String batchNo, LocalDate expiryDate, String qty, String mrp, String gstRate, String mrpExGst,
            String ceilingPrice, String excess, String result) {
    }

    public record CeilingMrpSummary(long overCount, long withinCount, long noRateCount) {
    }

    public record CeilingMrpCheckPage(String mode, LocalDate asOf, List<CeilingBatchResult> items, int page, int size,
            long totalItems, int totalPages, CeilingMrpSummary summary) {
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public CeilingEntryPage list(String q, Boolean active, UUID itemId, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String term = CeilingRules.tidy(q);
        if (term != null && term.length() < properties.searchMinChars()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMPLIANCE_CEILING_SEARCH_TOO_SHORT",
                    "Type at least " + properties.searchMinChars() + " characters to search.")
                    .setProperty("field", "q");
        }
        LocalDate today = today();
        long offset = (long) page * size; // long: page * size from the query string must not wrap
        CeilingPriceStore.Page rows = store.page(tenantId, term, active, itemId, today,
                (int) Math.min(offset, Integer.MAX_VALUE), size);
        CeilingPriceStore.Counts c = store.counts(tenantId, today);
        return new CeilingEntryPage(rows.rows().stream().map(r -> view(r, today)).toList(), page, size, rows.total(),
                totalPages(rows.total(), size), new CeilingSummary(c.active(), c.upcoming(), c.ended()));
    }

    @Transactional(readOnly = true)
    public CeilingOptions options() {
        permissions.require(VIEW);
        return new CeilingOptions(MODE, new CeilingLimits(100, 300, properties.maxPrice().toPlainString(),
                properties.earliestDate(), properties.maxFutureDays(), properties.searchMinChars()));
    }

    /** The entry in force for the medicine on the date (default today), or none. Billing and purchase call this later. */
    @Transactional(readOnly = true)
    public CeilingCheck check(UUID itemId, LocalDate date) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate on = date == null ? today() : date;
        return new CeilingCheck(itemId, on, store.effective(tenantId, itemId, on).map(r -> view(r, today())).orElse(null));
    }

    /**
     * The "MRP check results": each batch in stock of a medicine whose ceiling is in force today, compared with it.
     * Filtered by branch and by result; the counts in the summary are for the branch filter, before the result filter.
     */
    @Transactional(readOnly = true)
    public CeilingMrpCheckPage mrpCheck(UUID branchId, String status, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Result wanted = null;
        if (status != null && !status.isBlank()) {
            try {
                wanted = Result.valueOf(status.trim());
            } catch (IllegalArgumentException e) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMMON_VALIDATION_FAILED",
                        "Choose OVER, WITHIN or NO_RATE.").setProperty("field", "status");
            }
        }
        LocalDate today = today();
        List<CeilingBatchResult> all = store.batchFacts(tenantId, today, branchId).stream().map(this::result).toList();
        long over = all.stream().filter(r -> r.result().equals(Result.OVER.name())).count();
        long within = all.stream().filter(r -> r.result().equals(Result.WITHIN.name())).count();
        long noRate = all.stream().filter(r -> r.result().equals(Result.NO_RATE.name())).count();
        String name = wanted == null ? null : wanted.name();
        List<CeilingBatchResult> filtered = all.stream().filter(r -> name == null || r.result().equals(name)).toList();
        long from = Math.min((long) page * size, filtered.size());
        long to = Math.min(from + size, filtered.size());
        return new CeilingMrpCheckPage(MODE, today, filtered.subList((int) from, (int) to), page, size, filtered.size(),
                totalPages(filtered.size(), size), new CeilingMrpSummary(over, within, noRate));
    }

    // ------------------------------------------------------------------ writes

    @Transactional
    public CeilingCreated create(NewCeilingEntry c, UUID idempotencyKey) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = today();
        if (idempotencyKey != null) {
            Row earlier = store.findByIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return replay(earlier, c, today);
            }
        }
        BigDecimal price = price(c.ceilingPrice());
        String notificationNo = CeilingRules.tidy(c.notificationNo());
        String note = CeilingRules.tidy(c.note());
        dates(c.validFrom(), c.notificationDate(), today);
        if (c.itemId() == null || catalog.findItem(c.itemId()).isEmpty()) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "COMPLIANCE_CEILING_ITEM_NOT_FOUND",
                    "This medicine doesn't exist.").setProperty("field", "itemId");
        }
        if (store.overlaps(tenantId, c.itemId(), c.validFrom(), null, null)) {
            throw overlap();
        }
        UUID id;
        try {
            id = store.insert(tenantId, new CeilingPriceStore.NewEntry(c.itemId(), price, c.validFrom(),
                    notificationNo, c.notificationDate(), note, idempotencyKey), TenantContext.userId().orElse(null),
                    clock.instant());
        } catch (DuplicateKeyException e) {
            // The same key twice at once returns the first entry; the same start date is an overlap.
            Row earlier = idempotencyKey == null ? null
                    : store.findByIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return replay(earlier, c, today);
            }
            throw overlap();
        } catch (DataIntegrityViolationException e) {
            if (isOverlap(e)) {
                throw overlap();
            }
            throw e;
        }
        CeilingEntry entry = view(store.find(tenantId, id, false).orElseThrow(CeilingPriceService::notFound), today);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.CEILING_PRICE, id,
                "Recorded a ceiling price for " + entry.itemName() + " (notification " + notificationNo + ")")
                .after(auditValues(entry)));
        return new CeilingCreated(entry, false);
    }

    /** Sets the end date of an entry that is still open-ended. The only change a saved entry allows. */
    @Transactional
    public CeilingEntry end(UUID id, LocalDate validTo, long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Row current = store.find(tenantId, id, true).orElseThrow(CeilingPriceService::notFound);
        if (current.validTo() != null) {
            // Said before the version check: an entry someone else just ended is "already ended", not "changed".
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMPLIANCE_CEILING_ALREADY_ENDED",
                    "This ceiling price has already ended.");
        }
        if (current.version() != version) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        if (validTo == null || validTo.isBefore(current.validFrom())) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMPLIANCE_CEILING_END_DATE_INVALID",
                    "The end date can't be before the start date (" + current.validFrom() + ").")
                    .setProperty("field", "validTo");
        }
        if (validTo.isAfter(today().plusDays(properties.maxFutureDays()))) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMPLIANCE_CEILING_END_DATE_INVALID",
                    "The end date is too far ahead.").setProperty("field", "validTo");
        }
        store.end(tenantId, id, validTo, TenantContext.userId().orElse(null), clock.instant());
        CeilingEntry entry = view(store.find(tenantId, id, false).orElseThrow(CeilingPriceService::notFound), today());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CEILING_PRICE, id,
                "Ended the ceiling price for " + entry.itemName() + " on " + validTo)
                .before(Map.of("validTo", "open-ended")).after(Map.of("validTo", validTo.toString())));
        return entry;
    }

    // ------------------------------------------------------------------ rules

    /** The price as typed: decimal text. Anything else (letters, exponent, thousands separators) is 422 PRICE_INVALID. */
    public static BigDecimal parsePrice(String text) {
        String t = text == null ? "" : text.strip();
        if (!t.matches("-?\\d{1,30}(\\.\\d{1,30})?")) {
            throw priceInvalid("Enter the ceiling price as a number, like 12.50.");
        }
        return new BigDecimal(t);
    }

    private BigDecimal price(BigDecimal price) {
        if (price == null || price.signum() <= 0) {
            throw priceInvalid("Enter a ceiling price above zero.");
        }
        if (price.stripTrailingZeros().scale() > PRICE_SCALE) {
            throw priceInvalid("Use at most 4 decimal places.");
        }
        if (price.compareTo(properties.maxPrice()) > 0) {
            throw priceInvalid("The ceiling price can't be more than " + properties.maxPrice().toPlainString() + ".");
        }
        return price.setScale(PRICE_SCALE, RoundingMode.UNNECESSARY);
    }

    private void dates(LocalDate validFrom, LocalDate notificationDate, LocalDate today) {
        if (validFrom.isBefore(properties.earliestDate())
                || validFrom.isAfter(today.plusDays(properties.maxFutureDays()))) {
            throw dateInvalid("validFrom", "Choose a start date between " + properties.earliestDate() + " and "
                    + today.plusDays(properties.maxFutureDays()) + ".");
        }
        if (notificationDate.isBefore(properties.earliestDate()) || notificationDate.isAfter(today)) {
            throw dateInvalid("notificationDate", "Choose the date of the notification, not later than today.");
        }
    }

    private CeilingCreated replay(Row earlier, NewCeilingEntry c, LocalDate today) {
        if (!earlier.itemId().equals(c.itemId()) || c.ceilingPrice() == null
                || earlier.ceilingPrice().compareTo(c.ceilingPrice()) != 0
                || !earlier.validFrom().equals(c.validFrom())) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMMON_IDEMPOTENCY_MISMATCH",
                    "This request key was already used for a different ceiling price.");
        }
        return new CeilingCreated(view(earlier, today), true);
    }

    private static boolean isOverlap(DataIntegrityViolationException e) {
        String message = e.getMostSpecificCause().getMessage();
        return message != null && message.contains("compliance_ceiling_price overlaps");
    }

    // ------------------------------------------------------------------ views

    private CeilingBatchResult result(BatchFact f) {
        CeilingRules.Check check = CeilingRules.check(f.mrp(), f.gstRate(), f.ceilingPrice());
        return new CeilingBatchResult(f.itemId(), f.itemName(), f.batchId(), f.branchId(), f.branchName(), f.batchNo(),
                f.expiryDate(), plain(f.qty()), plain(f.mrp()), f.gstRate() == null ? null : plain(f.gstRate()),
                check.mrpExGst() == null ? null : plain(check.mrpExGst()), plain(f.ceilingPrice()),
                check.excess() == null ? null : plain(check.excess()), check.result().name());
    }

    private static String plain(BigDecimal v) {
        return v.toPlainString();
    }

    private static CeilingEntry view(Row r, LocalDate today) {
        String status = r.validFrom().isAfter(today) ? "UPCOMING"
                : r.validTo() != null && r.validTo().isBefore(today) ? "ENDED" : "ACTIVE";
        return new CeilingEntry(r.id(), r.itemId(), r.itemName(), plain(r.ceilingPrice()), r.validFrom(), r.validTo(), status,
                r.notificationNo(), r.notificationDate(), r.note(), r.updatedAt(), r.version());
    }

    private static Map<String, Object> auditValues(CeilingEntry e) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("itemId", e.itemId());
        m.put("itemName", e.itemName());
        m.put("ceilingPrice", e.ceilingPrice());
        m.put("validFrom", e.validFrom());
        m.put("notificationNo", e.notificationNo());
        m.put("notificationDate", e.notificationDate());
        m.put("note", e.note());
        return m;
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(BUSINESS_ZONE));
    }

    private static int totalPages(long total, int size) {
        return (int) ((total + size - 1) / size);
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "COMPLIANCE_CEILING_NOT_FOUND",
                "This ceiling price doesn't exist.");
    }

    private static MarunthagamException overlap() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMPLIANCE_CEILING_OVERLAP",
                "This medicine already has a ceiling price for these dates. End the current entry first.")
                .setProperty("field", "validFrom");
    }

    private static MarunthagamException priceInvalid(String message) {
        return new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMPLIANCE_CEILING_PRICE_INVALID", message)
                .setProperty("field", "ceilingPrice");
    }

    private static MarunthagamException dateInvalid(String field, String message) {
        return new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMPLIANCE_CEILING_DATE_INVALID", message)
                .setProperty("field", field);
    }
}
