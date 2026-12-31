package com.setupsworks.marunthagam.modules.returns.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.returns.domain.ReturnInspectionFilter;
import com.setupsworks.marunthagam.modules.returns.domain.ReturnInspectionResult;
import com.setupsworks.marunthagam.modules.returns.domain.ReturnStaff;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturn;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnLine;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnRules;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnStatus;
import com.setupsworks.marunthagam.modules.returns.dto.request.ReturnInspectionRequest;
import com.setupsworks.marunthagam.modules.returns.dto.response.ReturnInspectionLineResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.ReturnInspectionOptionsResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.ReturnInspectionPageResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.ReturnInspectionResultResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.ReturnInspectionSummaryResponse;
import com.setupsworks.marunthagam.modules.returns.mapper.ReturnInspectionMapper;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnInspectionSpecifications;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnPlaceRepository;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnStaffRepository;
import com.setupsworks.marunthagam.modules.returns.repository.SalesReturnLineRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Page;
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

    private final SalesReturnLineRepository lines;
    private final ReturnPlaceRepository places;
    private final ReturnStaffRepository staff;
    private final ReturnInspectionMapper mapper;
    private final AuditRecorder audit;
    private final ReturnInspectionProperties properties;
    private final Clock clock;

    ReturnInspectionService(SalesReturnLineRepository lines, ReturnPlaceRepository places,
            ReturnStaffRepository staff, ReturnInspectionMapper mapper, AuditRecorder audit,
            ReturnInspectionProperties properties, Clock clock) {
        this.lines = lines;
        this.places = places;
        this.staff = staff;
        this.mapper = mapper;
        this.audit = audit;
        this.properties = properties;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ what the screens receive

    /** The list filters as the API receives them (all optional). */
    public record Filters(String status, String q, UUID branchId, LocalDate from, LocalDate to) {
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public ReturnInspectionPageResponse list(Filters f, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        ReturnInspectionFilter tab = ReturnInspectionFilter.PENDING;
        String wanted = SalesReturnRules.blankToNull(f.status());
        if (wanted != null) {
            tab = ReturnInspectionFilter.parse(wanted).orElseThrow(() -> new MarunthagamException(ErrorKind.INVALID,
                    "RETURNS_INSPECTION_STATUS_INVALID", "Choose Pending, Inspected or All.")
                    .setProperty("field", "status"));
        }
        String search = SalesReturnRules.normaliseSearch(f.q());
        if (SalesReturnRules.searchTooShort(search)) {
            throw new MarunthagamException(ErrorKind.INVALID, "RETURNS_INSPECTION_SEARCH_TOO_SHORT",
                    "Type at least " + SalesReturnRules.MIN_SEARCH + " letters to search.").setProperty("field", "q");
        }
        if (!SalesReturnRules.rangeValid(f.from(), f.to())) {
            throw new MarunthagamException(ErrorKind.INVALID, "RETURNS_INSPECTION_DATE_RANGE_INVALID",
                    "The 'from' date can't be after the 'to' date.").setProperty("field", "from");
        }
        if (f.branchId() != null && !places.existsByTenantIdAndId(tenantId, f.branchId())) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "RETURNS_INSPECTION_BRANCH_NOT_FOUND",
                    "This branch doesn't exist.");
        }
        ReturnInspectionSpecifications.Filter filter = new ReturnInspectionSpecifications.Filter(f.branchId(), search,
                f.from(), f.to());
        Page<SalesReturnLine> found = lines.findAll(ReturnInspectionSpecifications.matching(tenantId, tab, filter),
                Paging.at(page, size));
        Map<UUID, String> names = names(tenantId, found.getContent());
        return new ReturnInspectionPageResponse(found.map(l -> line(l, names)).getContent(), page, size,
                found.getTotalElements(), found.getTotalPages(), new ReturnInspectionSummaryResponse(
                        lines.count(ReturnInspectionSpecifications.matching(tenantId, ReturnInspectionFilter.PENDING, filter)),
                        lines.count(ReturnInspectionSpecifications.matching(tenantId, ReturnInspectionFilter.INSPECTED, filter))));
    }

    @Transactional(readOnly = true)
    public ReturnInspectionOptionsResponse options() {
        return new ReturnInspectionOptionsResponse(Arrays.stream(ReturnInspectionResult.values())
                .map(r -> new ReturnInspectionResultResponse(r.name(), r.label(), r.restockState().name())).toList(),
                properties.noteMaxLength(),
                Arrays.stream(ReturnInspectionFilter.values()).map(Enum::name).toList());
    }

    // ------------------------------------------------------------------ write

    /**
     * Records or changes the result of one line while its return is a DRAFT. {@code version} is the line version the
     * screen read. Never moves stock.
     */
    @Transactional
    public ReturnInspectionLineResponse record(UUID lineId, ReturnInspectionRequest wanted, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        SalesReturnLine line = lines.findForUpdate(tenantId, lineId).orElseThrow(() -> new MarunthagamException(
                ErrorKind.NOT_FOUND, "RETURNS_INSPECTION_LINE_NOT_FOUND", "This returned item isn't there."));
        if (version != line.getVersion()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        SalesReturn goods = line.getSalesReturn();
        if (goods.getStatus() != SalesReturnStatus.DRAFT) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "RETURNS_INSPECTION_NOT_DRAFT",
                    "This return is already closed, so its items can't be inspected again.");
        }
        ReturnInspectionResult decision = ReturnInspectionResult.parse(wanted.result())
                .orElseThrow(() -> new MarunthagamException(ErrorKind.INVALID, "RETURNS_INSPECTION_RESULT_INVALID",
                        "Choose Saleable, Damaged or Expired.").setProperty("field", "result"));
        String note = clean(wanted.note());
        if (note != null && note.length() > properties.noteMaxLength()) {
            throw new MarunthagamException(ErrorKind.INVALID, "RETURNS_INSPECTION_NOTE_INVALID",
                    "The note can be up to " + properties.noteMaxLength() + " characters.")
                    .setProperty("field", "note");
        }
        Map<String, Object> before = snapshot(line);
        line.inspect(decision, note, TenantContext.userId().orElse(null), clock.instant());
        lines.flush();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.RETURN_INSPECTION, lineId,
                "Marked " + line.getItemName() + " from return " + goods.getReturnNo() + " as " + decision.label())
                .before(before).after(snapshot(line)));
        return line(line, names(tenantId, List.of(line)));
    }

    // ------------------------------------------------------------------ mapping

    private static String clean(String text) {
        if (text == null) {
            return null;
        }
        String t = text.strip();
        return t.isEmpty() ? null : t;
    }

    private static Map<String, Object> snapshot(SalesReturnLine l) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("inspectionResult", l.getInspectionResult() == null ? null : l.getInspectionResult().name());
        m.put("restockState", l.getRestockState().name());
        m.put("inspectionNote", l.getInspectionNote());
        return m;
    }

    private Map<UUID, String> names(UUID tenantId, List<SalesReturnLine> inspected) {
        return staff.findByTenantIdAndIdIn(tenantId, inspected.stream().map(SalesReturnLine::getInspectedBy)
                .filter(Objects::nonNull).distinct().toList()).stream()
                .collect(Collectors.toMap(ReturnStaff::getId, ReturnStaff::getFullName));
    }

    private ReturnInspectionLineResponse line(SalesReturnLine l, Map<UUID, String> names) {
        return mapper.toLine(l, l.getInspectedBy() == null ? null : names.get(l.getInspectedBy()),
                l.getSalesReturn().getStatus() == SalesReturnStatus.DRAFT);
    }
}
