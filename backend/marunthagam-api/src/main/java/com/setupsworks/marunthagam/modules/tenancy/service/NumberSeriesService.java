package com.setupsworks.marunthagam.modules.tenancy.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.approval.api.ApprovalGate;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchFiscalYear;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.modules.tenancy.repository.BranchCloseStore;
import com.setupsworks.marunthagam.modules.tenancy.repository.NumberSeriesStore;
import com.setupsworks.marunthagam.modules.tenancy.repository.NumberSeriesStore.Values;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Document number series (/admin/number-series, PLT-05) and the allocator other modules call
 * ({@link NumberSeriesFacade}). A series is "{prefix}/{FY yy-yy}/{zero-padded sequence}" for one branch, document type
 * and financial year. Everything needs {@code tenancy.numbering.manage} (the page is for the owner).
 *
 * <p>Rules (GST Rule 46 for the 16 characters; the rest are this task's own, for Prakalya to confirm): the number is
 * never longer than 16 characters for any document type; prefix and padding can change only until the first number is
 * issued; the next value can be raised, never lowered; a series is made inactive, never deleted; branch, type and year
 * are fixed once created. Document types come from the {@code document_type} option list, not from code.
 */
@Service
public class NumberSeriesService implements NumberSeriesFacade {

    public static final String MANAGE = "tenancy.numbering.manage";
    static final String DOC_TYPE_LIST = "document_type";
    /** "yy-yy" in the middle of the number, with its two slashes: the part of the 16 that isn't prefix or digits. */
    static final int FIXED_LENGTH = 1 + 5 + 1;
    /** The GST Rule 46 limit (R-04); mirrored by the database check ck_number_series_length. */
    static final int MAX_LENGTH = 16;

    private final NumberSeriesStore store;
    private final BranchCloseStore closing;
    private final LookupLists lookups;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;
    private final ApprovalGate approvals;
    private final BranchFiscalYear years;
    private final DeviceSeriesProperties deviceSeries;

    NumberSeriesService(NumberSeriesStore store, BranchCloseStore closing, LookupLists lookups, PermissionChecker permissions,
            AuditRecorder audit, Clock clock, ApprovalGate approvals,
            BranchFiscalYear years, DeviceSeriesProperties deviceSeries) {
        this.years = years;
        this.deviceSeries = deviceSeries;
        this.approvals = approvals;
        this.store = store;
        this.closing = closing;
        this.lookups = lookups;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    public record NumberSeries(UUID id, UUID branchId, String branchName, String docType, String docTypeLabel,
            UUID fyId, String fyLabel, UUID deviceId, String prefix, int padding, long nextValue, String preview,
            boolean active, boolean locked, Instant updatedAt, long version) {
    }

    /** API_GUIDELINES.md page envelope. */
    public record NumberSeriesPage(List<NumberSeries> items, int page, int size, long totalItems, int totalPages) {
    }

    public record NumberSeriesOptions(List<SeriesBranchOption> branches, List<SeriesFinancialYearOption> financialYears,
            List<SeriesDocumentTypeOption> documentTypes, int maxLength) {
    }

    public record SeriesBranchOption(UUID id, String name, String code) {
    }

    public record SeriesFinancialYearOption(UUID id, String label, LocalDate startDate, LocalDate endDate, String status) {
    }

    public record SeriesDocumentTypeOption(String code, String label) {
    }

    /** A new series; {@code startValue} null means 1. */
    public record NewSeries(UUID branchId, String docType, UUID fyId, String prefix, int padding, Long startValue) {
    }

    /** The whole set of editable values, as the client sent them. */
    public record SeriesChange(String prefix, int padding, long nextValue, boolean active, long version) {
    }

    // ---------------------------------------------------------------- the page

    @Transactional(readOnly = true)
    public NumberSeriesPage list(UUID branchId, String docType, UUID fyId, Boolean active, int page, int size) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        String type = docType == null || docType.isBlank() ? null : docType.trim().toUpperCase(Locale.ROOT);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        NumberSeriesStore.Page rows = store.page(tenantId, branchId, type, fyId, active,
                (int) Math.min(offset, Integer.MAX_VALUE), size);
        Map<String, String> labels = docTypeLabels();
        int totalPages = (int) ((rows.total() + size - 1) / size);
        return new NumberSeriesPage(rows.rows().stream().map(r -> view(r, labels)).toList(), page, size, rows.total(),
                totalPages);
    }

    @Transactional(readOnly = true)
    public NumberSeriesOptions options() {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        return new NumberSeriesOptions(
                store.branches(tenantId).stream().map(b -> new SeriesBranchOption(b.id(), b.name(), b.code())).toList(),
                store.financialYears(tenantId).stream()
                        .map(f -> new SeriesFinancialYearOption(f.id(), fyLabel(f.start(), f.end()), f.start(), f.end(),
                                f.status()))
                        .toList(),
                lookups.options(DOC_TYPE_LIST).stream().map(o -> new SeriesDocumentTypeOption(o.code(), o.label())).toList(),
                MAX_LENGTH);
    }

    @Transactional
    public NumberSeries create(NewSeries c) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        String docType = c.docType().trim().toUpperCase(Locale.ROOT);
        Values v = new Values(normalisePrefix(c.prefix()), c.padding(), c.startValue() == null ? 1 : c.startValue(),
                true);
        if (!store.branchExists(tenantId, c.branchId())) {
            throw badReference("branchId", "TENANCY_BRANCH_NOT_FOUND", "Choose one of your branches.");
        }
        if (store.financialYear(tenantId, c.fyId()).isEmpty()) {
            throw badReference("fyId", "TENANCY_FY_NOT_FOUND", "Choose one of your financial years.");
        }
        if (!lookups.contains(DOC_TYPE_LIST, docType)) {
            throw badReference("docType", "TENANCY_DOC_TYPE_UNKNOWN", "Choose a document type from the list.");
        }
        checkShape(v);
        if (store.scopeTaken(tenantId, c.branchId(), docType, c.fyId())) {
            throw exists();
        }
        if (store.prefixTaken(tenantId, v.prefix(), c.fyId(), null)) {
            throw prefixTaken();
        }
        approvals.requireSecondPerson("SETTING_SERIES", "ADD|" + c.branchId() + "|" + docType + "|" + c.fyId() + "|" + auditValues(v),
                "Add number series " + v.prefix() + " (" + docType + "), from " + v.nextValue());
        UUID id;
        try {
            id = store.insert(tenantId, c.branchId(), docType, c.fyId(), v, TenantContext.userId().orElse(null),
                    clock.instant());
        } catch (DuplicateKeyException e) {
            throw duplicate(e); // another save took it between the check and the insert
        }
        NumberSeries created = view(store.find(tenantId, id, false).orElseThrow(NumberSeriesService::notFound),
                docTypeLabels());
        Map<String, Object> after = auditValues(v);
        after.put("branch", created.branchName());
        after.put("docType", docType);
        after.put("financialYear", created.fyLabel());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.NUMBER_SERIES, id,
                "Added " + created.docTypeLabel().toLowerCase(Locale.ROOT) + " series " + v.prefix()).after(after));
        return created;
    }

    @Transactional
    public NumberSeries update(UUID id, SeriesChange c) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        NumberSeriesStore.Row current = store.find(tenantId, id, true).orElseThrow(NumberSeriesService::notFound);
        if (current.version() != c.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        Values old = current.values();
        Values next = new Values(normalisePrefix(c.prefix()), c.padding(), c.nextValue(), c.active());
        Map<String, Object> before = auditValues(old);
        Map<String, Object> after = auditValues(next);
        before.keySet().removeIf(k -> Objects.equals(before.get(k), after.get(k)));
        after.keySet().retainAll(before.keySet());
        Map<String, String> labels = docTypeLabels();
        if (before.isEmpty()) {
            return view(current, labels); // nothing changed: no new version, no audit entry
        }
        boolean shapeChanged = !old.prefix().equals(next.prefix()) || old.padding() != next.padding();
        if (current.issuedCount() > 0 && shapeChanged) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "TENANCY_NUMBER_SERIES_LOCKED",
                    "Numbers have already been issued from this series, so its prefix and digits can't change. "
                            + "Make it inactive and add a new series instead.");
        }
        if (next.nextValue() < old.nextValue()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "TENANCY_NUMBER_SERIES_NEXT_LOWER",
                    "The next number can only go up: numbers up to " + (old.nextValue() - 1) + " are already used.");
        }
        if (shapeChanged || next.nextValue() != old.nextValue()) {
            checkShape(next);
        }
        if (!old.prefix().equals(next.prefix()) && store.prefixTaken(tenantId, next.prefix(), current.fyId(), id)) {
            throw prefixTaken();
        }
        approvals.requireSecondPerson("SETTING_SERIES", "EDIT|" + id + "|" + c.version() + "|" + after,
                "Change number series " + old.prefix() + ": " + before + " to " + after);
        try {
            store.update(tenantId, id, next, TenantContext.userId().orElse(null), clock.instant());
        } catch (DuplicateKeyException e) {
            throw duplicate(e);
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.NUMBER_SERIES, id,
                "Changed number series " + next.prefix()).before(before).after(after));
        return view(store.find(tenantId, id, false).orElseThrow(NumberSeriesService::notFound), labels);
    }

    // ---------------------------------------------------------------- the allocator

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public IssuedNumber next(UUID branchId, String docType, UUID fyId, UUID deviceId) {
        UUID tenantId = TenantContext.requireTenantId();
        if (!closing.active(tenantId, branchId)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "TENANCY_BRANCH_SWITCHED_OFF",
                    "This branch is switched off, so it takes no new documents. The owner can switch it on in Branches.")
                    .setProperty("field", "branchId");
        }
        return store.take(tenantId, branchId, docType, fyId, deviceId, clock.instant())
                .map(t -> new IssuedNumber(t.id(), format(t.prefix(), t.fyStart(), t.fyEnd(), t.padding(), t.sequence()),
                        t.sequence()))
                .orElseThrow(() -> whyNotIssued(tenantId, branchId, docType, fyId, deviceId));
    }

    @Override
    @Transactional
    public List<DeviceSeries> forDevice(UUID branchId, UUID deviceId, java.util.Collection<String> docTypes, LocalDate from, LocalDate to) {
        UUID tenantId = TenantContext.requireTenantId();
        Map<UUID, BranchFiscalYear.YearRef> touching = new LinkedHashMap<>();
        java.util.stream.Stream.of(from, to).flatMap(d -> years.on(branchId, d).stream()).forEach(y -> touching.putIfAbsent(y.id(), y));
        List<DeviceSeries> out = new java.util.ArrayList<>();
        for (BranchFiscalYear.YearRef year : touching.values()) {
            for (String type : docTypes) {
                if (store.findScope(tenantId, branchId, type, year.id(), null).filter(Values::active).isEmpty()) {
                    continue;
                }
                store.findScope(tenantId, branchId, type, year.id(), deviceId)
                        .or(() -> addForDevice(tenantId, branchId, type, year.id(), deviceId))
                        .filter(v -> v.active() && v.nextValue() < Math.pow(10, v.padding()))
                        .ifPresent(v -> out.add(new DeviceSeries(type, year.startDate(), year.endDate(),
                                start(v.prefix(), year.startDate(), year.endDate()), v.padding(), v.nextValue())));
            }
        }
        return out;
    }

    /** Empty when no prefix is free: the computer's slips then stay without a number, as before. */
    private java.util.Optional<Values> addForDevice(UUID tenantId, UUID branchId, String type, UUID fyId, UUID deviceId) {
        String letters = deviceSeries.prefixes().get(type);
        if (letters == null) {
            return java.util.Optional.empty();
        }
        int longest = MAX_LENGTH - FIXED_LENGTH - deviceSeries.padding();
        for (int n = 1; (letters + n).length() <= longest; n++) {
            String prefix = letters + n;
            if (store.prefixTaken(tenantId, prefix, fyId, null)) {
                continue;
            }
            UUID id = store.insertForDevice(tenantId, branchId, type, fyId, deviceId, prefix, deviceSeries.padding(),
                    TenantContext.userId().orElse(null), clock.instant()).orElse(null);
            if (id != null) {
                audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.NUMBER_SERIES, id,
                        "Added series " + prefix + " for a computer's offline documents")
                        .after(auditValues(new Values(prefix, deviceSeries.padding(), 1, true))));
            }
            java.util.Optional<Values> now = store.findScope(tenantId, branchId, type, fyId, deviceId);
            if (now.isPresent()) {
                return now;
            }
        }
        return java.util.Optional.empty();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public IssuedNumber issued(UUID branchId, String docType, UUID fyId, UUID deviceId, String number) {
        UUID tenantId = TenantContext.requireTenantId();
        Values v = store.findScope(tenantId, branchId, docType, fyId, deviceId).orElseThrow(NumberSeriesService::notOfDevice);
        NumberSeriesStore.FyOption year = store.financialYear(tenantId, fyId).orElseThrow(NumberSeriesService::notOfDevice);
        String start = start(v.prefix(), year.start(), year.end());
        if (!number.startsWith(start) || !number.substring(start.length()).matches("[0-9]{" + v.padding() + "}")) {
            throw notOfDevice();
        }
        long sequence = Long.parseLong(number.substring(start.length()));
        if (sequence < 1) {
            throw notOfDevice();
        }
        UUID id = store.noteIssued(tenantId, branchId, docType, fyId, deviceId, sequence, clock.instant()).orElseThrow(NumberSeriesService::notOfDevice);
        return new IssuedNumber(id, number, sequence);
    }

    private static MarunthagamException notOfDevice() {
        return new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "TENANCY_DEVICE_NUMBER_INVALID",
                "The number on this document is not one of this computer's own.");
    }

    private MarunthagamException whyNotIssued(UUID tenantId, UUID branchId, String docType, UUID fyId, UUID deviceId) {
        Values s = store.findScope(tenantId, branchId, docType, fyId, deviceId).orElse(null);
        if (s == null) {
            return new MarunthagamException(HttpStatus.CONFLICT, "TENANCY_NUMBER_SERIES_MISSING",
                    "No number series is set up for this branch, document type and financial year. "
                            + "Ask the owner to add one under Number series.");
        }
        if (!s.active()) {
            return new MarunthagamException(HttpStatus.CONFLICT, "TENANCY_NUMBER_SERIES_INACTIVE",
                    "The number series for this document is inactive. Ask the owner to turn it on.");
        }
        return new MarunthagamException(HttpStatus.CONFLICT, "TENANCY_NUMBER_SERIES_EXHAUSTED",
                "The number series " + s.prefix() + " has used all its numbers. Ask the owner to add a new series.");
    }

    // ---------------------------------------------------------------- helpers

    /** {@code AM/26-27/000001}: prefix, the financial year's two-digit years, the zero-padded sequence. */
    static String format(String prefix, LocalDate fyStart, LocalDate fyEnd, int padding, long sequence) {
        return start(prefix, fyStart, fyEnd) + String.format("%0" + padding + "d", sequence);
    }

    private static String start(String prefix, LocalDate fyStart, LocalDate fyEnd) {
        return prefix + "/" + yy(fyStart) + "-" + yy(fyEnd) + "/";
    }

    /** "2026-27" for a year that starts in 2026 and ends in 2027. */
    static String fyLabel(LocalDate start, LocalDate end) {
        return start.getYear() + "-" + yy(end);
    }

    private static String yy(LocalDate d) {
        return String.format("%02d", d.getYear() % 100);
    }

    static String normalisePrefix(String prefix) {
        return prefix.trim().toUpperCase(Locale.ROOT);
    }

    /** The 16-character limit (Rule 46) and the room the padding leaves for the next value. */
    private void checkShape(Values v) {
        if (v.prefix().length() + FIXED_LENGTH + v.padding() > MAX_LENGTH) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TENANCY_NUMBER_SERIES_TOO_LONG",
                    "This format is longer than " + MAX_LENGTH + " characters, the GST limit.");
        }
        if (v.nextValue() >= Math.pow(10, v.padding())) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TENANCY_NUMBER_SERIES_VALUE_TOO_LARGE",
                    "The starting number doesn't fit in " + v.padding() + " digits.");
        }
    }

    private Map<String, String> docTypeLabels() {
        return lookups.options(DOC_TYPE_LIST).stream()
                .collect(Collectors.toMap(LookupLists.LookupItem::code, LookupLists.LookupItem::label));
    }

    private static NumberSeries view(NumberSeriesStore.Row r, Map<String, String> labels) {
        Values v = r.values();
        return new NumberSeries(r.id(), r.branchId(), r.branchName(), r.docType(),
                labels.getOrDefault(r.docType(), r.docType()), r.fyId(), fyLabel(r.fyStart(), r.fyEnd()),
                r.deviceId(), v.prefix(), v.padding(), v.nextValue(),
                format(v.prefix(), r.fyStart(), r.fyEnd(), v.padding(), v.nextValue()), v.active(),
                r.issuedCount() > 0, r.updatedAt(), r.version());
    }

    private static Map<String, Object> auditValues(Values v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("prefix", v.prefix());
        m.put("padding", v.padding());
        m.put("nextValue", v.nextValue());
        m.put("active", v.active());
        return m;
    }

    private static MarunthagamException duplicate(DuplicateKeyException e) {
        return String.valueOf(e.getMessage()).contains("ux_number_series_prefix") ? prefixTaken() : exists();
    }

    private static MarunthagamException badReference(String field, String code, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message).setProperty("field", field);
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "TENANCY_NUMBER_SERIES_NOT_FOUND",
                "This number series doesn't exist.");
    }

    private static MarunthagamException exists() {
        return new MarunthagamException(HttpStatus.CONFLICT, "TENANCY_NUMBER_SERIES_EXISTS",
                "This branch already has a series for this document type and financial year.");
    }

    private static MarunthagamException prefixTaken() {
        return new MarunthagamException(HttpStatus.CONFLICT, "TENANCY_NUMBER_SERIES_PREFIX_TAKEN",
                "Another series already uses this prefix in this financial year.");
    }
}
