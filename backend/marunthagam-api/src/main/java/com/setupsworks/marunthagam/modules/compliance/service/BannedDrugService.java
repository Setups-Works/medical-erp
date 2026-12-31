package com.setupsworks.marunthagam.modules.compliance.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.compliance.domain.BannedDrug;
import com.setupsworks.marunthagam.modules.compliance.domain.BannedDrug.Notice;
import com.setupsworks.marunthagam.modules.compliance.domain.BannedDrugRules;
import com.setupsworks.marunthagam.modules.compliance.domain.BannedDrugRules.Kind;
import com.setupsworks.marunthagam.modules.compliance.domain.BannedDrugRules.Status;
import com.setupsworks.marunthagam.modules.compliance.dto.request.BannedDrugLiftRequest;
import com.setupsworks.marunthagam.modules.compliance.dto.request.BannedDrugMatchDismissRequest;
import com.setupsworks.marunthagam.modules.compliance.dto.request.BannedDrugRequest;
import com.setupsworks.marunthagam.modules.compliance.dto.response.BannedDrugCheckResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.BannedDrugChoiceResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.BannedDrugLimitsResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.BannedDrugMatchesResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.BannedDrugOptionsResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.BannedDrugPageResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.BannedDrugResponse;
import com.setupsworks.marunthagam.modules.compliance.mapper.BannedDrugMapper;
import com.setupsworks.marunthagam.modules.compliance.repository.BannedDrugRepository;
import com.setupsworks.marunthagam.modules.compliance.repository.BannedDrugSpecifications;
import com.setupsworks.marunthagam.modules.compliance.repository.ComplianceMedicineRepository;
import com.setupsworks.marunthagam.modules.compliance.repository.OfficialBannedRepository;
import com.setupsworks.marunthagam.modules.compliance.repository.OfficialBannedRepository.ListState;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The banned / recalled drug list (/compliance/banned-drugs, CAT-12, CMP-06). The controller checks the
 * permission. The list starts empty: the pharmacy records entries from official notices. An entry is never edited or
 * deleted; lifting it (with a date and a note) is the only change. While an entry linked to a medicine is active, that
 * medicine (or batch) can't be sold, ordered or taken into stock: {@link ProhibitedStockService} answers sales, purchase
 * and inventory (mode ENFORCED). An entry with no linked medicine blocks nothing. The official list staff load is only compared by salts
 * ({@link #matches}): the pharmacist then records the entry or dismisses the match (R-28).
 */
@Service
public class BannedDrugService {

    /** Sales, wholesale and purchase refuse what an active entry covers (CAT-12). */
    public static final String MODE_ENFORCED = "ENFORCED";
    private static final String NOTICE_INDEX = "ux_banned_drug_active_notice";
    /** How the index above stores "no medicine". */
    private static final UUID NO_ITEM = new UUID(0, 0);

    private final BannedDrugRepository drugs;
    private final OfficialBannedRepository official;
    private final ComplianceMedicineRepository medicines;
    private final BannedDrugMapper mapper;
    private final CatalogFacade catalog;
    private final BannedDrugProperties props;
    private final AuditRecorder audit;
    private final Clock clock;

    BannedDrugService(BannedDrugRepository drugs, OfficialBannedRepository official,
            ComplianceMedicineRepository medicines, BannedDrugMapper mapper, CatalogFacade catalog,
            BannedDrugProperties props, AuditRecorder audit, Clock clock) {
        this.drugs = drugs;
        this.official = official;
        this.medicines = medicines;
        this.mapper = mapper;
        this.catalog = catalog;
        this.props = props;
        this.audit = audit;
        this.clock = clock;
    }

    /** {@code replayed}: an earlier create with the same Idempotency-Key was returned. */
    public record Created(BannedDrugResponse entry, boolean replayed) {
    }

    /** The list's filters as the query string sent them. */
    public record Filters(String q, String kind, String status, UUID itemId, LocalDate from, LocalDate to) {
    }

    @Transactional(readOnly = true)
    public BannedDrugPageResponse list(Filters f, Integer page, Integer size) {
        UUID tenantId = TenantContext.requireTenantId();
        int pageNo = page == null ? 0 : page;
        int pageSize = size == null ? props.defaultPageSize() : size;
        if (pageNo < 0 || pageSize < 1 || pageSize > props.maxPageSize()) {
            throw new MarunthagamException(ErrorKind.INVALID, "COMMON_VALIDATION_FAILED",
                    "Choose a page size from 1 to " + props.maxPageSize() + ".").setProperty("field", "size");
        }
        String q = BannedDrugRules.tidy(f.q());
        if (q != null && q.length() < props.minSearchLength()) {
            throw new MarunthagamException(ErrorKind.INVALID, "COMPLIANCE_BANNED_SEARCH_TOO_SHORT",
                    "Type at least " + props.minSearchLength() + " characters to search.").setProperty("field", "q");
        }
        Kind kind = null;
        if (f.kind() != null && !f.kind().isBlank() && !"ALL".equalsIgnoreCase(f.kind().strip())) {
            kind = Kind.parse(f.kind()).orElseThrow(() -> new MarunthagamException(ErrorKind.INVALID,
                    "COMPLIANCE_BANNED_KIND_INVALID", "Kind must be one of " + names(Kind.values()) + ".")
                    .setProperty("field", "kind"));
        }
        // Default is the entries that matter now; ALL shows lifted ones too.
        Status status = Status.ACTIVE;
        if (f.status() != null && !f.status().isBlank()) {
            if ("ALL".equalsIgnoreCase(f.status().strip())) {
                status = null;
            } else {
                status = Status.parse(f.status()).orElseThrow(() -> new MarunthagamException(ErrorKind.INVALID,
                        "COMPLIANCE_BANNED_STATUS_INVALID",
                        "Status must be one of " + names(Status.values()) + ", or ALL.").setProperty("field", "status"));
            }
        }
        if (f.from() != null && f.to() != null && f.from().isAfter(f.to())) {
            throw new MarunthagamException(ErrorKind.INVALID, "COMPLIANCE_BANNED_DATE_RANGE_INVALID",
                    "The from date can't be after the to date.").setProperty("field", "from");
        }
        Page<BannedDrug> found = drugs.findAll(BannedDrugSpecifications.matching(tenantId,
                new BannedDrugSpecifications.Filter(q, kind, status, f.itemId(), f.from(), f.to())),
                Paging.at(pageNo, pageSize));
        return new BannedDrugPageResponse(found.getContent().stream().map(mapper::toResponse).toList(), pageNo, pageSize,
                found.getTotalElements(), found.getTotalPages(), mapper.toSummary(drugs.counts(tenantId)));
    }

    @Transactional(readOnly = true)
    public BannedDrugOptionsResponse options() {
        return new BannedDrugOptionsResponse(
                Arrays.stream(Kind.values()).map(k -> new BannedDrugChoiceResponse(k.name(), k.label())).toList(),
                Arrays.stream(Status.values()).map(s -> new BannedDrugChoiceResponse(s.name(), s.label())).toList(),
                new BannedDrugLimitsResponse(props.minSearchLength(), props.defaultPageSize(), props.maxPageSize(),
                        BannedDrugRules.TITLE_MAX, BannedDrugRules.BATCH_MAX, BannedDrugRules.REFERENCE_MAX,
                        BannedDrugRules.SOURCE_MAX, BannedDrugRules.REASON_MAX, BannedDrugRules.LIFT_NOTE_MIN,
                        BannedDrugRules.LIFT_NOTE_MAX),
                MODE_ENFORCED);
    }

    @Transactional(readOnly = true)
    public BannedDrugResponse get(UUID id) {
        return mapper.toResponse(drugs.findByTenantIdAndId(TenantContext.requireTenantId(), id)
                .orElseThrow(BannedDrugService::notFound));
    }

    /**
     * For the screens: the active entries covering this medicine (and batch), which billing and purchase refuse.
     */
    @Transactional(readOnly = true)
    public BannedDrugCheckResponse check(UUID itemId, String batchNo) {
        String batch = BannedDrugRules.tidy(batchNo);
        List<BannedDrugResponse> matches = drugs.activeFor(TenantContext.requireTenantId(), itemId,
                batch == null ? "" : batch).stream().map(mapper::toResponse).toList();
        return new BannedDrugCheckResponse(itemId, batch, !matches.isEmpty(), MODE_ENFORCED, matches);
    }

    /** This business's medicines with the salts of a notice on the official list, still waiting for a decision. */
    @Transactional(readOnly = true)
    public BannedDrugMatchesResponse matches() {
        UUID tenantId = TenantContext.requireTenantId();
        ListState list = official.state().orElse(null);
        if (list == null) {
            return new BannedDrugMatchesResponse(false, null, 0, 0, List.of());
        }
        if (!list.getLoaded()) {
            return new BannedDrugMatchesResponse(false, list.getSourceDate(), list.getNotices(), 0, List.of());
        }
        return new BannedDrugMatchesResponse(true, list.getSourceDate(), list.getNotices(), official.countOpen(tenantId),
                official.open(tenantId, props.defaultPageSize()).stream().map(mapper::toMatch).toList());
    }

    @Transactional
    public void dismiss(BannedDrugMatchDismissRequest request) {
        UUID tenantId = TenantContext.requireTenantId();
        String text = BannedDrugRules.tidy(request.note());
        if (text == null || text.length() < BannedDrugRules.LIFT_NOTE_MIN) {
            throw new MarunthagamException(ErrorKind.INVALID, "COMMON_VALIDATION_FAILED",
                    "Write why it is not the same medicine.").setProperty("field", "note");
        }
        if (official.dismiss(tenantId, request.noticeId(), request.itemId(), text, userId(), clock.instant()) == 0) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "COMPLIANCE_BANNED_MATCH_NOT_FOUND",
                    "This match is no longer on the list.");
        }
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("noticeId", request.noticeId().toString());
        after.put("itemId", request.itemId().toString());
        after.put("note", text);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.BANNED_DRUG, request.itemId(),
                "Turned down an official banned list match").after(after));
    }

    @Transactional
    public Created create(BannedDrugRequest request, UUID idempotencyKey) {
        UUID tenantId = TenantContext.requireTenantId();
        Kind kind = Kind.parse(request.kind()).orElseThrow(() -> new MarunthagamException(ErrorKind.INVALID,
                "COMMON_VALIDATION_FAILED", "Choose banned or recalled.").setProperty("field", "kind"));
        Notice notice = new Notice(kind, BannedDrugRules.tidy(request.title()), BannedDrugRules.tidy(request.batchNo()),
                BannedDrugRules.tidy(request.referenceNo()), request.notifiedOn(),
                BannedDrugRules.tidy(request.sourceNote()), BannedDrugRules.tidy(request.reason()));
        if (idempotencyKey != null) {
            drugs.lock("compliance-banned-drug:" + tenantId + ":" + idempotencyKey);
            BannedDrug earlier = drugs.findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return replay(earlier, notice);
            }
        }
        BannedDrugRules.batch(kind, notice.batchNo());
        BannedDrugRules.notifiedOn(notice.notifiedOn(), BannedDrugRules.today(clock));
        UUID itemId = request.itemId();
        if (itemId != null && catalog.findItem(itemId).isEmpty()) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "COMPLIANCE_BANNED_ITEM_NOT_FOUND",
                    "This medicine doesn't exist.").setProperty("field", "itemId");
        }
        if (drugs.activeDuplicate(tenantId, kind, notice.title(), itemId == null ? NO_ITEM : itemId, NO_ITEM,
                notice.batchNo() == null ? "" : notice.batchNo(), notice.referenceNo())) {
            throw duplicate();
        }
        BannedDrug saved = insert(new BannedDrug(tenantId, notice,
                itemId == null ? null : medicines.getReferenceById(itemId), idempotencyKey, userId(), clock.instant()));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.BANNED_DRUG, saved.getId(),
                "Recorded " + kind.label().toLowerCase(Locale.ROOT) + " drug " + saved.getTitle())
                .after(auditValues(saved)));
        return new Created(mapper.toResponse(saved), false);
    }

    @Transactional
    public BannedDrugResponse lift(UUID id, BannedDrugLiftRequest request, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        BannedDrug drug = drugs.findForUpdate(tenantId, id).orElseThrow(BannedDrugService::notFound);
        if (drug.getStatus() == Status.LIFTED) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMPLIANCE_BANNED_ALREADY_LIFTED",
                    "This entry has already been lifted.");
        }
        if (drug.getVersion() != version) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        BannedDrugRules.liftedOn(request.liftedOn(), drug.getNotifiedOn(), BannedDrugRules.today(clock));
        String note = BannedDrugRules.tidy(request.note());
        if (note == null || note.length() < BannedDrugRules.LIFT_NOTE_MIN || note.length() > BannedDrugRules.LIFT_NOTE_MAX) {
            throw new MarunthagamException(ErrorKind.INVALID, "COMMON_VALIDATION_FAILED",
                    "Write a note of " + BannedDrugRules.LIFT_NOTE_MIN + " to " + BannedDrugRules.LIFT_NOTE_MAX
                            + " characters.").setProperty("field", "note");
        }
        drug.lift(request.liftedOn(), note, userId(), clock.instant());
        drugs.saveAndFlush(drug);
        Map<String, Object> before = new LinkedHashMap<>();
        before.put("status", Status.ACTIVE.name());
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("status", drug.getStatus().name());
        after.put("liftedOn", String.valueOf(drug.getLiftedOn()));
        after.put("liftedNote", drug.getLiftedNote());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.BANNED_DRUG, id, "Lifted " + drug.getTitle())
                .before(before).after(after));
        return mapper.toResponse(drug);
    }

    /** Writes at once, so the same notice another save took between the check and this insert is answered here. */
    private BannedDrug insert(BannedDrug drug) {
        try {
            return drugs.saveAndFlush(drug);
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains(NOTICE_INDEX)) {
                throw duplicate();
            }
            throw e;
        }
    }

    /** The same key with a different notice is a client bug, not a retry. */
    private Created replay(BannedDrug earlier, Notice notice) {
        boolean same = earlier.getKind() == notice.kind() && earlier.getTitle().equalsIgnoreCase(notice.title())
                && Objects.equals(earlier.getBatchNo(), notice.batchNo())
                && earlier.getReferenceNo().equalsIgnoreCase(notice.referenceNo());
        if (!same) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "COMMON_IDEMPOTENCY_MISMATCH",
                    "This request key was already used for a different entry.");
        }
        return new Created(mapper.toResponse(earlier), true);
    }

    private static UUID userId() {
        return TenantContext.userId().orElse(null);
    }

    private static Map<String, Object> auditValues(BannedDrug d) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("kind", d.getKind().name());
        m.put("title", d.getTitle());
        m.put("itemId", d.getItem() == null ? null : d.getItem().getId().toString());
        m.put("batchNo", d.getBatchNo());
        m.put("referenceNo", d.getReferenceNo());
        m.put("notifiedOn", String.valueOf(d.getNotifiedOn()));
        m.put("sourceNote", d.getSourceNote());
        m.put("reason", d.getReason());
        m.put("status", d.getStatus().name());
        return m;
    }

    private static String names(Enum<?>[] values) {
        return String.join(", ", Arrays.stream(values).map(Enum::name).toList());
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "COMPLIANCE_BANNED_NOT_FOUND", "This entry doesn't exist.");
    }

    private static MarunthagamException duplicate() {
        return new MarunthagamException(ErrorKind.CONFLICT, "COMPLIANCE_BANNED_DUPLICATE",
                "This notice is already on the list for this medicine and batch.");
    }
}
