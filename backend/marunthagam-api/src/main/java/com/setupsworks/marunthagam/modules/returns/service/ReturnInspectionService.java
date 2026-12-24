package com.setupsworks.marunthagam.modules.returns.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.returns.domain.ReturnInspectionFilter;
import com.setupsworks.marunthagam.modules.returns.domain.ReturnInspectionResult;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnRules;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnStatus;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnInspectionStore;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnInspectionStore.InspectionLine;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Return inspection (RET-08, /returns/inspection): a pharmacist records the condition of each returned line (saleable,
 * damaged, expired) before stock goes back. It records the DECISION only: no stock moves, no ledger entry, no dump
 * bucket (MKT-04); posting a return is not built.
 *
 * <p>Rules this task set itself (Prakalya to confirm; also in the module AGENTS.md):
 * <ul>
 * <li>The worklist is the lines of DRAFT returns (PENDING = no result yet). A posted or cancelled return's lines are
 * shown only once inspected (INSPECTED / ALL), read only.</li>
 * <li>The result can be recorded or changed while the return is DRAFT; once it is posted or cancelled the line is
 * frozen (409). No maker-checker.</li>
 * <li>SALEABLE sets the line's restock mark to SALEABLE; DAMAGED and EXPIRED set it to NOT_SALEABLE. The mark stays a
 * mark: nothing is restocked or moved.</li>
 * <li>An EXPIRED result is accepted without checking dates: the batch's expiry is shown beside the choice.</li>
 * <li>One person saves a line at a time: the line's version (If-Match) must match.</li>
 * <li>The optional note is at most {@code meno.returns.inspection.note-max-length} (200) characters.</li>
 * <li>Returns of every branch of the tenant are listed (no user-branch scoping of reads yet, like sales returns).</li>
 * </ul>
 */
@Service
public class ReturnInspectionService {

    public static final String VIEW = "returns.inspection.view";
    public static final String MANAGE = "returns.inspection.manage";
    static final int MONEY_SCALE = 4;

    private final ReturnInspectionStore store;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final ReturnInspectionProperties properties;
    private final Clock clock;

    ReturnInspectionService(ReturnInspectionStore store, PermissionChecker permissions, AuditRecorder audit,
            ReturnInspectionProperties properties, Clock clock) {
        this.store = store;
        this.permissions = permissions;
        this.audit = audit;
        this.properties = properties;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ what the screens receive

    @Schema(name = "ReturnInspectionLine")
    public record Line(UUID lineId, long version, int lineNo, UUID returnId, String returnNo, LocalDate returnDate,
            String returnStatus, UUID branchId, String branchName, String customerName, String salesInvoiceNo,
            UUID itemId, String itemName, String batchNo, LocalDate batchExpiry, String qty, String restockState,
            String inspectionResult, Instant inspectedAt, UUID inspectedBy, String inspectedByName,
            String inspectionNote, boolean canInspect) {
    }

    @Schema(name = "ReturnInspectionSummary")
    public record Summary(long pending, long inspected) {
    }

    @Schema(name = "ReturnInspectionPage")
    public record LinePage(List<Line> items, int page, int size, long totalItems, int totalPages, Summary summary) {
    }

    @Schema(name = "ReturnInspectionResultOption")
    public record ResultOption(String code, String label, String restockState) {
    }

    @Schema(name = "ReturnInspectionOptions")
    public record Options(List<ResultOption> results, int noteMaxLength, List<String> statuses) {
    }

    /** The list filters as the API receives them (all optional). */
    public record Filters(String status, String q, UUID branchId, LocalDate from, LocalDate to) {
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public LinePage list(Filters f, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String status = ReturnInspectionFilter.PENDING.name();
        String wanted = SalesReturnRules.blankToNull(f.status());
        if (wanted != null) {
            status = ReturnInspectionFilter.parse(wanted).orElseThrow(() -> new MarunthagamException(HttpStatus.BAD_REQUEST,
                    "RETURNS_INSPECTION_STATUS_INVALID", "Choose Pending, Inspected or All.")
                    .setProperty("field", "status")).name();
        }
        String search = SalesReturnRules.normaliseSearch(f.q());
        if (SalesReturnRules.searchTooShort(search)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_INSPECTION_SEARCH_TOO_SHORT",
                    "Type at least " + SalesReturnRules.MIN_SEARCH + " letters to search.").setProperty("field", "q");
        }
        if (!SalesReturnRules.rangeValid(f.from(), f.to())) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_INSPECTION_DATE_RANGE_INVALID",
                    "The 'from' date can't be after the 'to' date.").setProperty("field", "from");
        }
        if (f.branchId() != null && !store.branchExists(tenantId, f.branchId())) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "RETURNS_INSPECTION_BRANCH_NOT_FOUND",
                    "This branch doesn't exist.");
        }
        ReturnInspectionStore.Filter filter = new ReturnInspectionStore.Filter(status, f.branchId(),
                search == null ? null : SalesReturnRules.likePattern(search), f.from(), f.to());
        ReturnInspectionStore.Counts counts = store.counts(tenantId, filter);
        long total = switch (ReturnInspectionFilter.valueOf(status)) {
            case PENDING -> counts.pending();
            case INSPECTED -> counts.inspected();
            case ALL -> counts.pending() + counts.inspected();
        };
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<Line> rows = offset >= total ? List.of()
                : store.page(tenantId, filter, (int) offset, size).stream().map(ReturnInspectionService::line)
                        .toList();
        return new LinePage(rows, page, size, total, (int) ((total + size - 1) / size),
                new Summary(counts.pending(), counts.inspected()));
    }

    @Transactional(readOnly = true)
    public Options options() {
        permissions.require(VIEW);
        return new Options(Arrays.stream(ReturnInspectionResult.values())
                .map(r -> new ResultOption(r.name(), r.label(), r.restockState().name())).toList(),
                properties.noteMaxLength(),
                Arrays.stream(ReturnInspectionFilter.values()).map(Enum::name).toList());
    }

    // ------------------------------------------------------------------ write

    /**
     * Records or changes the result of one line while its return is a DRAFT. {@code ifMatch} is the line version the
     * screen read. Never moves stock.
     */
    @Transactional
    public Line record(UUID lineId, String result, String note, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        InspectionLine before = store.findForUpdate(tenantId, lineId).orElseThrow(() -> new MarunthagamException(
                HttpStatus.NOT_FOUND, "RETURNS_INSPECTION_LINE_NOT_FOUND", "This returned item isn't there."));
        if (Versions.fromIfMatch(ifMatch) != before.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        if (!SalesReturnStatus.DRAFT.name().equals(before.returnStatus())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "RETURNS_INSPECTION_NOT_DRAFT",
                    "This return is already closed, so its items can't be inspected again.");
        }
        ReturnInspectionResult decision = ReturnInspectionResult.parse(result)
                .orElseThrow(() -> new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_INSPECTION_RESULT_INVALID",
                        "Choose Saleable, Damaged or Expired.").setProperty("field", "result"));
        String cleanNote = clean(note);
        if (cleanNote != null && cleanNote.length() > properties.noteMaxLength()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "RETURNS_INSPECTION_NOTE_INVALID",
                    "The note can be up to " + properties.noteMaxLength() + " characters.")
                    .setProperty("field", "note");
        }
        Instant now = clock.instant();
        store.record(tenantId, lineId, decision.name(), decision.restockState().name(), cleanNote,
                TenantContext.userId().orElse(null), now);
        InspectionLine after = store.find(tenantId, lineId).orElseThrow();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.RETURN_INSPECTION, lineId,
                "Marked " + before.itemName() + " from return " + before.returnNo() + " as " + decision.label())
                .before(snapshot(before)).after(snapshot(after)));
        return line(after);
    }

    // ------------------------------------------------------------------ mapping

    private static String clean(String text) {
        if (text == null) {
            return null;
        }
        String t = text.strip();
        return t.isEmpty() ? null : t;
    }

    private static Map<String, Object> snapshot(InspectionLine l) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("inspectionResult", l.inspectionResult());
        m.put("restockState", l.restockState());
        m.put("inspectionNote", l.inspectionNote());
        return m;
    }

    private static Line line(InspectionLine l) {
        return new Line(l.lineId(), l.version(), l.lineNo(), l.returnId(), l.returnNo(), l.returnDate(),
                l.returnStatus(), l.branchId(), l.branchName(), l.customerName(), l.salesInvoiceNo(), l.itemId(),
                l.itemName(), l.batchNo(), l.batchExpiry(), qty(l.qty()), l.restockState(), l.inspectionResult(),
                l.inspectedAt(), l.inspectedBy(), l.inspectedByName(), l.inspectionNote(),
                SalesReturnStatus.DRAFT.name().equals(l.returnStatus()));
    }

    private static String qty(BigDecimal v) {
        return v.setScale(MONEY_SCALE, RoundingMode.HALF_UP).toPlainString();
    }
}
