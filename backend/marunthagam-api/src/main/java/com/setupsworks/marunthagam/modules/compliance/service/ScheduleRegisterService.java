package com.setupsworks.marunthagam.modules.compliance.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.export.ReportCsv;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.compliance.domain.Doctor;
import com.setupsworks.marunthagam.modules.compliance.domain.DoctorDetails;
import com.setupsworks.marunthagam.modules.compliance.domain.PatientVaultCipher;
import com.setupsworks.marunthagam.modules.compliance.domain.Prescription;
import com.setupsworks.marunthagam.modules.compliance.domain.PrescriptionAccess;
import com.setupsworks.marunthagam.modules.compliance.domain.PrescriptionAccessPurpose;
import com.setupsworks.marunthagam.modules.compliance.domain.PrescriptionLine;
import com.setupsworks.marunthagam.modules.compliance.domain.ScheduleRegisterRules;
import com.setupsworks.marunthagam.modules.compliance.dto.response.RegisterEntryResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.RegisterLimitsResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.RegisterOptionsResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.RegisterPageResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.RegisterSummaryResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.RegisterSupplyResponse;
import com.setupsworks.marunthagam.modules.compliance.mapper.ScheduleRegisterMapper;
import com.setupsworks.marunthagam.modules.compliance.repository.DoctorRepository;
import com.setupsworks.marunthagam.modules.compliance.repository.PrescriptionAccessRepository;
import com.setupsworks.marunthagam.modules.compliance.repository.PrescriptionLineRepository;
import com.setupsworks.marunthagam.modules.compliance.repository.PrescriptionRepository;
import com.setupsworks.marunthagam.modules.compliance.repository.PrescriptionSpecifications;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Page;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The configured schedule register view (CMP-01, RPT-09), built from captured prescriptions: prescriber, patient, drugs
 * and quantity, date, Rx number, bill number when linked. Read only, and the controller checks the permission: the register is corrected by correcting the prescription, never here.
 *
 * <p>Patient names and addresses are decrypted here, so every request needs a closed access-purpose code (the same
 * list as the prescription screens), appends one immutable access event per prescription opened, and writes one audit
 * entry that holds counts and the filters but no patient field.
 */
@Service
public class ScheduleRegisterService {

    /** The controller checks it; the inspection pack asks before it calls {@link #export}. */
    public static final String VIEW = "compliance.register.view";
    private static final ZoneId LOCAL_DAY = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final PrescriptionRepository prescriptions;
    private final PrescriptionLineRepository supplies;
    private final PrescriptionAccessRepository accesses;
    private final DoctorRepository doctors;
    private final ScheduleRegisterMapper mapper;
    private final CatalogFacade catalog;
    private final BranchAccess branchAccess;
    private final BranchDirectory branchDirectory;
    private final AuditRecorder audit;
    private final PatientVaultCipher cipher;
    private final RegisterProperties props;
    private final Clock clock;

    public ScheduleRegisterService(PrescriptionRepository prescriptions, PrescriptionLineRepository supplies,
            PrescriptionAccessRepository accesses, DoctorRepository doctors, ScheduleRegisterMapper mapper,
            CatalogFacade catalog, BranchAccess branchAccess,
            BranchDirectory branchDirectory, AuditRecorder audit,
            PatientVaultCipher cipher, RegisterProperties props, Clock clock) {
        this.prescriptions = prescriptions;
        this.supplies = supplies;
        this.accesses = accesses;
        this.doctors = doctors;
        this.mapper = mapper;
        this.catalog = catalog;
        this.branchAccess = branchAccess;
        this.branchDirectory = branchDirectory;
        this.audit = audit;
        this.cipher = cipher;
        this.props = props;
        this.clock = clock;
    }

    public record CsvFile(String filename, byte[] bytes) { }

    @Transactional(readOnly = true)
    public RegisterOptionsResponse options() {
        UUID tenantId = TenantContext.requireTenantId();
        List<CatalogFacade.ScheduleOption> schedules = offered();
        Set<UUID> usable = Set.copyOf(usableBranchIds(tenantId, TenantContext.userId().orElse(null)));
        List<BranchDirectory.BranchSummary> branches = branchDirectory.branches(tenantId).stream()
                .filter(b -> usable.contains(b.id())).toList();
        String purposeDefault = purpose(props.defaultPurpose());
        return new RegisterOptionsResponse(schedules, defaultSchedule(schedules), branches,
                java.util.Arrays.stream(PrescriptionAccessPurpose.values()).map(Enum::name).toList(), purposeDefault,
                new RegisterLimitsResponse(props.searchMinChars(), props.maxRangeDays(), props.defaultPageSize(),
                        props.maxPageSize(), props.exportMaxRows()));
    }

    @Transactional
    public RegisterPageResponse entries(String purpose, String schedule, LocalDate from, LocalDate to, UUID branchId, String q,
            int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID actor = TenantContext.userId().orElseThrow();
        String reason = purpose(purpose);
        Query query = query(tenantId, actor, schedule, from, to, branchId, q);
        if (size > props.maxPageSize()) {
            throw new MarunthagamException(ErrorKind.INVALID, "COMMON_VALIDATION_FAILED",
                    "Choose a page size of " + props.maxPageSize() + " or fewer.");
        }
        if (query.filter == null) {
            return new RegisterPageResponse(List.of(), page, size, 0, 0, new RegisterSummaryResponse(0, 0));
        }
        Page<Prescription> found = prescriptions.findAll(query.filter, Paging.at(page, size));
        long total = found.getTotalElements();
        List<RegisterEntryResponse> items = entries(tenantId, found.getContent());
        recordAccess(tenantId, actor, reason, items, query, "Opened the register page");
        long lines = items.stream().mapToLong(e -> e.lines().size()).sum();
        return new RegisterPageResponse(items, page, size, total, (int) ((total + size - 1) / size),
                new RegisterSummaryResponse(items.size(), lines));
    }

    /** The whole filtered set as one CSV, one row per drug (an entry without drugs is one row); capped by configuration. */
    @Transactional
    public CsvFile export(String purpose, String schedule, LocalDate from, LocalDate to, UUID branchId, String q) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID actor = TenantContext.userId().orElseThrow();
        String reason = purpose(purpose);
        Query query = query(tenantId, actor, schedule, from, to, branchId, q);
        long total = query.filter == null ? 0 : prescriptions.count(query.filter);
        if (total > props.exportMaxRows()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "COMPLIANCE_REGISTER_EXPORT_TOO_LARGE",
                    "That is more than " + props.exportMaxRows() + " entries (" + total
                            + "). Narrow the dates or branch and try again.");
        }
        List<RegisterEntryResponse> all = total == 0 ? List.of() : entries(tenantId, prescriptions.findAll(query.filter));
        recordAccess(tenantId, actor, reason, all, query, "Downloaded the register as CSV");

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ReportCsv csv = new ReportCsv(out, List.of("Date", "Rx number", "Schedule", "Branch", "Prescriber",
                "Prescriber address", "Patient", "Patient address", "Drug", "Quantity", "Manufacturer", "Batch", "Expiry", "Sale number", "Keep until"))) {
            for (RegisterEntryResponse e : all) {
                List<RegisterSupplyResponse> lines = e.lines().isEmpty() ? java.util.Collections.singletonList(null) : e.lines();
                for (RegisterSupplyResponse l : lines) {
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

    private record Query(Specification<Prescription> filter, String schedule, Map<String, Object> shown) { }

    /** Validates the filters in one place for the page and the file. A null filter means the user has no usable branch. */
    private Query query(UUID tenantId, UUID actor, String schedule, LocalDate from, LocalDate to, UUID branchId, String q) {
        List<CatalogFacade.ScheduleOption> offered = offered();
        String code = ScheduleRegisterRules.code(schedule);
        if (code == null) {
            code = defaultSchedule(offered);
        }
        String chosen = code;
        if (chosen == null || offered.stream().noneMatch(o -> o.code().equals(chosen))) {
            throw new MarunthagamException(ErrorKind.INVALID, "COMPLIANCE_REGISTER_SCHEDULE_INVALID",
                    "Choose a schedule from the register list.");
        }
        ScheduleRegisterRules.checkRange(from, to, props.maxRangeDays());
        String search = ScheduleRegisterRules.search(q);
        if (search != null && search.length() < props.searchMinChars()) {
            throw new MarunthagamException(ErrorKind.INVALID, "COMPLIANCE_SEARCH_TOO_SHORT",
                    "Type at least " + props.searchMinChars() + " characters to search.");
        }
        List<UUID> usable = usableBranchIds(tenantId, actor);
        if (branchId != null && !usable.contains(branchId)) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "COMPLIANCE_BRANCH_UNAVAILABLE",
                    "Choose a branch you work at.");
        }
        Map<String, Object> shown = new LinkedHashMap<>();
        shown.put("schedule", chosen);
        if (from != null) shown.put("from", from.toString());
        if (to != null) shown.put("to", to.toString());
        if (branchId != null) shown.put("branchId", branchId.toString());
        if (search != null) shown.put("searched", true);
        List<UUID> branches = branchId != null ? List.of(branchId) : usable;
        return new Query(branches.isEmpty() ? null : PrescriptionSpecifications.register(tenantId, branches, chosen, from,
                to, search), chosen, shown);
    }

    /** Opens the patient fields of the rows: decrypt, one access event each, one audit entry (counts, never patient data). */
    private void recordAccess(UUID tenantId, UUID actor, String reason, List<RegisterEntryResponse> rows, Query query, String what) {
        Instant now = clock.instant();
        accesses.saveAll(rows.stream().map(r -> new PrescriptionAccess(tenantId, r.id(), actor, reason, now)).toList());
        Map<String, Object> after = new LinkedHashMap<>(query.shown);
        after.put("purpose", reason);
        after.put("entries", rows.size());
        audit.record(AuditEvent.of(AuditAction.EXPORT, AuditEntity.PRESCRIPTION_ACCESS, null,
                what + " for a recorded purpose (" + rows.size() + " entries)").after(after));
    }

    private List<RegisterEntryResponse> entries(UUID tenantId, List<Prescription> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<UUID, String> branchNames = new java.util.HashMap<>();
        branchDirectory.branches(tenantId).forEach(b -> branchNames.put(b.id(), b.name()));
        Map<UUID, DoctorDetails> prescribers = doctors.findByTenantIdAndIdIn(tenantId,
                rows.stream().map(Prescription::getDoctorId).filter(java.util.Objects::nonNull).distinct().toList())
                .stream().collect(Collectors.toMap(Doctor::getId, Doctor::getDetails));
        Map<UUID, List<PrescriptionLine>> lines = supplies.findByTenantIdAndPrescriptionIdInOrderByPrescriptionIdAscLineNoAsc(
                tenantId, rows.stream().map(Prescription::getId).toList()).stream()
                .collect(Collectors.groupingBy(PrescriptionLine::getPrescriptionId));
        List<RegisterEntryResponse> out = new ArrayList<>(rows.size());
        for (Prescription p : rows) {
            DoctorDetails d = p.getDoctorId() == null ? null : prescribers.get(p.getDoctorId());
            out.add(mapper.toEntry(p, branchNames.get(p.getBranchId()), d == null ? p.getDoctorName() : d.name(),
                    d == null ? null : ScheduleRegisterRules.prescriberAddress(d.line1(), d.line2(), d.city(),
                            d.district(), d.pincode()),
                    cipher.openText(tenantId, p.getId(), p.getPatientName()),
                    cipher.openText(tenantId, p.getId(), p.getPatientAddress()),
                    lines.getOrDefault(p.getId(), List.of()).stream()
                            .map(l -> mapper.toSupply(l, ScheduleRegisterRules.quantity(l.getQuantity()))).toList(),
                    ScheduleRegisterRules.keepUntil(p.getRxDate(), p.getRetentionYears())));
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
            throw new MarunthagamException(ErrorKind.INVALID, "COMPLIANCE_ACCESS_PURPOSE_INVALID",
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
