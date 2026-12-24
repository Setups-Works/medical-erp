package com.setupsworks.marunthagam.modules.compliance.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.export.ReportCsv;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.compliance.domain.PatientVaultCipher;
import com.setupsworks.marunthagam.modules.compliance.domain.PrescriptionAccessPurpose;
import com.setupsworks.marunthagam.modules.compliance.domain.ScheduleRegisterRules;
import com.setupsworks.marunthagam.modules.compliance.repository.ScheduleRegisterStore;
import com.setupsworks.marunthagam.modules.compliance.repository.ScheduleRegisterStore.Filter;
import com.setupsworks.marunthagam.modules.compliance.repository.ScheduleRegisterStore.LineRow;
import com.setupsworks.marunthagam.modules.compliance.repository.ScheduleRegisterStore.Row;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The configured schedule register view (CMP-01, RPT-09), built from captured prescriptions: prescriber, patient, drugs
 * and quantity, date, Rx number, bill number when linked. Counter billing does not exist yet, so nothing is written
 * from sales. Read only: the register is corrected by correcting the prescription, never here.
 *
 * <p>Patient names and addresses are decrypted here, so every request needs a closed access-purpose code (the same
 * list as the prescription screens), appends one immutable access event per prescription opened, and writes one audit
 * entry that holds counts and the filters but no patient field.
 */
@Service
public class ScheduleRegisterService {

    public static final String VIEW = "compliance.register.view";
    private static final ZoneId LOCAL_DAY = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final ScheduleRegisterStore store;
    private final CatalogFacade catalog;
    private final BranchAccess branchAccess;
    private final BranchDirectory branchDirectory;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final PatientVaultCipher cipher;
    private final RegisterProperties props;
    private final Clock clock;

    public ScheduleRegisterService(ScheduleRegisterStore store, CatalogFacade catalog, BranchAccess branchAccess,
            BranchDirectory branchDirectory, PermissionChecker permissions, AuditRecorder audit,
            PatientVaultCipher cipher, RegisterProperties props, Clock clock) {
        this.store = store;
        this.catalog = catalog;
        this.branchAccess = branchAccess;
        this.branchDirectory = branchDirectory;
        this.permissions = permissions;
        this.audit = audit;
        this.cipher = cipher;
        this.props = props;
        this.clock = clock;
    }

    public record RegisterSupply(String drugName, String quantity, String manufacturer, String batchNo, LocalDate expiryDate) { }

    public record RegisterEntry(UUID id, String rxNumber, LocalDate rxDate, String schedule, UUID branchId,
            String branchName, String prescriberName, String prescriberAddress, String patientName,
            String patientAddress, List<RegisterSupply> lines, String saleNumber, LocalDate keepUntil) { }

    public record RegisterSummary(long entries, long lines) { }

    public record RegisterPage(List<RegisterEntry> items, int page, int size, long totalItems, int totalPages,
            RegisterSummary summary) { }

    public record RegisterLimits(int searchMinChars, int maxRangeDays, int defaultPageSize, int maxPageSize,
            int exportMaxRows) { }

    public record RegisterOptions(List<CatalogFacade.ScheduleOption> schedules, String defaultSchedule,
            List<BranchDirectory.BranchSummary> branches, List<String> accessPurposes, String defaultPurpose,
            RegisterLimits limits) { }

    public record CsvFile(String filename, byte[] bytes) { }

    @Transactional(readOnly = true)
    public RegisterOptions options() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        List<CatalogFacade.ScheduleOption> schedules = offered();
        Set<UUID> usable = Set.copyOf(usableBranchIds(tenantId, TenantContext.userId().orElse(null)));
        List<BranchDirectory.BranchSummary> branches = branchDirectory.branches(tenantId).stream()
                .filter(b -> usable.contains(b.id())).toList();
        String purposeDefault = purpose(props.defaultPurpose());
        return new RegisterOptions(schedules, defaultSchedule(schedules), branches,
                java.util.Arrays.stream(PrescriptionAccessPurpose.values()).map(Enum::name).toList(), purposeDefault,
                new RegisterLimits(props.searchMinChars(), props.maxRangeDays(), props.defaultPageSize(),
                        props.maxPageSize(), props.exportMaxRows()));
    }

    @Transactional
    public RegisterPage entries(String purpose, String schedule, LocalDate from, LocalDate to, UUID branchId, String q,
            int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        UUID actor = TenantContext.userId().orElseThrow();
        String reason = purpose(purpose);
        Query query = query(tenantId, actor, schedule, from, to, branchId, q);
        if (size > props.maxPageSize()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMMON_VALIDATION_FAILED",
                    "Choose a page size of " + props.maxPageSize() + " or fewer.");
        }
        if (query.filter == null) {
            return new RegisterPage(List.of(), page, size, 0, 0, new RegisterSummary(0, 0));
        }
        long total = store.count(query.filter);
        long offset = (long) page * size;
        List<RegisterEntry> items = offset >= total ? List.of()
                : entries(tenantId, store.page(query.filter, (int) offset, size));
        recordAccess(tenantId, actor, reason, items, query, "Opened the register page");
        long lines = items.stream().mapToLong(e -> e.lines().size()).sum();
        return new RegisterPage(items, page, size, total, (int) ((total + size - 1) / size),
                new RegisterSummary(items.size(), lines));
    }

    /** The whole filtered set as one CSV, one row per drug (an entry without drugs is one row); capped by configuration. */
    @Transactional
    public CsvFile export(String purpose, String schedule, LocalDate from, LocalDate to, UUID branchId, String q) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        UUID actor = TenantContext.userId().orElseThrow();
        String reason = purpose(purpose);
        Query query = query(tenantId, actor, schedule, from, to, branchId, q);
        long total = query.filter == null ? 0 : store.count(query.filter);
        if (total > props.exportMaxRows()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMPLIANCE_REGISTER_EXPORT_TOO_LARGE",
                    "That is more than " + props.exportMaxRows() + " entries (" + total
                            + "). Narrow the dates or branch and try again.");
        }
        List<RegisterEntry> all = total == 0 ? List.of() : entries(tenantId, store.page(query.filter, 0, (int) total));
        recordAccess(tenantId, actor, reason, all, query, "Downloaded the register as CSV");

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ReportCsv csv = new ReportCsv(out, List.of("Date", "Rx number", "Schedule", "Branch", "Prescriber",
                "Prescriber address", "Patient", "Patient address", "Drug", "Quantity", "Manufacturer", "Batch", "Expiry", "Sale number", "Keep until"))) {
            for (RegisterEntry e : all) {
                List<RegisterSupply> lines = e.lines().isEmpty() ? java.util.Collections.singletonList(null) : e.lines();
                for (RegisterSupply l : lines) {
                    csv.row(new ArrayList<>(java.util.Arrays.asList(str(e.rxDate()), e.rxNumber(), e.schedule(),
                            e.branchName(), e.prescriberName(), e.prescriberAddress(), e.patientName(),
                            e.patientAddress(), l == null ? null : l.drugName(), l == null ? null : l.quantity(),
                            l == null ? null : l.manufacturer(), l == null ? null : l.batchNo(), l == null ? null : str(l.expiryDate()),
                            e.saleNumber(), str(e.keepUntil()))));
                }
            }
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        // The file name carries the schedule and the day only, never a patient or prescriber.
        String file = "schedule-" + (query.schedule == null ? "register" : query.schedule.toLowerCase(java.util.Locale.ROOT))
                + "-register-" + STAMP.format(clock.instant().atZone(LOCAL_DAY)) + ".csv";
        return new CsvFile(file, out.toByteArray());
    }

    private record Query(Filter filter, String schedule, Map<String, Object> shown) { }

    /** Validates the filters in one place for the page and the file. A null filter means the user has no usable branch. */
    private Query query(UUID tenantId, UUID actor, String schedule, LocalDate from, LocalDate to, UUID branchId, String q) {
        List<CatalogFacade.ScheduleOption> offered = offered();
        String code = ScheduleRegisterRules.code(schedule);
        if (code == null) {
            code = defaultSchedule(offered);
        }
        String chosen = code;
        if (chosen == null || offered.stream().noneMatch(o -> o.code().equals(chosen))) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMPLIANCE_REGISTER_SCHEDULE_INVALID",
                    "Choose a schedule from the register list.");
        }
        ScheduleRegisterRules.checkRange(from, to, props.maxRangeDays());
        String search = ScheduleRegisterRules.search(q);
        if (search != null && search.length() < props.searchMinChars()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMPLIANCE_SEARCH_TOO_SHORT",
                    "Type at least " + props.searchMinChars() + " characters to search.");
        }
        List<UUID> usable = usableBranchIds(tenantId, actor);
        if (branchId != null && !usable.contains(branchId)) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMPLIANCE_BRANCH_UNAVAILABLE",
                    "Choose a branch you work at.");
        }
        Map<String, Object> shown = new LinkedHashMap<>();
        shown.put("schedule", chosen);
        if (from != null) shown.put("from", from.toString());
        if (to != null) shown.put("to", to.toString());
        if (branchId != null) shown.put("branchId", branchId.toString());
        if (search != null) shown.put("searched", true);
        List<UUID> branches = branchId != null ? List.of(branchId) : usable;
        return new Query(branches.isEmpty() ? null : new Filter(tenantId, branches, chosen, from, to, search), chosen, shown);
    }

    /** Opens the patient fields of the rows: decrypt, one access event each, one audit entry (counts, never patient data). */
    private void recordAccess(UUID tenantId, UUID actor, String reason, List<RegisterEntry> rows, Query query, String what) {
        store.logAccess(tenantId, rows.stream().map(RegisterEntry::id).toList(), actor, reason, clock.instant());
        Map<String, Object> after = new LinkedHashMap<>(query.shown);
        after.put("purpose", reason);
        after.put("entries", rows.size());
        audit.record(AuditEvent.of(AuditAction.EXPORT, AuditEntity.PRESCRIPTION_ACCESS, null,
                what + " for a recorded purpose (" + rows.size() + " entries)").after(after));
    }

    private List<RegisterEntry> entries(UUID tenantId, List<Row> rows) {
        Map<UUID, String> branchNames = new java.util.HashMap<>();
        branchDirectory.branches(tenantId).forEach(b -> branchNames.put(b.id(), b.name()));
        Map<UUID, List<LineRow>> lines = store.lines(tenantId, rows.stream().map(Row::id).toList());
        List<RegisterEntry> out = new ArrayList<>(rows.size());
        for (Row r : rows) {
            String name = new String(cipher.open(tenantId, r.id(), r.patientCiphertext(), r.patientNonce(),
                    r.wrappedDataKey(), r.wrappingKeyId()), StandardCharsets.UTF_8);
            String address = r.addressCiphertext() == null ? null : new String(cipher.open(tenantId, r.id(),
                    r.addressCiphertext(), r.addressNonce(), r.addressWrappedKey(), r.addressKeyId()), StandardCharsets.UTF_8);
            List<RegisterSupply> entryLines = lines.getOrDefault(r.id(), List.of()).stream()
                    .map(l -> new RegisterSupply(l.drugName(), ScheduleRegisterRules.quantity(l.quantity()), l.manufacturer(), l.batchNo(), l.expiryDate())).toList();
            out.add(new RegisterEntry(r.id(), r.rxNumber(), r.rxDate(), r.schedule(), r.branchId(),
                    branchNames.get(r.branchId()), r.doctorName(),
                    ScheduleRegisterRules.prescriberAddress(r.doctorLine1(), r.doctorLine2(), r.doctorCity(),
                            r.doctorDistrict(), r.doctorPincode()),
                    name, address, entryLines, r.invoiceNumber(),
                    ScheduleRegisterRules.keepUntil(r.rxDate(), r.retentionYears())));
        }
        return out;
    }

    /** The configured register schedules that the tenant's own drug schedule list also has, in that list's order. */
    private List<CatalogFacade.ScheduleOption> offered() {
        return catalog.drugSchedules().stream().filter(s -> props.schedules().contains(s.code())).toList();
    }

    private String defaultSchedule(List<CatalogFacade.ScheduleOption> offered) {
        String wanted = ScheduleRegisterRules.code(props.defaultSchedule());
        if (offered.stream().anyMatch(o -> o.code().equals(wanted))) {
            return wanted;
        }
        return offered.isEmpty() ? null : offered.get(0).code();
    }

    private static String purpose(String value) {
        try {
            return PrescriptionAccessPurpose.valueOf(value == null ? "" : value.trim().toUpperCase(java.util.Locale.ROOT)).name();
        } catch (IllegalArgumentException e) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMPLIANCE_ACCESS_PURPOSE_INVALID",
                    "Choose a purpose for viewing restricted prescription data.");
        }
    }

    private static String str(Object o) {
        return o == null ? null : o.toString();
    }

    private List<UUID> usableBranchIds(UUID tenantId, UUID actor) {
        List<UUID> tenantBranchIds = branchDirectory.branches(tenantId).stream().map(BranchDirectory.BranchSummary::id).toList();
        return branchAccess.usable(tenantId, actor, tenantBranchIds).stream().filter(tenantBranchIds::contains).toList();
    }
}
