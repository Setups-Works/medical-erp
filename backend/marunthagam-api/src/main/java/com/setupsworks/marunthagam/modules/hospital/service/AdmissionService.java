package com.setupsworks.marunthagam.modules.hospital.service;

import static com.setupsworks.marunthagam.modules.hospital.service.HospitalContext.notFound;
import static com.setupsworks.marunthagam.modules.hospital.service.HospitalContext.rule;
import static com.setupsworks.marunthagam.modules.hospital.service.HospitalContext.trim;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.hospital.domain.IndentProgress;
import com.setupsworks.marunthagam.modules.hospital.domain.Split;
import com.setupsworks.marunthagam.modules.hospital.repository.HospitalStore;
import com.setupsworks.marunthagam.modules.hospital.repository.HospitalStore.Admission;
import com.setupsworks.marunthagam.modules.hospital.repository.HospitalStore.Indent;
import com.setupsworks.marunthagam.modules.hospital.repository.HospitalStore.IndentLine;
import com.setupsworks.marunthagam.modules.hospital.repository.HospitalStore.Linked;
import com.setupsworks.marunthagam.modules.hospital.repository.HospitalStore.Payer;
import com.setupsworks.marunthagam.modules.sales.api.AdmissionBills;
import com.setupsworks.marunthagam.modules.sales.api.AdmissionBills.BillFacts;
import com.setupsworks.marunthagam.security.PermissionChecker;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Admissions, ward indents and the consolidated IP bill (INT-09, INT-14). A bill is made at the counter as usual and then
 * put on the admission; a return against it lowers the IP bill. Discharge freezes the statement.
 */
@Service
public class AdmissionService {

    static final String VIEW = "hospital.ip.view";
    static final String MANAGE = "hospital.ip.manage";
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    public record Patient(String name, Integer age, String gender, String mobile) {
    }

    public record AdmissionInput(UUID branchId, String ipNo, Patient patient, String ward, String bed, String doctorName, UUID payerId,
            String payerRef, BigDecimal copayPct, LocalDate admittedOn) {
    }

    public record IndentInput(String refNo, String note, List<IndentLine> lines) {
    }

    @Schema(name = "HospitalAdmission")
    public record AdmissionView(UUID id, UUID branchId, String ipNo, String patientName, Integer age, String gender, String mobile, String ward,
            String bed, String doctorName, UUID payerId, String payerName, String payerRef, String copayPct, String status, String source,
            LocalDate admittedOn, LocalDate dischargedOn, long version) {
    }

    @Schema(name = "HospitalAdmissions")
    public record AdmissionPage(List<AdmissionView> items, int page, int size, long totalItems, int totalPages, boolean canManage) {
    }

    @Schema(name = "HospitalIndentLine")
    public record LineView(UUID itemId, String itemName, String qty) {
    }

    @Schema(name = "HospitalIndent")
    public record IndentView(UUID id, String refNo, String status, String source, String note, List<LineView> lines) {
    }

    @Schema(name = "HospitalBill")
    public record BillView(UUID invoiceId, String docNo, LocalDate docDate, String status, String total, String returned, String net, UUID indentId) {
    }

    @Schema(name = "HospitalStatement")
    public record Statement(String ipNo, String patientName, List<BillView> bills, String billed, String returned, String net, String patientShare,
            String payerShare, String payerName, String copayPct, boolean frozen) {
    }

    @Schema(name = "HospitalAdmissionDetail")
    public record Detail(AdmissionView admission, List<IndentView> indents, Statement statement, boolean canManage) {
    }

    private final HospitalStore store;
    private final HospitalContext ctx;
    private final AdmissionBills bills;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    AdmissionService(HospitalStore store, HospitalContext ctx, AdmissionBills bills, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.ctx = ctx;
        this.bills = bills;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public AdmissionPage list(String status, String ipNo, int page, int size) {
        permissions.require(VIEW);
        var found = store.admissions(ctx.tenant(), ctx.branches(), trim(status), ipNo, page * size, size);
        return new AdmissionPage(found.items().stream().map(this::view).toList(), page, size, found.total(),
                (int) Math.ceil(found.total() / (double) size), permissions.has(MANAGE));
    }

    @Transactional(readOnly = true)
    public Detail detail(UUID id) {
        permissions.require(VIEW);
        return detailOf(own(id, false));
    }

    @Transactional(readOnly = true)
    public Statement statement(UUID id) {
        permissions.require(VIEW);
        return statementOf(own(id, false));
    }

    /** A replay with the same IP number returns the admission already there. */
    @Transactional
    public AdmissionView admit(AdmissionInput in, boolean fromHospitalSystem) {
        permissions.require(MANAGE);
        if (!ctx.branches().contains(in.branchId())) {
            throw rule("HOSPITAL_BRANCH", "Choose a branch you work at.").setProperty("field", "branchId");
        }
        Admission existing = store.admissionByIp(ctx.tenant(), in.ipNo()).orElse(null);
        if (existing != null) {
            return view(own(existing.id(), false));
        }
        LocalDate today = LocalDate.now(clock.withZone(IST));
        LocalDate admitted = in.admittedOn() == null ? today : in.admittedOn();
        if (admitted.isAfter(today)) {
            throw rule("HOSPITAL_DATE", "The admission date can't be in the future.").setProperty("field", "admittedOn");
        }
        Payer payer = null;
        if (in.payerId() != null) {
            payer = store.payer(ctx.tenant(), in.payerId()).filter(Payer::active)
                    .orElseThrow(() -> rule("HOSPITAL_PAYER", "Choose an active payer.").setProperty("field", "payerId"));
        }
        BigDecimal copay = payer == null ? BigDecimal.ZERO : in.copayPct() == null ? payer.copayPct() : in.copayPct().setScale(2, RoundingMode.HALF_UP);
        UUID id = Uuids.v7();
        Admission a = new Admission(id, in.branchId(), in.ipNo(), null, in.ward().strip(), trim(in.bed()), trim(in.doctorName()), in.payerId(), null,
                payer == null ? null : trim(in.payerRef()), copay, "ADMITTED", fromHospitalSystem ? "HMIS" : "MANUAL", admitted, null, null, 0);
        store.insertAdmission(ctx.tenant(), a, ctx.seal(id, in.patient()), ctx.me(), clock.instant());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.HOSPITAL_ADMISSION, id, "Admitted IP " + in.ipNo()));
        return view(own(id, false));
    }

    @Transactional
    public Detail raiseIndent(UUID admissionId, IndentInput in, boolean fromHospitalSystem) {
        permissions.require(MANAGE);
        Admission a = own(admissionId, true);
        Indent existing = store.indentByRef(ctx.tenant(), in.refNo()).orElse(null);
        if (existing != null) {
            if (!existing.admissionId().equals(admissionId)) {
                throw rule("HOSPITAL_INDENT_REF", "That indent number is already used for another admission.").setProperty("field", "refNo");
            }
            return detailOf(a);
        }
        open(a);
        for (IndentLine l : in.lines()) {
            if (l.itemId() != null && !store.itemExists(ctx.tenant(), l.itemId())) {
                throw rule("HOSPITAL_ITEM", "One of the medicines wasn't found.").setProperty("field", "lines");
            }
        }
        Indent indent = new Indent(Uuids.v7(), admissionId, in.refNo(), "OPEN", fromHospitalSystem ? "HMIS" : "MANUAL", trim(in.note()), clock.instant());
        store.insertIndent(ctx.tenant(), indent, in.lines(), in.lines().stream().map(l -> Uuids.v7()).toList(), ctx.me());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.HOSPITAL_ADMISSION, admissionId, "Ward indent " + in.refNo()));
        return detailOf(a);
    }

    /** Closes an indent by hand ({@code ISSUED}) or cancels one nothing was issued on ({@code CANCELLED}). */
    @Transactional
    public Detail closeIndent(UUID indentId, String status) {
        permissions.require(MANAGE);
        Indent i = store.indent(ctx.tenant(), indentId).orElseThrow(() -> notFound("indent"));
        Admission a = own(i.admissionId(), true);
        boolean allowed = "CANCELLED".equals(status) ? "OPEN".equals(i.status()) : "OPEN".equals(i.status()) || "PARTIAL".equals(i.status());
        if (!allowed) {
            throw rule("HOSPITAL_INDENT_STATE", "This indent can't be changed that way now.");
        }
        store.indentStatus(ctx.tenant(), indentId, status, ctx.me(), clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.HOSPITAL_ADMISSION, a.id(), "Indent " + i.refNo() + " " + status.toLowerCase(java.util.Locale.ROOT)));
        return detailOf(a);
    }

    /** Puts a posted bill, made at the admission's branch, on the admission; with an indent it counts towards it. */
    @Transactional
    public Detail addBill(UUID admissionId, String billNo, UUID indentId) {
        permissions.require(MANAGE);
        Admission a = own(admissionId, true);
        BillFacts bill = bills.findByNumber(ctx.tenant(), a.branchId(), billNo.strip())
                .orElseThrow(() -> rule("HOSPITAL_BILL", "No bill with that number at this branch.").setProperty("field", "billNo"));
        Linked already = store.bill(ctx.tenant(), bill.id()).orElse(null);
        if (already != null) {
            if (already.admissionId().equals(admissionId)) {
                return detailOf(a);
            }
            throw rule("HOSPITAL_BILL_USED", "That bill is already on another admission.").setProperty("field", "billNo");
        }
        open(a);
        if (!"POSTED".equals(bill.status())) {
            throw rule("HOSPITAL_BILL_STATE", "Only a posted bill can be added.").setProperty("field", "billNo");
        }
        Indent indent = null;
        if (indentId != null) {
            indent = store.indent(ctx.tenant(), indentId).filter(i -> i.admissionId().equals(admissionId) && !"CANCELLED".equals(i.status()))
                    .orElseThrow(() -> rule("HOSPITAL_INDENT_STATE", "Choose an indent of this admission.").setProperty("field", "indentId"));
        }
        store.linkBill(ctx.tenant(), new Linked(bill.id(), admissionId, indentId), ctx.me(), clock.instant());
        if (indent != null) {
            refreshIndent(admissionId, indent);
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.HOSPITAL_ADMISSION, admissionId, "Bill " + bill.docNo() + " added"));
        return detailOf(a);
    }

    @Transactional
    public Detail discharge(UUID admissionId, LocalDate on) {
        permissions.require(MANAGE);
        Admission a = own(admissionId, true);
        if ("DISCHARGED".equals(a.status())) {
            return detailOf(a);
        }
        open(a);
        LocalDate today = LocalDate.now(clock.withZone(IST));
        LocalDate date = on == null ? today : on;
        if (date.isBefore(a.admittedOn()) || date.isAfter(today)) {
            throw rule("HOSPITAL_DATE", "The discharge date must be between the admission date and today.").setProperty("field", "dischargedOn");
        }
        Statement s = statementOf(a);
        Statement frozen = new Statement(s.ipNo(), null, s.bills(), s.billed(), s.returned(), s.net(), s.patientShare(), s.payerShare(), s.payerName(), s.copayPct(), true);
        store.closeAdmission(ctx.tenant(), admissionId, "DISCHARGED", date, ctx.write(frozen), ctx.me(), clock.instant());
        audit.record(AuditEvent.of(AuditAction.POST, AuditEntity.HOSPITAL_ADMISSION, admissionId, "Discharged IP " + a.ipNo() + ", IP bill " + s.net()));
        return detailOf(own(admissionId, false));
    }

    @Transactional
    public Detail cancel(UUID admissionId) {
        permissions.require(MANAGE);
        Admission a = own(admissionId, true);
        open(a);
        if (!store.bills(ctx.tenant(), admissionId).isEmpty()) {
            throw rule("HOSPITAL_HAS_BILLS", "This admission has bills, so it can only be discharged.");
        }
        store.closeAdmission(ctx.tenant(), admissionId, "CANCELLED", null, null, ctx.me(), clock.instant());
        audit.record(AuditEvent.of(AuditAction.CANCEL, AuditEntity.HOSPITAL_ADMISSION, admissionId, "Cancelled admission IP " + a.ipNo()));
        return detailOf(own(admissionId, false));
    }

    // ----

    Admission own(UUID id, boolean lock) {
        return store.admission(ctx.tenant(), id, lock).filter(a -> ctx.branches().contains(a.branchId())).orElseThrow(() -> notFound("admission"));
    }

    private static void open(Admission a) {
        if (!"ADMITTED".equals(a.status())) {
            throw rule("HOSPITAL_CLOSED", "This admission is closed.");
        }
    }

    private void refreshIndent(UUID admissionId, Indent indent) {
        List<UUID> ids = store.bills(ctx.tenant(), admissionId).stream().filter(l -> indent.id().equals(l.indentId())).map(Linked::invoiceId).toList();
        List<IndentProgress.Quantity> billed = bills.facts(ctx.tenant(), ids).stream().flatMap(b -> b.lines().stream())
                .map(l -> new IndentProgress.Quantity(l.itemId(), l.qty())).toList();
        List<IndentProgress.Quantity> asked = store.indentLines(ctx.tenant(), admissionId).stream().filter(l -> l.indentId().equals(indent.id()))
                .map(l -> new IndentProgress.Quantity(l.itemId(), l.qty())).toList();
        if (!"ISSUED".equals(indent.status())) {
            store.indentStatus(ctx.tenant(), indent.id(), IndentProgress.status(asked, billed), ctx.me(), clock.instant());
        }
    }

    private Detail detailOf(Admission a) {
        Map<UUID, List<IndentLine>> lines = store.indentLines(ctx.tenant(), a.id()).stream().collect(Collectors.groupingBy(IndentLine::indentId));
        List<IndentView> indents = store.indents(ctx.tenant(), a.id()).stream().map(i -> new IndentView(i.id(), i.refNo(), i.status(), i.source(), i.note(),
                lines.getOrDefault(i.id(), List.of()).stream().map(l -> new LineView(l.itemId(), l.itemName(), l.qty().stripTrailingZeros().toPlainString())).toList())).toList();
        return new Detail(view(a), indents, statementOf(a), permissions.has(MANAGE));
    }

    private Statement statementOf(Admission a) {
        AdmissionView v = view(a);
        if (a.finalStatement() != null) {
            Statement f = ctx.read(a.finalStatement(), Statement.class);
            return new Statement(f.ipNo(), v.patientName(), f.bills(), f.billed(), f.returned(), f.net(), f.patientShare(), f.payerShare(), f.payerName(), f.copayPct(), true);
        }
        Map<UUID, Linked> linked = store.bills(ctx.tenant(), a.id()).stream().collect(Collectors.toMap(Linked::invoiceId, Function.identity()));
        BigDecimal billed = BigDecimal.ZERO;
        BigDecimal returned = BigDecimal.ZERO;
        List<BillView> views = new ArrayList<>();
        for (BillFacts b : bills.facts(ctx.tenant(), linked.keySet())) {
            boolean counts = "POSTED".equals(b.status());
            BigDecimal net = counts ? b.total().subtract(b.returned()) : BigDecimal.ZERO;
            if (counts) {
                billed = billed.add(b.total());
                returned = returned.add(b.returned());
            }
            views.add(new BillView(b.id(), b.docNo(), b.docDate(), b.status(), money(b.total()), money(b.returned()), money(net), linked.get(b.id()).indentId()));
        }
        BigDecimal net = billed.subtract(returned);
        Split split = Split.of(net, a.copayPct(), a.payerId() != null);
        return new Statement(a.ipNo(), v.patientName(), views, money(billed), money(returned), money(net), money(split.patient()), money(split.payer()),
                a.payerName(), a.copayPct().toPlainString(), false);
    }

    private static String money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private AdmissionView view(Admission a) {
        Patient p = ctx.open(a.id(), a.patient(), Patient.class);
        return new AdmissionView(a.id(), a.branchId(), a.ipNo(), p.name(), p.age(), p.gender(), p.mobile(), a.ward(), a.bed(), a.doctorName(), a.payerId(),
                a.payerName(), a.payerRef(), a.copayPct().toPlainString(), a.status(), a.source(), a.admittedOn(), a.dischargedOn(), a.version());
    }
}
