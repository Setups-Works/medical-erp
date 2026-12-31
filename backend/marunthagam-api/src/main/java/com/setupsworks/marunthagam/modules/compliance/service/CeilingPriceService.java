package com.setupsworks.marunthagam.modules.compliance.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.compliance.domain.CeilingPrice;
import com.setupsworks.marunthagam.modules.compliance.domain.CeilingRules;
import com.setupsworks.marunthagam.modules.compliance.domain.CeilingRules.Result;
import com.setupsworks.marunthagam.modules.compliance.dto.request.EndCeilingRequest;
import com.setupsworks.marunthagam.modules.compliance.dto.request.NewCeilingPriceRequest;
import com.setupsworks.marunthagam.modules.compliance.dto.response.CeilingBatchResultResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.CeilingCheckResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.CeilingEntryPageResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.CeilingEntryResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.CeilingLimitsResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.CeilingMrpCheckPageResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.CeilingMrpSummaryResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.CeilingOptionsResponse;
import com.setupsworks.marunthagam.modules.compliance.mapper.CeilingPriceMapper;
import com.setupsworks.marunthagam.modules.compliance.repository.CeilingPriceRepository;
import com.setupsworks.marunthagam.modules.compliance.repository.CeilingPriceRepository.BatchFact;
import com.setupsworks.marunthagam.modules.compliance.repository.CeilingPriceSpecifications;
import com.setupsworks.marunthagam.modules.compliance.repository.ComplianceMedicineRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * NPPA / DPCO ceiling prices (/compliance/ceiling-prices, CMP-12). The controller checks the permission.
 *
 * <p>RULES NOT CONFIRMED (R-21, CALCULATIONS.md section 19; every point is the builder's, Prakalya to confirm): the
 * pharmacy types the prices in from an NPPA notification (number and date required), Marunthagam ships none; a ceiling is per
 * the medicine's pack, excluding GST, in the unit of the batch MRP; one medicine has at most one ceiling on any day; a
 * saved entry can only be ended, never edited or deleted; the check is advisory, nothing blocks a purchase or a sale.
 * Entries are audited; ending uses If-Match; creating accepts an Idempotency-Key.
 */
@Service
public class CeilingPriceService {

    /** The check only advises today; wiring warn / block waits for the confirmed rule. */
    public static final String MODE = "ADVISORY";
    private static final int PRICE_SCALE = 4;
    /** What the table's overlap trigger says. */
    private static final String OVERLAP_MESSAGE = "compliance_ceiling_price overlaps";
    private static final String START_CONSTRAINT = "uq_ceiling_price_start";

    private final CeilingPriceRepository prices;
    private final ComplianceMedicineRepository medicines;
    private final CeilingPriceMapper mapper;
    private final CatalogFacade catalog;
    private final CeilingProperties properties;
    private final AuditRecorder audit;
    /** The business day is India's, so a ceiling that ended yesterday is gone after midnight IST, not after midnight UTC. */
    private static final java.time.ZoneId BUSINESS_ZONE = java.time.ZoneId.of("Asia/Kolkata");

    private final Clock clock;

    CeilingPriceService(CeilingPriceRepository prices, ComplianceMedicineRepository medicines, CeilingPriceMapper mapper,
            CatalogFacade catalog, CeilingProperties properties, AuditRecorder audit, Clock clock) {
        this.prices = prices;
        this.medicines = medicines;
        this.mapper = mapper;
        this.catalog = catalog;
        this.properties = properties;
        this.audit = audit;
        this.clock = clock;
    }

    public record CeilingCreated(CeilingEntryResponse entry, boolean replayed) {
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public CeilingEntryPageResponse list(String q, Boolean active, UUID itemId, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String term = CeilingRules.tidy(q);
        if (term != null && term.length() < properties.searchMinChars()) {
            throw new MarunthagamException(ErrorKind.INVALID, "COMPLIANCE_CEILING_SEARCH_TOO_SHORT",
                    "Type at least " + properties.searchMinChars() + " characters to search.")
                    .setProperty("field", "q");
        }
        LocalDate today = today();
        Page<CeilingPrice> found = prices.findAll(CeilingPriceSpecifications.matching(tenantId, term, active, itemId, today),
                Paging.at(page, size));
        return new CeilingEntryPageResponse(found.getContent().stream().map(p -> response(p, today)).toList(), page, size,
                found.getTotalElements(), found.getTotalPages(), mapper.toSummary(prices.counts(tenantId, today)));
    }

    @Transactional(readOnly = true)
    public CeilingOptionsResponse options() {
        return new CeilingOptionsResponse(MODE, new CeilingLimitsResponse(100, 300, properties.maxPrice().toPlainString(),
                properties.earliestDate(), properties.maxFutureDays(), properties.searchMinChars()));
    }

    /** The entry in force for the medicine on the date (default today), or none. Billing and purchase call this later. */
    @Transactional(readOnly = true)
    public CeilingCheckResponse check(UUID itemId, LocalDate date) {
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate on = date == null ? today() : date;
        return new CeilingCheckResponse(itemId, on, prices.effective(tenantId, List.of(itemId), on).stream()
                .findFirst().map(p -> response(p, today())).orElse(null));
    }

    /**
     * The "MRP check results": each batch in stock of a medicine whose ceiling is in force today, compared with it.
     * Filtered by branch and by result; the counts in the summary are for the branch filter, before the result filter.
     */
    @Transactional(readOnly = true)
    public CeilingMrpCheckPageResponse mrpCheck(UUID branchId, String status, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        Result wanted = null;
        if (status != null && !status.isBlank()) {
            try {
                wanted = Result.valueOf(status.trim());
            } catch (IllegalArgumentException e) {
                throw new MarunthagamException(ErrorKind.INVALID, "COMMON_VALIDATION_FAILED",
                        "Choose OVER, WITHIN or NO_RATE.").setProperty("field", "status");
            }
        }
        LocalDate today = today();
        List<CeilingBatchResultResponse> all = prices.batchFacts(tenantId, today, branchId == null,
                branchId == null ? tenantId : branchId).stream().map(this::result).toList();
        long over = all.stream().filter(r -> r.result().equals(Result.OVER.name())).count();
        long within = all.stream().filter(r -> r.result().equals(Result.WITHIN.name())).count();
        long noRate = all.stream().filter(r -> r.result().equals(Result.NO_RATE.name())).count();
        String name = wanted == null ? null : wanted.name();
        List<CeilingBatchResultResponse> filtered = all.stream().filter(r -> name == null || r.result().equals(name)).toList();
        long from = Math.min((long) page * size, filtered.size());
        long to = Math.min(from + size, filtered.size());
        return new CeilingMrpCheckPageResponse(MODE, today, filtered.subList((int) from, (int) to), page, size, filtered.size(),
                totalPages(filtered.size(), size), new CeilingMrpSummaryResponse(over, within, noRate));
    }

    // ------------------------------------------------------------------ writes

    @Transactional
    public CeilingCreated create(NewCeilingPriceRequest request, UUID idempotencyKey) {
        BigDecimal typed = parsePrice(request.ceilingPrice());
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = today();
        if (idempotencyKey != null) {
            prices.lock("compliance-ceiling-price:" + tenantId + ":" + idempotencyKey);
            CeilingPrice earlier = prices.findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return replay(earlier, request, typed, today);
            }
        }
        BigDecimal price = price(typed);
        String notificationNo = CeilingRules.tidy(request.notificationNo());
        dates(request.validFrom(), request.notificationDate(), today);
        if (catalog.findItem(request.itemId()).isEmpty()) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "COMPLIANCE_CEILING_ITEM_NOT_FOUND",
                    "This medicine doesn't exist.").setProperty("field", "itemId");
        }
        if (prices.appliesFrom(tenantId, request.itemId(), request.validFrom())) {
            throw overlap();
        }
        CeilingPrice saved = save(new CeilingPrice(tenantId, medicines.getReferenceById(request.itemId()), price,
                request.validFrom(), notificationNo, request.notificationDate(), CeilingRules.tidy(request.note()),
                idempotencyKey, userId(), clock.instant()));
        CeilingEntryResponse entry = response(saved, today);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.CEILING_PRICE, saved.getId(),
                "Recorded a ceiling price for " + entry.itemName() + " (notification " + notificationNo + ")")
                .after(auditValues(entry)));
        return new CeilingCreated(entry, false);
    }

    /** Sets the end date of an entry that is still open-ended. The only change a saved entry allows. */
    @Transactional
    public CeilingEntryResponse end(UUID id, EndCeilingRequest request, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate validTo = request.validTo();
        CeilingPrice current = prices.findForUpdate(tenantId, id).orElseThrow(CeilingPriceService::notFound);
        if (current.getValidTo() != null) {
            // Said before the version check: an entry someone else just ended is "already ended", not "changed".
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMPLIANCE_CEILING_ALREADY_ENDED",
                    "This ceiling price has already ended.");
        }
        if (current.getVersion() != version) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        if (validTo == null || validTo.isBefore(current.getValidFrom())) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "COMPLIANCE_CEILING_END_DATE_INVALID",
                    "The end date can't be before the start date (" + current.getValidFrom() + ").")
                    .setProperty("field", "validTo");
        }
        if (validTo.isAfter(today().plusDays(properties.maxFutureDays()))) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "COMPLIANCE_CEILING_END_DATE_INVALID",
                    "The end date is too far ahead.").setProperty("field", "validTo");
        }
        current.end(validTo, userId(), clock.instant());
        CeilingEntryResponse entry = response(save(current), today());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CEILING_PRICE, id,
                "Ended the ceiling price for " + entry.itemName() + " on " + validTo)
                .before(Map.of("validTo", "open-ended")).after(Map.of("validTo", validTo.toString())));
        return entry;
    }

    // ------------------------------------------------------------------ rules

    /** The price as typed: decimal text. Anything else (letters, exponent, thousands separators) is 422 PRICE_INVALID. */
    private static BigDecimal parsePrice(String text) {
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

    private CeilingCreated replay(CeilingPrice earlier, NewCeilingPriceRequest request, BigDecimal price, LocalDate today) {
        if (!earlier.getItem().getId().equals(request.itemId()) || earlier.getPrice().compareTo(price) != 0
                || !earlier.getValidFrom().equals(request.validFrom())) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "COMMON_IDEMPOTENCY_MISMATCH",
                    "This request key was already used for a different ceiling price.");
        }
        return new CeilingCreated(response(earlier, today), true);
    }

    /** Writes at once, so an entry another save made between the check and this one is answered here. */
    private CeilingPrice save(CeilingPrice price) {
        try {
            return prices.saveAndFlush(price);
        } catch (DataIntegrityViolationException e) {
            String cause = String.valueOf(e.getMostSpecificCause().getMessage());
            if (cause.contains(OVERLAP_MESSAGE) || cause.contains(START_CONSTRAINT)) {
                throw overlap();
            }
            throw e;
        }
    }

    // ------------------------------------------------------------------ views

    private CeilingBatchResultResponse result(BatchFact batch) {
        return mapper.toResult(batch, CeilingRules.check(batch.getMrp(), batch.getGstRate(), batch.getCeilingPrice()));
    }

    private CeilingEntryResponse response(CeilingPrice p, LocalDate today) {
        String status = p.getValidFrom().isAfter(today) ? "UPCOMING"
                : p.getValidTo() != null && p.getValidTo().isBefore(today) ? "ENDED" : "ACTIVE";
        return mapper.toResponse(p, status);
    }

    private static Map<String, Object> auditValues(CeilingEntryResponse e) {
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

    private static UUID userId() {
        return TenantContext.userId().orElse(null);
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(BUSINESS_ZONE));
    }

    private static int totalPages(long total, int size) {
        return (int) ((total + size - 1) / size);
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "COMPLIANCE_CEILING_NOT_FOUND",
                "This ceiling price doesn't exist.");
    }

    private static MarunthagamException overlap() {
        return new MarunthagamException(ErrorKind.CONFLICT, "COMPLIANCE_CEILING_OVERLAP",
                "This medicine already has a ceiling price for these dates. End the current entry first.")
                .setProperty("field", "validFrom");
    }

    private static MarunthagamException priceInvalid(String message) {
        return new MarunthagamException(ErrorKind.RULE_VIOLATION, "COMPLIANCE_CEILING_PRICE_INVALID", message)
                .setProperty("field", "ceilingPrice");
    }

    private static MarunthagamException dateInvalid(String field, String message) {
        return new MarunthagamException(ErrorKind.RULE_VIOLATION, "COMPLIANCE_CEILING_DATE_INVALID", message)
                .setProperty("field", field);
    }
}
