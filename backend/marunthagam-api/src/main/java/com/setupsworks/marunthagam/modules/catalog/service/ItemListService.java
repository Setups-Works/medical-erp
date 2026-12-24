package com.setupsworks.marunthagam.modules.catalog.service;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemQueries;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Medicine list (/masters/items, CAT-01): search by name, brand, generic name, composition or code, filters for
 * manufacturer, dosage form, schedule and status, server paging. Read-only; needs {@code catalog.item.view}.
 */
@Service
public class ItemListService {

    public static final String VIEW = "catalog.item.view";
    static final int MIN_SEARCH = 2;

    private final ItemQueries queries;
    private final PermissionChecker permissions;

    ItemListService(ItemQueries queries, PermissionChecker permissions) {
        this.queries = queries;
        this.permissions = permissions;
    }

    public enum StatusFilter { ACTIVE, INACTIVE, ALL }

    public record ManufacturerOption(UUID id, String name) {
    }

    public record ScheduleOption(String code, String label) {
    }

    /** Filter lists from the API (rule 13): manufacturers and dosage forms in use, and the schedule list. */
    public record ItemListOptions(List<ManufacturerOption> manufacturers, List<String> dosageForms,
            List<ScheduleOption> schedules) {
    }

    /**
     * One medicine in the list. {@code packQuantity} is a decimal string (loose units can be fractional).
     * {@code schedule} / {@code rxRequired} are null until a pharmacist confirms them. {@code discontinued} is the
     * CAT-28 flag (the medicine stays active and listed; the screen shows a badge).
     */
    public record ItemSummary(UUID id, String code, String name, String brand, String genericName,
            String composition, UUID manufacturerId, String manufacturerName, String dosageForm, String packType,
            String packQuantity, String packLabel, String schedule, String scheduleLabel, Boolean rxRequired,
            String hsnCode, String source, boolean active, boolean discontinued, Instant updatedAt) {
    }

    /** API_GUIDELINES.md page envelope. */
    public record ItemPage(List<ItemSummary> items, int page, int size, long totalItems, int totalPages) {
    }

    public record Query(String q, UUID manufacturerId, String dosageForm, String schedule, StatusFilter status,
            int page, int size) {
    }

    @Transactional(readOnly = true)
    public ItemListOptions options() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return new ItemListOptions(
                queries.manufacturersInUse(tenantId).stream().map(m -> new ManufacturerOption(m.id(), m.name()))
                        .toList(),
                queries.dosageFormsInUse(tenantId),
                queries.schedules().stream().map(s -> new ScheduleOption(s[0], s[1])).toList());
    }

    @Transactional(readOnly = true)
    public ItemPage list(Query q) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        ItemQueries.Filter filter = filter(tenantId, q.q(), q.manufacturerId(), q.dosageForm(), q.schedule(),
                q.status());
        List<String[]> schedules = queries.schedules();
        long total = queries.count(filter);
        // long maths: page * size from the query string must not wrap; past the end is simply empty.
        long offset = (long) q.page() * q.size();
        List<ItemQueries.Row> rows = offset >= total ? List.of() : queries.page(filter, (int) offset, q.size());
        List<ItemSummary> items = rows.stream().map(r -> summary(r, schedules)).toList();
        int totalPages = (int) ((total + q.size() - 1) / q.size());
        return new ItemPage(items, q.page(), q.size(), total, totalPages);
    }

    /** The same filter from a list {@link Query}; the master bulk update (PLT-25) uses it so both refuse the same input. */
    public ItemQueries.Filter filter(UUID tenantId, Query q) {
        return filter(tenantId, q.q(), q.manufacturerId(), q.dosageForm(), q.schedule(), q.status());
    }

    /**
     * Turns the list's query-string values into the query filter and refuses a bad one (400). Shared with the
     * Medicine export, so a file always holds exactly what the filtered list shows.
     */
    ItemQueries.Filter filter(UUID tenantId, String text, UUID manufacturerId, String dosageFormText, String scheduleText,
            StatusFilter status) {
        String search = text == null ? null : text.trim().replaceAll("\\s+", " ");
        if (search != null && search.isEmpty()) {
            search = null;
        }
        if (search != null && search.length() < MIN_SEARCH) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "CATALOG_SEARCH_TOO_SHORT",
                    "Type at least " + MIN_SEARCH + " letters to search.");
        }
        List<String[]> schedules = queries.schedules();
        String schedule = scheduleText == null || scheduleText.isBlank() ? null
                : scheduleText.trim().toUpperCase(Locale.ROOT);
        if (schedule != null && !ItemQueries.NO_SCHEDULE.equals(schedule)
                && schedules.stream().noneMatch(s -> s[0].equals(schedule))) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "CATALOG_SCHEDULE_UNKNOWN",
                    "Choose a schedule from the list.");
        }
        Boolean active = switch (status) {
            case ACTIVE -> Boolean.TRUE;
            case INACTIVE -> Boolean.FALSE;
            case ALL -> null;
        };
        String dosageForm = dosageFormText == null || dosageFormText.isBlank() ? null : dosageFormText.trim();
        return new ItemQueries.Filter(tenantId, search, manufacturerId, dosageForm, schedule, active);
    }

    /** The search text tidied (spaces collapsed), null when empty; under 2 letters is 400 CATALOG_SEARCH_TOO_SHORT. */
    static String searchText(String q) {
        String search = q == null ? null : q.trim().replaceAll("\\s+", " ");
        if (search != null && search.isEmpty()) {
            return null;
        }
        if (search != null && search.length() < MIN_SEARCH) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "CATALOG_SEARCH_TOO_SHORT",
                    "Type at least " + MIN_SEARCH + " letters to search.");
        }
        return search;
    }

    private static ItemSummary summary(ItemQueries.Row r, List<String[]> schedules) {
        String label = r.schedule() == null ? null : schedules.stream().filter(s -> s[0].equals(r.schedule()))
                .map(s -> s[1]).findFirst().orElse(r.schedule());
        String qty = r.packQuantity() == null ? null : r.packQuantity().stripTrailingZeros().toPlainString();
        return new ItemSummary(r.id(), r.code(), r.name(), r.brand(), r.genericName(), r.composition(),
                r.manufacturerId(), r.manufacturerName(), r.dosageForm(), r.packType(), qty, r.packLabel(),
                r.schedule(), label, r.rxRequired(), r.hsnCode(), r.source(), r.active(), r.discontinued(),
                r.updatedAt());
    }
}
