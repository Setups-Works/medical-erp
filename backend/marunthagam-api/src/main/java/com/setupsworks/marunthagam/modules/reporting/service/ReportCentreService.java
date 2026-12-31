package com.setupsworks.marunthagam.modules.reporting.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.reporting.repository.ReportCentreStore;
import com.setupsworks.marunthagam.modules.reporting.repository.ReportCentreStore.Recent;
import com.setupsworks.marunthagam.modules.reporting.repository.ReportCentreStore.ReportType;
import com.setupsworks.marunthagam.modules.reporting.repository.ReportCentreStore.SavedFilter;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Reports centre (RPT-13): the reports this person may open, their favourites, the reports they opened lately and
 * their saved filters. Everyone signed in may use it; each report is shown only when the person holds the permission
 * the report names (never a role), and a report they may not open is "unknown" to every write. Favourites, recent
 * reports and saved filters are personal: tenant and person come from the token, so another person's are simply not
 * found, and they are not audited (see AgentGuardsTest NOT_AUDITED).
 */
@Service
public class ReportCentreService {

    static final int RECENT_KEEP = 8;
    static final int FILTERS_PER_REPORT = 20;
    static final int NAME_MIN = 2;
    static final int NAME_MAX = 60;
    static final int SEARCH_MIN = 2;
    static final int SEARCH_MAX = 100;

    private final ReportCentreStore store;
    private final PermissionChecker permissions;
    private final Clock clock;

    ReportCentreService(ReportCentreStore store, PermissionChecker permissions, Clock clock) {
        this.store = store;
        this.permissions = permissions;
        this.clock = clock;
    }

    @Schema(name = "ReportCentreReport")
    public record Report(String code, String group, String label, String description, String route,
            boolean supportsDateRange, boolean supportsSearch, boolean favourite) {
    }

    @Schema(name = "ReportCentreRecent")
    public record RecentReport(String code, Instant openedAt) {
    }

    @Schema(name = "ReportCentreFilter")
    public record Filter(UUID id, String reportCode, String name, LocalDate from, LocalDate to, String search) {
    }

    @Schema(name = "ReportCentre")
    public record Centre(List<Report> reports, List<RecentReport> recent, List<Filter> filters, int nameMax,
            int searchMax, int filtersPerReport) {
    }

    @Transactional(readOnly = true)
    public Centre centre() {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = requireUser();
        Map<String, ReportType> visible = visible();
        var favourites = store.favourites(tenantId, userId);
        List<Report> reports = visible.values().stream().map(t -> new Report(t.code(), t.group(), t.label(),
                t.description(), t.route(), t.dateRange(), t.search(), favourites.contains(t.code()))).toList();
        List<RecentReport> recent = store.recent(tenantId, userId).stream().filter(r -> visible.containsKey(r.code()))
                .limit(RECENT_KEEP).map((Recent r) -> new RecentReport(r.code(), r.openedAt())).toList();
        List<Filter> filters = store.filters(tenantId, userId).stream().filter(f -> visible.containsKey(f.reportCode()))
                .map(f -> new Filter(f.id(), f.reportCode(), f.name(), f.from(), f.to(), f.search())).toList();
        return new Centre(reports, recent, filters, NAME_MAX, SEARCH_MAX, FILTERS_PER_REPORT);
    }

    /** Marks or unmarks a favourite. Repeating it changes nothing. */
    @Transactional
    public void favourite(String code, boolean on) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = requireUser();
        reportFor(code);
        if (on) {
            store.addFavourite(tenantId, userId, code, clock.instant());
        } else {
            store.removeFavourite(tenantId, userId, code);
        }
    }

    /** Notes that the person opened the report now (the report screens call this when they open). */
    @Transactional
    public void opened(String code) {
        reportFor(code);
        store.touchRecent(TenantContext.requireTenantId(), requireUser(), code, clock.instant(), RECENT_KEEP);
    }

    /**
     * Saves a filter for one report. Only what the report reads may be set (its date range, its search); at least one
     * thing must be set; the name is 2 to 60 characters and unique per person and report; 20 per report.
     */
    @Transactional
    public Filter saveFilter(String code, String name, LocalDate from, LocalDate to, String search) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = requireUser();
        ReportType type = reportFor(code);
        String n = name == null ? "" : name.trim();
        if (n.length() < NAME_MIN || n.length() > NAME_MAX) {
            throw invalid("REPORTING_FILTER_NAME_INVALID", "Enter a name of " + NAME_MIN + " to " + NAME_MAX
                    + " characters.");
        }
        String s = search == null || search.isBlank() ? null : search.trim();
        if (s != null && (s.length() < SEARCH_MIN || s.length() > SEARCH_MAX)) {
            throw invalid("REPORTING_FILTER_SEARCH_INVALID", "Search with " + SEARCH_MIN + " to " + SEARCH_MAX
                    + " characters.");
        }
        if ((from != null || to != null) && !type.dateRange()) {
            throw invalid("REPORTING_FILTER_NOT_SUPPORTED", "This report can't be filtered by dates.");
        }
        if (s != null && !type.search()) {
            throw invalid("REPORTING_FILTER_NOT_SUPPORTED", "This report can't be filtered by a search.");
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw invalid("REPORTING_RANGE_INVALID", "The start date can't be after the end date.");
        }
        if (from == null && to == null && s == null) {
            throw invalid("REPORTING_FILTER_EMPTY", "Choose at least one thing to filter by.");
        }
        if (store.nameTaken(tenantId, userId, code, n)) {
            throw taken();
        }
        if (store.countFilters(tenantId, userId, code) >= FILTERS_PER_REPORT) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "REPORTING_FILTER_LIMIT", "You can save up to "
                    + FILTERS_PER_REPORT + " filters for one report. Delete one first.");
        }
        UUID id;
        try {
            id = store.insertFilter(tenantId, userId, code, n, from, to, s, clock.instant());
        } catch (DataIntegrityViolationException e) {
            throw taken(); // two saves of the same name at once: the unique index let only one through
        }
        SavedFilter saved = store.filter(tenantId, userId, id).orElseThrow();
        return new Filter(saved.id(), saved.reportCode(), saved.name(), saved.from(), saved.to(), saved.search());
    }

    @Transactional
    public void deleteFilter(UUID id) {
        if (!store.deleteFilter(TenantContext.requireTenantId(), requireUser(), id)) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "REPORTING_FILTER_NOT_FOUND",
                    "We couldn't find this saved filter.");
        }
    }

    /** The reports this person may open, in catalogue order. */
    private Map<String, ReportType> visible() {
        return store.types().stream().filter(t -> permissions.has(t.permission()))
                .collect(Collectors.toMap(ReportType::code, Function.identity(), (a, b) -> a,
                        java.util.LinkedHashMap::new));
    }

    /** A report the person may open; anything else (unknown code, no permission) is the same 404. */
    private ReportType reportFor(String code) {
        ReportType t = visible().get(code);
        if (t == null) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "REPORTING_REPORT_UNKNOWN", "This report doesn't exist.");
        }
        return t;
    }

    private static UUID requireUser() {
        return TenantContext.userId().orElseThrow(() -> new MarunthagamException(HttpStatus.UNAUTHORIZED,
                "COMMON_UNAUTHENTICATED", "Please sign in."));
    }

    private static MarunthagamException invalid(String code, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message);
    }

    private static MarunthagamException taken() {
        return new MarunthagamException(HttpStatus.CONFLICT, "REPORTING_FILTER_NAME_TAKEN",
                "You already saved a filter with this name for this report.");
    }
}
