package com.setupsworks.marunthagam.modules.compliance.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.compliance.domain.BannedDrugRules;
import com.setupsworks.marunthagam.modules.compliance.domain.BannedDrugRules.Kind;
import com.setupsworks.marunthagam.modules.compliance.domain.BannedDrugRules.Status;
import com.setupsworks.marunthagam.modules.compliance.repository.BannedDrugStore;
import com.setupsworks.marunthagam.modules.compliance.repository.OfficialBannedStore;
import com.setupsworks.marunthagam.modules.compliance.repository.BannedDrugStore.Row;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The banned / recalled drug list (/compliance/banned-drugs, CAT-12, CMP-06). Read needs
 * {@code compliance.banned.view}, recording and lifting need {@code compliance.banned.manage}. The list starts empty:
 * the pharmacy records entries from official notices. An entry is never edited or deleted; lifting it (with a date and
 * a note) is the only change. While an entry linked to a medicine is active, that medicine (or batch) can't be sold,
 * ordered or taken into stock: {@link ProhibitedStockService} answers sales, purchase and inventory (mode ENFORCED).
 * An entry with no linked medicine blocks nothing. The official list staff load is only compared by salts
 * ({@link #matches}): the pharmacist then records the entry or dismisses the match (R-28).
 */
@Service
public class BannedDrugService {

    static final String VIEW = "compliance.banned.view";
    static final String MANAGE = "compliance.banned.manage";
    /** Sales, wholesale and purchase refuse what an active entry covers (CAT-12). */
    public static final String MODE_ENFORCED = "ENFORCED";

    private final BannedDrugStore store;
    private final OfficialBannedStore official;
    private final CatalogFacade catalog;
    private final BannedDrugProperties props;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    BannedDrugService(BannedDrugStore store, OfficialBannedStore official, CatalogFacade catalog, BannedDrugProperties props,
            PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.official = official;
        this.catalog = catalog;
        this.props = props;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    public record BannedDrug(UUID id, String kind, String title, UUID itemId, String itemName, String batchNo,
            String referenceNo, LocalDate notifiedOn, String sourceNote, String reason, String status,
            LocalDate liftedOn, String liftedNote, Instant createdAt, Instant updatedAt, long version) {
    }

    /** Counts over the whole list, whatever filter is on. */
    public record BannedDrugSummary(long activeBanned, long activeRecalled, long lifted) {
    }

    /** API_GUIDELINES.md page envelope plus the counts. */
    public record BannedDrugPage(List<BannedDrug> items, int page, int size, long totalItems, int totalPages, BannedDrugSummary summary) {
    }

    public record BannedDrugChoice(String code, String label) {
    }

    public record BannedDrugLimits(int minSearchLength, int defaultPageSize, int maxPageSize, int titleMax, int batchNoMax,
            int referenceNoMax, int sourceNoteMax, int reasonMax, int liftNoteMin, int liftNoteMax) {
    }

    /** What the screen needs that is data, not code. {@code mode}: ENFORCED, billing and purchase refuse what the list covers. */
    public record BannedDrugOptions(List<BannedDrugChoice> kinds, List<BannedDrugChoice> statuses, BannedDrugLimits limits, String mode) {
    }

    /** {@code matches} are the ACTIVE entries covering the medicine (and batch); {@code blocked} = any match. */
    public record BannedDrugCheck(UUID itemId, String batchNo, boolean blocked, String mode, List<BannedDrug> matches) {
    }

    public record NewBannedDrug(String kind, String title, UUID itemId, String batchNo, String referenceNo,
            LocalDate notifiedOn, String sourceNote, String reason) {
    }

    public record Lift(LocalDate liftedOn, String note, long version) {
    }

    /** {@code replayed}: an earlier create with the same Idempotency-Key was returned. */
    public record Created(BannedDrug entry, boolean replayed) {
    }

    public record Filters(String q, String kind, String status, UUID itemId, LocalDate from, LocalDate to) {
    }

    @Transactional(readOnly = true)
    public BannedDrugPage list(Filters f, Integer page, Integer size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        int pageNo = page == null ? 0 : page;
        int pageSize = size == null ? props.defaultPageSize() : size;
        if (pageNo < 0 || pageSize < 1 || pageSize > props.maxPageSize()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMMON_VALIDATION_FAILED",
                    "Choose a page size from 1 to " + props.maxPageSize() + ".").setProperty("field", "size");
        }
        String q = BannedDrugRules.tidy(f.q());
        if (q != null && q.length() < props.minSearchLength()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMPLIANCE_BANNED_SEARCH_TOO_SHORT",
                    "Type at least " + props.minSearchLength() + " characters to search.").setProperty("field", "q");
        }
        String kind = null;
        if (f.kind() != null && !f.kind().isBlank() && !"ALL".equalsIgnoreCase(f.kind().strip())) {
            kind = Kind.parse(f.kind()).orElseThrow(() -> new MarunthagamException(HttpStatus.BAD_REQUEST,
                    "COMPLIANCE_BANNED_KIND_INVALID", "Kind must be one of " + names(Kind.values()) + ".")
                    .setProperty("field", "kind")).name();
        }
        // Default is the entries that matter now; ALL shows lifted ones too.
        String status = Status.ACTIVE.name();
        if (f.status() != null && !f.status().isBlank()) {
            if ("ALL".equalsIgnoreCase(f.status().strip())) {
                status = null;
            } else {
                status = Status.parse(f.status()).orElseThrow(() -> new MarunthagamException(HttpStatus.BAD_REQUEST,
                        "COMPLIANCE_BANNED_STATUS_INVALID",
                        "Status must be one of " + names(Status.values()) + ", or ALL.").setProperty("field", "status"))
                        .name();
            }
        }
        if (f.from() != null && f.to() != null && f.from().isAfter(f.to())) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMPLIANCE_BANNED_DATE_RANGE_INVALID",
                    "The from date can't be after the to date.").setProperty("field", "from");
        }
        long offset = (long) pageNo * pageSize; // long: page * size from the query string must not wrap
        BannedDrugStore.Page rows = store.page(tenantId,
                new BannedDrugStore.Filters(q, kind, status, f.itemId(), f.from(), f.to()),
                (int) Math.min(offset, Integer.MAX_VALUE), pageSize);
        BannedDrugStore.Counts c = store.counts(tenantId);
        int totalPages = (int) ((rows.total() + pageSize - 1) / pageSize);
        return new BannedDrugPage(rows.rows().stream().map(BannedDrugService::view).toList(), pageNo, pageSize,
                rows.total(), totalPages, new BannedDrugSummary(c.activeBanned(), c.activeRecalled(), c.lifted()));
    }

    @Transactional(readOnly = true)
    public BannedDrugOptions options() {
        permissions.require(VIEW);
        return new BannedDrugOptions(
                Arrays.stream(Kind.values()).map(k -> new BannedDrugChoice(k.name(), k.label())).toList(),
                Arrays.stream(Status.values()).map(s -> new BannedDrugChoice(s.name(), s.label())).toList(),
                new BannedDrugLimits(props.minSearchLength(), props.defaultPageSize(), props.maxPageSize(),
                        BannedDrugRules.TITLE_MAX, BannedDrugRules.BATCH_MAX, BannedDrugRules.REFERENCE_MAX,
                        BannedDrugRules.SOURCE_MAX, BannedDrugRules.REASON_MAX, BannedDrugRules.LIFT_NOTE_MIN,
                        BannedDrugRules.LIFT_NOTE_MAX),
                MODE_ENFORCED);
    }

    @Transactional(readOnly = true)
    public BannedDrug get(UUID id) {
        permissions.require(VIEW);
        return view(store.find(TenantContext.requireTenantId(), id, false).orElseThrow(BannedDrugService::notFound));
    }

    /**
     * For the screens: the active entries covering this medicine (and batch), which billing and purchase refuse.
     */
    @Transactional(readOnly = true)
    public BannedDrugCheck check(UUID itemId, String batchNo) {
        permissions.require(VIEW);
        String batch = BannedDrugRules.tidy(batchNo);
        List<BannedDrug> matches = store.activeFor(TenantContext.requireTenantId(), itemId, batch).stream()
                .map(BannedDrugService::view).toList();
        return new BannedDrugCheck(itemId, batch, !matches.isEmpty(), MODE_ENFORCED, matches);
    }

    /** {@code items}: the newest notices first, at most a page; dealing with one brings up the next. */
    public record BannedDrugMatches(boolean listLoaded, LocalDate listDate, int notices, long total,
            List<OfficialBannedStore.BannedDrugMatch> items) {
    }

    /** This business's medicines with the salts of a notice on the official list, still waiting for a decision. */
    @Transactional(readOnly = true)
    public BannedDrugMatches matches() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        OfficialBannedStore.ListState list = official.state();
        return new BannedDrugMatches(list.loaded(), list.sourceDate(), list.notices(),
                list.loaded() ? official.countOpen(tenantId) : 0,
                list.loaded() ? official.open(tenantId, props.defaultPageSize()) : List.of());
    }

    @Transactional
    public void dismiss(UUID noticeId, UUID itemId, String note) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        String text = BannedDrugRules.tidy(note);
        if (text == null || text.length() < BannedDrugRules.LIFT_NOTE_MIN) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMMON_VALIDATION_FAILED",
                    "Write why it is not the same medicine.").setProperty("field", "note");
        }
        if (!official.dismiss(tenantId, noticeId, itemId, text, TenantContext.userId().orElse(null), clock.instant())) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "COMPLIANCE_BANNED_MATCH_NOT_FOUND",
                    "This match is no longer on the list.");
        }
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("noticeId", noticeId.toString());
        after.put("itemId", itemId.toString());
        after.put("note", text);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.BANNED_DRUG, itemId,
                "Turned down an official banned list match").after(after));
    }

    @Transactional
    public Created create(NewBannedDrug c, UUID idempotencyKey) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Kind kind = Kind.parse(c.kind()).orElseThrow(() -> new MarunthagamException(HttpStatus.BAD_REQUEST,
                "COMMON_VALIDATION_FAILED", "Choose banned or recalled.").setProperty("field", "kind"));
        String title = BannedDrugRules.tidy(c.title());
        String batchNo = BannedDrugRules.tidy(c.batchNo());
        String reference = BannedDrugRules.tidy(c.referenceNo());
        if (idempotencyKey != null) {
            Row earlier = store.findByIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return replay(earlier, kind, title, batchNo, reference);
            }
        }
        BannedDrugRules.batch(kind, batchNo);
        BannedDrugRules.notifiedOn(c.notifiedOn(), BannedDrugRules.today(clock));
        if (c.itemId() != null && catalog.findItem(c.itemId()).isEmpty()) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "COMPLIANCE_BANNED_ITEM_NOT_FOUND",
                    "This medicine doesn't exist.").setProperty("field", "itemId");
        }
        if (store.activeDuplicate(tenantId, kind.name(), title, c.itemId(), batchNo, reference)) {
            throw duplicate();
        }
        UUID id;
        try {
            id = store.insert(tenantId, new BannedDrugStore.NewEntry(kind.name(), title, c.itemId(), batchNo,
                    reference, c.notifiedOn(), BannedDrugRules.tidy(c.sourceNote()), BannedDrugRules.tidy(c.reason()),
                    idempotencyKey), TenantContext.userId().orElse(null), clock.instant());
        } catch (DuplicateKeyException e) {
            // Another save took the notice (or the key) between the check and the insert.
            Row earlier = idempotencyKey == null ? null
                    : store.findByIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return replay(earlier, kind, title, batchNo, reference);
            }
            throw duplicate();
        }
        Row saved = store.find(tenantId, id, false).orElseThrow(BannedDrugService::notFound);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.BANNED_DRUG, id,
                "Recorded " + kind.label().toLowerCase(java.util.Locale.ROOT) + " drug " + title)
                .after(auditValues(saved)));
        return new Created(view(saved), false);
    }

    @Transactional
    public BannedDrug lift(UUID id, Lift c) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Row current = store.find(tenantId, id, true).orElseThrow(BannedDrugService::notFound);
        if (Status.LIFTED.name().equals(current.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMPLIANCE_BANNED_ALREADY_LIFTED",
                    "This entry has already been lifted.");
        }
        if (current.version() != c.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        BannedDrugRules.liftedOn(c.liftedOn(), current.notifiedOn(), BannedDrugRules.today(clock));
        String note = BannedDrugRules.tidy(c.note());
        if (note == null || note.length() < BannedDrugRules.LIFT_NOTE_MIN || note.length() > BannedDrugRules.LIFT_NOTE_MAX) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMMON_VALIDATION_FAILED",
                    "Write a note of " + BannedDrugRules.LIFT_NOTE_MIN + " to " + BannedDrugRules.LIFT_NOTE_MAX
                            + " characters.").setProperty("field", "note");
        }
        store.lift(tenantId, id, c.liftedOn(), note, TenantContext.userId().orElse(null), clock.instant());
        Row saved = store.find(tenantId, id, false).orElseThrow(BannedDrugService::notFound);
        Map<String, Object> before = new LinkedHashMap<>();
        before.put("status", current.status());
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("status", saved.status());
        after.put("liftedOn", String.valueOf(saved.liftedOn()));
        after.put("liftedNote", saved.liftedNote());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.BANNED_DRUG, id, "Lifted " + saved.title())
                .before(before).after(after));
        return view(saved);
    }

    /** The same key with a different notice is a client bug, not a retry. */
    private Created replay(Row earlier, Kind kind, String title, String batchNo, String reference) {
        boolean same = earlier.kind().equals(kind.name()) && earlier.title().equalsIgnoreCase(title)
                && java.util.Objects.equals(earlier.batchNo(), batchNo)
                && earlier.referenceNo().equalsIgnoreCase(reference);
        if (!same) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMMON_IDEMPOTENCY_MISMATCH",
                    "This request key was already used for a different entry.");
        }
        return new Created(view(earlier), true);
    }

    private static BannedDrug view(Row r) {
        return new BannedDrug(r.id(), r.kind(), r.title(), r.itemId(), r.itemName(), r.batchNo(), r.referenceNo(),
                r.notifiedOn(), r.sourceNote(), r.reason(), r.status(), r.liftedOn(), r.liftedNote(), r.createdAt(),
                r.updatedAt(), r.version());
    }

    private static Map<String, Object> auditValues(Row r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("kind", r.kind());
        m.put("title", r.title());
        m.put("itemId", r.itemId() == null ? null : r.itemId().toString());
        m.put("batchNo", r.batchNo());
        m.put("referenceNo", r.referenceNo());
        m.put("notifiedOn", String.valueOf(r.notifiedOn()));
        m.put("sourceNote", r.sourceNote());
        m.put("reason", r.reason());
        m.put("status", r.status());
        return m;
    }

    private static String names(Enum<?>[] values) {
        return String.join(", ", Arrays.stream(values).map(Enum::name).toList());
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "COMPLIANCE_BANNED_NOT_FOUND", "This entry doesn't exist.");
    }

    private static MarunthagamException duplicate() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMPLIANCE_BANNED_DUPLICATE",
                "This notice is already on the list for this medicine and batch.");
    }
}
