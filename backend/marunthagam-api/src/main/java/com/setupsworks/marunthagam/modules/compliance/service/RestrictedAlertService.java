package com.setupsworks.marunthagam.modules.compliance.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade.RestrictedItem;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade.ScheduleRule;
import com.setupsworks.marunthagam.modules.compliance.domain.BannedDrug;
import com.setupsworks.marunthagam.modules.compliance.domain.CeilingPrice;
import com.setupsworks.marunthagam.modules.compliance.domain.RestrictedAlertRules;
import com.setupsworks.marunthagam.modules.compliance.domain.RestrictedAlertRules.Recorded;
import com.setupsworks.marunthagam.modules.compliance.domain.RestrictedAlertRules.Warning;
import com.setupsworks.marunthagam.modules.compliance.repository.BannedDrugRepository;
import com.setupsworks.marunthagam.modules.compliance.repository.CeilingPriceRepository;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Restricted medicine alerts (/compliance/alerts, CMP-09): for each restricted medicine, the warnings and steps counter
 * billing will show. Read only; needs {@code compliance.alerts.view}. Everything comes from what the pharmacy recorded
 * (Drug classification through {@code catalog::api}, the banned / recalled list from this module); an unrecorded choice
 * is "not confirmed". Billing does not exist yet, so nothing is shown or blocked at the sale: {@link #check} is the
 * advisory seam it will call.
 */
@Service
public class RestrictedAlertService {

    static final String VIEW = "compliance.alerts.view";
    public static final String MODE_ADVISORY = "ADVISORY";

    private final CatalogFacade catalog;
    private final BannedDrugRepository banned;
    private final CeilingPriceRepository ceilings;
    private final RestrictedAlertProperties props;
    private final PermissionChecker permissions;
    /** The business day is India's, so a ceiling that ended yesterday is gone after midnight IST, not after midnight UTC. */
    private static final java.time.ZoneId BUSINESS_ZONE = java.time.ZoneId.of("Asia/Kolkata");

    private final Clock clock;

    RestrictedAlertService(CatalogFacade catalog, BannedDrugRepository banned, CeilingPriceRepository ceilings,
            RestrictedAlertProperties props, PermissionChecker permissions, Clock clock) {
        this.catalog = catalog;
        this.banned = banned;
        this.ceilings = ceilings;
        this.clock = clock;
        this.props = props;
        this.permissions = permissions;
    }

    public record RestrictedAlertWarning(String key, String status, Integer years, String text) {
    }

    /** An ACTIVE banned or recalled entry linked to the medicine ({@code batchNo} null = every batch). */
    public record RestrictedAlertBanned(boolean active, String kind, String title, String batchNo, String referenceNo,
            int entryCount) {
    }

    /** The NPPA ceiling price in force today for the medicine, as the pharmacy recorded it (4 decimals as text). */
    public record RestrictedAlertCeiling(String ceilingPrice, LocalDate validFrom, LocalDate validTo,
            String notificationNo) {
    }

    public record RestrictedAlertRow(UUID itemId, String name, String genericName, String dosageForm, String packLabel,
            String scheduleCode, String scheduleLabel, boolean restricted, Boolean rxRequired,
            List<RestrictedAlertWarning> warnings, RestrictedAlertBanned banned, RestrictedAlertCeiling ceiling,
            String source) {
    }

    public record RestrictedAlertSummary(long restrictedMedicines, long withBannedMatch, long withUnconfirmedRules) {
    }

    public record RestrictedAlertPage(List<RestrictedAlertRow> items, int page, int size, long totalItems,
            int totalPages, RestrictedAlertSummary summary) {
    }

    public record RestrictedAlertSchedule(String code, String label, String status) {
    }

    public record RestrictedAlertLimits(int minSearchLength, int defaultPageSize, int maxPageSize) {
    }

    public record RestrictedAlertOptions(List<RestrictedAlertSchedule> schedules, RestrictedAlertLimits limits,
            String mode) {
    }

    public record RestrictedAlertCheck(UUID itemId, String mode, RestrictedAlertRow alert) {
    }

    public record Filters(String q, String schedule, Boolean onlyBanned) {
    }

    @Transactional(readOnly = true)
    public RestrictedAlertPage list(Filters f, Integer page, Integer size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        int pageNo = page == null ? 0 : page;
        int pageSize = size == null ? props.defaultPageSize() : size;
        if (pageNo < 0 || pageSize < 1 || pageSize > props.maxPageSize()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMMON_VALIDATION_FAILED",
                    "Choose a page size from 1 to " + props.maxPageSize() + ".").setProperty("field", "size");
        }
        String q = tidy(f.q());
        if (q != null && q.length() < props.minSearchLength()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMPLIANCE_ALERT_SEARCH_TOO_SHORT",
                    "Type at least " + props.minSearchLength() + " characters to search.").setProperty("field", "q");
        }
        List<ScheduleRule> rules = catalog.scheduleRules();
        String schedule = null;
        if (f.schedule() != null && !f.schedule().isBlank()) {
            String wanted = f.schedule().strip();
            schedule = rules.stream().map(ScheduleRule::code).filter(c -> c.equalsIgnoreCase(wanted)).findFirst()
                    .orElseThrow(() -> new MarunthagamException(HttpStatus.BAD_REQUEST, "COMPLIANCE_ALERT_SCHEDULE_INVALID",
                            "Choose a drug schedule from the list.").setProperty("field", "schedule"));
        }
        List<UUID> bannedIds = banned.activeItemIds(tenantId);
        List<UUID> only = Boolean.TRUE.equals(f.onlyBanned()) ? bannedIds : null;
        long offset = (long) pageNo * pageSize; // long: page * size from the query string must not wrap
        var rows = catalog.restrictedItems(q == null ? null : q.toLowerCase(Locale.ROOT), schedule, only,
                (int) Math.min(offset, Integer.MAX_VALUE), pageSize);
        Map<String, ScheduleRule> byCode = rules.stream().collect(Collectors.toMap(ScheduleRule::code, r -> r));
        Map<UUID, List<BannedDrug>> matches = bannedFor(tenantId, rows.items().stream().map(RestrictedItem::id).toList());
        Map<UUID, CeilingPrice> caps = caps(tenantId,
                rows.items().stream().map(RestrictedItem::id).toList(), today());
        List<RestrictedAlertRow> items = rows.items().stream()
                .map(i -> alert(i, byCode.get(i.scheduleCode()), matches.get(i.id()), caps.get(i.id()))).toList();
        int totalPages = (int) ((rows.total() + pageSize - 1) / pageSize);
        return new RestrictedAlertPage(items, pageNo, pageSize, rows.total(), totalPages, summary(byCode, bannedIds));
    }

    @Transactional(readOnly = true)
    public RestrictedAlertOptions options() {
        permissions.require(VIEW);
        List<RestrictedAlertSchedule> schedules = catalog.scheduleRules().stream()
                .map(r -> new RestrictedAlertSchedule(r.code(), r.label(), recordedStatus(r))).toList();
        return new RestrictedAlertOptions(schedules,
                new RestrictedAlertLimits(props.minSearchLength(), props.defaultPageSize(), props.maxPageSize()),
                MODE_ADVISORY);
    }

    /** What billing will ask for one medicine. Advisory only: nothing refuses a sale on it yet. */
    @Transactional(readOnly = true)
    public RestrictedAlertCheck check(UUID itemId) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        RestrictedItem item = catalog.classifiedItem(itemId).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "COMPLIANCE_ALERT_ITEM_NOT_FOUND", "We couldn't find that medicine."));
        ScheduleRule rule = item.scheduleCode() == null ? null : catalog.scheduleRules().stream()
                .filter(r -> r.code().equals(item.scheduleCode())).findFirst().orElse(null);
        List<BannedDrug> match = bannedFor(tenantId, List.of(item.id())).get(item.id());
        return new RestrictedAlertCheck(item.id(), MODE_ADVISORY,
                alert(item, rule, match, caps(tenantId, List.of(item.id()), today()).get(item.id())));
    }

    /**
     * The same alert for many medicines at once, for the facade counter billing calls: no permission of its own (a
     * cashier does not hold the alerts permission), the tenant is the token's, unknown or other-tenant medicines are
     * left out. One batch of reads, not one per medicine.
     */
    @Transactional(readOnly = true)
    public List<RestrictedAlertRow> alertsFor(java.util.Collection<UUID> itemIds) {
        UUID tenantId = TenantContext.requireTenantId();
        Map<String, ScheduleRule> byCode = catalog.scheduleRules().stream()
                .collect(Collectors.toMap(ScheduleRule::code, r -> r));
        List<UUID> ids = itemIds.stream().distinct().toList();
        Map<UUID, List<BannedDrug>> matches = bannedFor(tenantId, ids);
        Map<UUID, CeilingPrice> caps = caps(tenantId, ids, today());
        List<RestrictedAlertRow> out = new java.util.ArrayList<>();
        for (UUID id : ids) {
            catalog.classifiedItem(id).ifPresent(i -> out
                    .add(alert(i, i.scheduleCode() == null ? null : byCode.get(i.scheduleCode()), matches.get(i.id()),
                            caps.get(i.id()))));
        }
        return out;
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(BUSINESS_ZONE));
    }

    private RestrictedAlertSummary summary(Map<String, ScheduleRule> byCode, List<UUID> bannedIds) {
        long total = 0;
        long unconfirmed = 0;
        for (var g : catalog.restrictedGroups()) {
            total += g.itemCount();
            if (RestrictedAlertRules.anyNotConfirmed(
                    RestrictedAlertRules.warnings(g.rxRequired(), recorded(byCode.get(g.scheduleCode()))))) {
                unconfirmed += g.itemCount();
            }
        }
        return new RestrictedAlertSummary(total, catalog.countRestrictedAmong(bannedIds), unconfirmed);
    }

    /** The ceiling in force on the day for each medicine that has one. */
    private Map<UUID, CeilingPrice> caps(UUID tenantId, List<UUID> ids, LocalDate day) {
        return ceilings.effective(tenantId, ids, day).stream().collect(Collectors.toMap(c -> c.getItem().getId(), c -> c));
    }

    private Map<UUID, List<BannedDrug>> bannedFor(UUID tenantId, List<UUID> ids) {
        Map<UUID, List<BannedDrug>> byItem = new HashMap<>();
        for (BannedDrug r : banned.activeForItems(tenantId, ids)) {
            byItem.computeIfAbsent(r.getItem().getId(), k -> new java.util.ArrayList<>()).add(r);
        }
        return byItem;
    }

    private static RestrictedAlertRow alert(RestrictedItem i, ScheduleRule rule, List<BannedDrug> matches,
            CeilingPrice cap) {
        List<Warning> w = i.restricted() ? RestrictedAlertRules.warnings(i.rxRequired(), recorded(rule)) : List.of();
        RestrictedAlertBanned b = null;
        if (matches != null && !matches.isEmpty()) {
            BannedDrug first = matches.get(0); // newest notice first
            b = new RestrictedAlertBanned(true, first.getKind().name(), first.getTitle(), first.getBatchNo(),
                    first.getReferenceNo(),
                    matches.size());
        }
        RestrictedAlertCeiling c = cap == null ? null : new RestrictedAlertCeiling(
                cap.getPrice().setScale(4, java.math.RoundingMode.UNNECESSARY).toPlainString(), cap.getValidFrom(),
                cap.getValidTo(), cap.getNotificationNo());
        return new RestrictedAlertRow(i.id(), i.name(), i.genericName(), i.dosageForm(), i.packLabel(),
                i.scheduleCode(), rule == null ? i.scheduleCode() : rule.label(), i.restricted(), i.rxRequired(),
                w.stream().map(x -> new RestrictedAlertWarning(x.key(), x.status().name(), x.years(), x.text()))
                        .toList(),
                b, c, rule == null ? null : rule.source());
    }

    private static Recorded recorded(ScheduleRule r) {
        return r == null ? null : new Recorded(r.rxRequired(), r.registerRequired(), r.retentionYears());
    }

    /** RECORDED = all three choices recorded, PARTLY_RECORDED = some, NOT_CONFIRMED = none. */
    private static String recordedStatus(ScheduleRule r) {
        int n = (r.rxRequired() == null ? 0 : 1) + (r.registerRequired() == null ? 0 : 1)
                + (r.retentionYears() == null ? 0 : 1);
        return n == 3 ? "RECORDED" : n == 0 ? "NOT_CONFIRMED" : "PARTLY_RECORDED";
    }

    private static String tidy(String s) {
        if (s == null) {
            return null;
        }
        String t = s.strip().replaceAll("\\s+", " ");
        return t.isEmpty() ? null : t;
    }
}
