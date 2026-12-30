package com.setupsworks.marunthagam.modules.compliance.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.compliance.repository.StockDestructionStore;
import com.setupsworks.marunthagam.modules.compliance.repository.StockDestructionStore.Header;
import com.setupsworks.marunthagam.modules.compliance.repository.StockDestructionStore.NewHeader;
import com.setupsworks.marunthagam.modules.compliance.repository.StockDestructionStore.NewLine;
import com.setupsworks.marunthagam.modules.compliance.repository.StockDestructionStore.Witness;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.inventory.api.DamagedStock;
import com.setupsworks.marunthagam.modules.inventory.api.WriteOffs;
import com.setupsworks.marunthagam.modules.inventory.api.WriteOffs.WriteOff;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchFiscalYear;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stock destruction register (CMP-14, /compliance/destruction). Records that expired or damaged stock was destroyed: which batches and how many, when, the method and place, the witnesses,
 * linked to the approved write-off (stock adjustment) that took the stock out of the books. Recording moves no stock (the adjustment did); a record is never edited, a mistaken one is
 * cancelled with a reason and gives its quantities back. Builder's rules (confidence C, RESEARCHED_ANSWERS.md), all configuration under {@code meno.compliance.destruction}: which write-off
 * reasons can be destroyed (DAMAGE, EXPIRED), the least witnesses (2), the most (6), how far back a record may be dated. Reading needs compliance.destruction.view, writing .manage.
 */
@Service
public class StockDestructionService {

    @ConfigurationProperties("meno.compliance.destruction")
    public record Properties(@DefaultValue({ "DAMAGE", "EXPIRED" }) List<String> reasons, @DefaultValue("2") int minWitnesses, @DefaultValue("6") int maxWitnesses, @DefaultValue("366") int backdateDays,
            @DefaultValue("50") int candidateLimit, @DefaultValue("25") int pageSize, @DefaultValue("100") int maxPageSize) {
    }

    @Schema(name = "DestructionOption")
    public record Option(String code, String label) {
    }

    @Schema(name = "DestructionOptions")
    public record Options(List<Option> reasons, List<Option> methods, int minWitnesses, int maxWitnesses) {
    }

    @Schema(name = "DestructionCandidateLine")
    public record CandidateLine(UUID lineId, int lineNo, UUID batchId, String itemName, String batchNo, LocalDate expiry, String writtenOff, String destroyed, String remaining) {
    }

    @Schema(name = "DestructionCandidate")
    public record Candidate(UUID adjustmentId, String adjustmentNo, UUID branchId, String branchName, String reasonCode, String reasonLabel, LocalDate approvedOn, List<CandidateLine> lines) {
    }

    @Schema(name = "DestructionSummary")
    public record Summary(UUID id, String docNo, UUID branchId, String branchName, LocalDate destroyedOn, UUID adjustmentId, String adjustmentNo, String reasonCode, String methodCode, String status, int lineCount,
            String totalQty, long version) {
    }

    @Schema(name = "DestructionPage")
    public record Page(List<Summary> items, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "DestructionLine")
    public record LineView(UUID id, int lineNo, UUID adjustmentLineId, UUID batchId, String itemName, String batchNo, LocalDate expiry, String qty) {
    }

    @Schema(name = "DestructionWitness")
    public record WitnessView(String name, String designation) {
    }

    @Schema(name = "StockDestruction")
    public record Detail(UUID id, String docNo, UUID branchId, String branchName, LocalDate destroyedOn, UUID adjustmentId, String adjustmentNo, String reasonCode, String reasonLabel, String methodCode, String methodLabel,
            String location, String agency, String notes, String status, String cancelReason, java.time.Instant cancelledAt, java.time.Instant createdAt, String totalQty, long version, List<LineView> lines, List<WitnessView> witnesses) {
    }

    @Schema(name = "DestructionCreated")
    public record Created(Detail destruction, boolean replayed) {
    }

    @Schema(name = "NewDestruction")
    public record NewDestruction(UUID adjustmentId, LocalDate destroyedOn, String reasonCode, String methodCode, String location, String agency, String notes, List<NewDestructionLine> lines, List<NewWitness> witnesses) {
    }

    @Schema(name = "NewDestructionLine")
    public record NewDestructionLine(UUID adjustmentLineId, String qty) {
    }

    @Schema(name = "NewDestructionWitness")
    public record NewWitness(String name, String designation) {
    }

    private static final String VIEW = "compliance.destruction.view";
    private static final String MANAGE = "compliance.destruction.manage";
    private static final String DOC_TYPE = "DST";
    /** The write-off reason whose goods wait in damaged stock (a platform code). */
    private static final String DAMAGE = "DAMAGE";
    private static final String REASONS = "destruction_reason";
    private static final String METHODS = "destruction_method";
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");
    private static final Pattern QTY = Pattern.compile("^\\d{1,7}(\\.\\d{1,3})?$");
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    private final StockDestructionStore store;
    private final WriteOffs writeOffs;
    private final DamagedStock damaged;
    private final BranchDirectory branches;
    private final BranchAccess access;
    private final BranchFiscalYear years;
    private final NumberSeriesFacade numbers;
    private final LookupLists lookups;
    private final Properties properties;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    StockDestructionService(StockDestructionStore store, WriteOffs writeOffs, DamagedStock damaged, BranchDirectory branches, BranchAccess access, BranchFiscalYear years, NumberSeriesFacade numbers, LookupLists lookups, Properties properties,
            PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.writeOffs = writeOffs;
        this.damaged = damaged;
        this.branches = branches;
        this.access = access;
        this.years = years;
        this.numbers = numbers;
        this.lookups = lookups;
        this.properties = properties;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Options options() {
        permissions.require(VIEW);
        return new Options(opts(REASONS), opts(METHODS), properties.minWitnesses(), properties.maxWitnesses());
    }

    private List<Option> opts(String list) {
        return lookups.options(list).stream().map(o -> new Option(o.code(), o.label())).toList();
    }

    /** Approved write-offs of the configured reasons that still have stock not yet recorded as destroyed. */
    @Transactional(readOnly = true)
    public List<Candidate> candidates(String q, UUID branchId) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Set<UUID> usable = usable(tenantId);
        if (branchId != null) {
            usable = usable.contains(branchId) ? Set.of(branchId) : Set.of();
        }
        List<WriteOff> list = writeOffs.approved(tenantId, properties.reasons(), usable, like(q), properties.candidateLimit());
        Map<UUID, BigDecimal> done = store.destroyedByLine(tenantId, list.stream().map(WriteOff::id).toList());
        // Damaged goods that already went back to the supplier (or were thrown away) can't be destroyed any more.
        Map<UUID, BigDecimal> there = damaged.onHand(tenantId, list.stream().filter(w -> DAMAGE.equals(w.reasonCode())).flatMap(w -> w.lines().stream()).map(WriteOffs.Line::batchId).distinct().toList());
        List<Candidate> out = new ArrayList<>();
        for (WriteOff w : list) {
            List<CandidateLine> lines = w.lines().stream().map(l -> {
                BigDecimal d = done.getOrDefault(l.lineId(), BigDecimal.ZERO);
                return new CandidateLine(l.lineId(), l.lineNo(), l.batchId(), l.itemName(), l.batchNo(), l.expiry(), qty(l.qty()), qty(d),
                        qty(DAMAGE.equals(w.reasonCode()) ? l.qty().subtract(d).min(there.getOrDefault(l.batchId(), BigDecimal.ZERO)) : l.qty().subtract(d)));
            }).filter(l -> new BigDecimal(l.remaining()).signum() > 0).toList();
            if (!lines.isEmpty()) {
                out.add(new Candidate(w.id(), w.docNo(), w.branchId(), w.branchName(), w.reasonCode(), w.reasonLabel(), w.approvedOn(), lines));
            }
        }
        return out;
    }

    @Transactional(readOnly = true)
    public Page list(String q, String status, UUID branchId, LocalDate from, LocalDate to, Integer page, Integer size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        if (status != null && !status.equals("POSTED") && !status.equals("CANCELLED")) {
            throw bad(HttpStatus.BAD_REQUEST, "DESTRUCTION_FILTER_INVALID", "Choose a status from the list.", "status");
        }
        Set<UUID> usable = usable(tenantId);
        int sz = size == null || size < 1 ? properties.pageSize() : Math.min(size, properties.maxPageSize());
        int pg = page == null || page < 0 ? 0 : page;
        if (usable.isEmpty()) {
            return new Page(List.of(), pg, sz, 0, 0);
        }
        String like = like(q);
        long total = store.count(tenantId, usable, status, branchId, from, to, like);
        List<Summary> items = store.list(tenantId, usable, status, branchId, from, to, like, sz, pg * sz).stream()
                .map(h -> new Summary(h.id(), h.docNo(), h.branchId(), h.branchName(), h.destroyedOn(), h.adjustmentId(), h.adjustmentNo(), h.reasonCode(), h.methodCode(), h.status(), h.lineCount(), qty(h.totalQty()), h.version())).toList();
        return new Page(items, pg, sz, total, (int) ((total + sz - 1) / sz));
    }

    @Transactional(readOnly = true)
    public Detail get(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Header h = store.find(tenantId, id, false).orElseThrow(StockDestructionService::notFound);
        requireBranch(tenantId, h.branchId(), true);
        return detail(tenantId, h);
    }

    @Transactional
    public Created create(NewDestruction cmd, String idempotencyKey) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null) {
            store.lockKey(tenantId, idempotencyKey);
            var earlier = store.findByKey(tenantId, idempotencyKey);
            if (earlier.isPresent()) {
                if (cmd.adjustmentId() == null || !earlier.get().adjustmentId().equals(cmd.adjustmentId())) {
                    throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_IDEMPOTENCY_KEY_REUSED", "This Idempotency-Key was already used for a different record.");
                }
                return new Created(detail(tenantId, earlier.get()), true);
            }
        }
        if (cmd == null || cmd.adjustmentId() == null) {
            throw bad(HttpStatus.BAD_REQUEST, "DESTRUCTION_ADJUSTMENT_REQUIRED", "Choose the write-off this destruction belongs to.", "adjustmentId");
        }
        String reason = code(cmd.reasonCode(), REASONS, "reasonCode", "DESTRUCTION_REASON_INVALID", "Choose why the stock was destroyed.");
        String method = code(cmd.methodCode(), METHODS, "methodCode", "DESTRUCTION_METHOD_INVALID", "Choose how the stock was destroyed.");
        String location = text(cmd.location(), 200, true, "location", "DESTRUCTION_LOCATION_INVALID", "Say where it was destroyed, in up to 200 characters.");
        String agency = text(cmd.agency(), 120, false, "agency", "DESTRUCTION_AGENCY_INVALID", "Keep the agency name to 120 characters.");
        String notes = text(cmd.notes(), 300, false, "notes", "DESTRUCTION_NOTES_INVALID", "Keep the notes to 300 characters.");
        LocalDate today = LocalDate.now(clock.withZone(ZONE));
        if (cmd.destroyedOn() == null || cmd.destroyedOn().isAfter(today) || cmd.destroyedOn().isBefore(today.minusDays(properties.backdateDays()))) {
            throw bad(HttpStatus.BAD_REQUEST, "DESTRUCTION_DATE_INVALID", "Give the date it was destroyed: not in the future, and not more than " + properties.backdateDays() + " days back.", "destroyedOn");
        }
        List<NewWitness> ws = cmd.witnesses() == null ? List.of() : cmd.witnesses();
        if (ws.size() < properties.minWitnesses() || ws.size() > properties.maxWitnesses()) {
            throw bad(HttpStatus.BAD_REQUEST, "DESTRUCTION_WITNESSES_INVALID", "Name " + properties.minWitnesses() + " to " + properties.maxWitnesses() + " witnesses.", "witnesses");
        }
        List<Witness> witnesses = new ArrayList<>();
        int n = 1;
        for (NewWitness w : ws) {
            String name = text(w == null ? null : w.name(), 100, true, "witnesses", "DESTRUCTION_WITNESSES_INVALID", "Each witness needs a name of up to 100 characters.");
            String des = text(w.designation(), 100, false, "witnesses", "DESTRUCTION_WITNESSES_INVALID", "Keep a witness's designation to 100 characters.");
            witnesses.add(new Witness(n++, name, des));
        }
        if (cmd.lines() == null || cmd.lines().isEmpty()) {
            throw bad(HttpStatus.BAD_REQUEST, "DESTRUCTION_LINES_REQUIRED", "Add the batches that were destroyed.", "lines");
        }
        store.lockAdjustment(tenantId, cmd.adjustmentId());
        WriteOff w = writeOffs.find(tenantId, cmd.adjustmentId()).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "DESTRUCTION_ADJUSTMENT_NOT_FOUND", "That write-off doesn't exist or isn't approved."));
        if (!properties.reasons().contains(w.reasonCode())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "DESTRUCTION_ADJUSTMENT_REASON", "Only write-offs for expired or damaged stock can be recorded as destroyed.");
        }
        requireBranch(tenantId, w.branchId(), false);
        if (cmd.destroyedOn().isBefore(w.approvedOn() == null ? cmd.destroyedOn() : w.approvedOn().minusDays(properties.backdateDays()))) {
            throw bad(HttpStatus.BAD_REQUEST, "DESTRUCTION_DATE_INVALID", "The date is too far before the write-off was approved.", "destroyedOn");
        }
        Map<UUID, BigDecimal> done = store.destroyedByLine(tenantId, List.of(w.id()));
        Map<UUID, WriteOffs.Line> byId = new java.util.HashMap<>();
        w.lines().forEach(l -> byId.put(l.lineId(), l));
        Set<UUID> seen = new HashSet<>();
        List<NewLine> lines = new ArrayList<>();
        for (NewDestructionLine l : cmd.lines()) {
            WriteOffs.Line src = l == null || l.adjustmentLineId() == null ? null : byId.get(l.adjustmentLineId());
            if (src == null || !seen.add(src.lineId())) {
                throw bad(HttpStatus.BAD_REQUEST, "DESTRUCTION_LINE_INVALID", "Each line must be a different batch of that write-off.", "lines");
            }
            if (l.qty() == null || !QTY.matcher(l.qty().strip()).matches() || new BigDecimal(l.qty().strip()).signum() <= 0) {
                throw bad(HttpStatus.BAD_REQUEST, "DESTRUCTION_QTY_INVALID", "Enter a quantity above zero, up to 3 decimals.", "lines");
            }
            BigDecimal qty = new BigDecimal(l.qty().strip());
            BigDecimal remaining = src.qty().subtract(done.getOrDefault(src.lineId(), BigDecimal.ZERO));
            if (qty.compareTo(remaining) > 0) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "DESTRUCTION_QTY_EXCEEDS", "Only " + qty(remaining) + " of " + src.itemName() + " (" + src.batchNo() + ") is left to record as destroyed.");
            }
            lines.add(new NewLine(src.lineId(), src.batchId(), src.itemId(), src.itemName(), src.batchNo(), src.expiry(), qty));
        }
        UUID fyId = years.on(w.branchId(), cmd.destroyedOn()).orElseThrow(() -> new MarunthagamException(HttpStatus.CONFLICT, "DESTRUCTION_NO_FINANCIAL_YEAR", "No financial year covers that date.")).id();
        String docNo = numbers.next(w.branchId(), DOC_TYPE, fyId, null).number();
        UUID id = Uuids.v7();
        store.insert(tenantId, new NewHeader(id, w.branchId(), fyId, docNo, cmd.destroyedOn(), w.id(), w.docNo(), reason, method, location, agency, notes, idempotencyKey), lines, witnesses, userId, clock.instant());
        Detail d = detail(tenantId, store.find(tenantId, id, false).orElseThrow());
        if (DAMAGE.equals(w.reasonCode())) { // expired write-offs are not kept in damaged stock
            damaged.destroyed(tenantId, w.branchId(), id, ledgerLines(d), userId);
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.STOCK_DESTRUCTION, id, "Recorded the destruction " + docNo + " of " + d.totalQty() + " units, linked to the write-off " + w.docNo())
                .after(Map.of("docNo", docNo, "adjustment", w.docNo(), "method", method, "witnesses", witnesses.size(), "lines", lines.size())));
        return new Created(d, false);
    }

    @Transactional
    public Detail cancel(UUID id, String reasonText, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Header h = store.find(tenantId, id, true).orElseThrow(StockDestructionService::notFound);
        requireBranch(tenantId, h.branchId(), true);
        if (Versions.fromIfMatch(ifMatch) != h.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
        }
        if (!h.status().equals("POSTED")) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "DESTRUCTION_ALREADY_CANCELLED", "This record is already cancelled.");
        }
        String reason = text(reasonText, 200, true, "reason", "DESTRUCTION_CANCEL_REASON_INVALID", "Say why it is cancelled, in up to 200 characters.");
        if (reason.length() < 3) {
            throw bad(HttpStatus.BAD_REQUEST, "DESTRUCTION_CANCEL_REASON_INVALID", "Say why it is cancelled, in at least 3 characters.", "reason");
        }
        store.cancel(tenantId, id, reason, TenantContext.userId().orElse(null), clock.instant());
        if (writeOffs.find(tenantId, h.adjustmentId()).filter(w -> DAMAGE.equals(w.reasonCode())).isPresent()) {
            damaged.destructionCancelled(tenantId, h.branchId(), id, ledgerLines(detail(tenantId, h)), TenantContext.userId().orElse(null));
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.STOCK_DESTRUCTION, id, "Cancelled the destruction " + h.docNo() + ": " + reason).before(Map.of("status", "POSTED")).after(Map.of("status", "CANCELLED")));
        return detail(tenantId, store.find(tenantId, id, false).orElseThrow());
    }

    private static List<DamagedStock.Line> ledgerLines(Detail d) {
        return d.lines().stream().map(l -> new DamagedStock.Line(l.id(), l.batchId(), new BigDecimal(l.qty()))).toList();
    }

    private Detail detail(UUID tenantId, Header h) {
        return new Detail(h.id(), h.docNo(), h.branchId(), h.branchName(), h.destroyedOn(), h.adjustmentId(), h.adjustmentNo(), h.reasonCode(), label(REASONS, h.reasonCode()), h.methodCode(), label(METHODS, h.methodCode()),
                h.location(), h.agency(), h.notes(), h.status(), h.cancelReason(), h.cancelledAt(), h.createdAt(), qty(h.totalQty()), h.version(),
                store.lines(tenantId, h.id()).stream().map(l -> new LineView(l.id(), l.lineNo(), l.adjustmentLineId(), l.batchId(), l.itemName(), l.batchNo(), l.expiry(), qty(l.qty()))).toList(),
                store.witnesses(tenantId, h.id()).stream().map(w -> new WitnessView(w.name(), w.designation())).toList());
    }

    private String label(String list, String code) {
        return lookups.options(list).stream().filter(o -> o.code().equals(code)).map(LookupLists.LookupItem::label).findFirst().orElse(code);
    }

    private Set<UUID> usable(UUID tenantId) {
        Set<UUID> all = new HashSet<>();
        branches.branches(tenantId).forEach(b -> all.add(b.id()));
        return access.usable(tenantId, TenantContext.userId().orElse(null), all);
    }

    /** A person works only at their own branches; another branch's record looks like it does not exist. */
    private void requireBranch(UUID tenantId, UUID branchId, boolean asNotFound) {
        if (!usable(tenantId).contains(branchId)) {
            throw asNotFound ? notFound() : new MarunthagamException(HttpStatus.FORBIDDEN, "DESTRUCTION_BRANCH_FORBIDDEN", "You don't work at that branch.");
        }
    }

    private String code(String value, String list, String field, String errorCode, String message) {
        if (value == null || !lookups.contains(list, value.strip())) {
            throw bad(HttpStatus.BAD_REQUEST, errorCode, message, field);
        }
        return value.strip();
    }

    private static String text(String v, int max, boolean required, String field, String code, String message) {
        String t = v == null || v.isBlank() ? null : v.strip().replaceAll("\\s+", " ");
        if (t == null) {
            if (required) {
                throw bad(HttpStatus.BAD_REQUEST, code, message, field);
            }
            return null;
        }
        if (t.length() > max || CONTROL.matcher(t).find()) {
            throw bad(HttpStatus.BAD_REQUEST, code, message, field);
        }
        return t;
    }

    private static String like(String q) {
        return q == null || q.isBlank() ? null : "%" + q.strip().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }

    private static String qty(BigDecimal v) {
        return v.setScale(3, java.math.RoundingMode.HALF_UP).toPlainString();
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "DESTRUCTION_NOT_FOUND", "This destruction record doesn't exist.");
    }

    private static MarunthagamException bad(HttpStatus status, String code, String message, String field) {
        return new MarunthagamException(status, code, message).setProperty("field", field);
    }
}
