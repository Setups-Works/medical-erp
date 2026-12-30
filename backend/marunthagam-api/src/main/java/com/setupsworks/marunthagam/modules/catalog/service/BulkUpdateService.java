package com.setupsworks.marunthagam.modules.catalog.service;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditPeople;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.domain.BulkItemChanges;
import com.setupsworks.marunthagam.modules.catalog.domain.BulkItemField;
import com.setupsworks.marunthagam.modules.catalog.domain.BulkStatus;
import com.setupsworks.marunthagam.modules.catalog.repository.BulkUpdateStore;
import com.setupsworks.marunthagam.modules.catalog.repository.BulkUpdateStore.JobRow;
import com.setupsworks.marunthagam.modules.catalog.repository.BulkUpdateStore.Target;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemQueries;
import com.setupsworks.marunthagam.modules.catalog.service.ItemListService.Query;
import com.setupsworks.marunthagam.modules.catalog.service.ItemListService.StatusFilter;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import jakarta.validation.Validator;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Master bulk update (/masters/bulk-update, PLT-25): change plain fields of every medicine a filter
 * matches, with a preview, a second person's approval above a count, and a full audit trail.
 *
 * <p>Builder's rules, Prakalya to confirm (also listed in the catalog module's AGENTS.md):
 * <ol>
 * <li>Medicines only (parties have no editable fields yet). Fields: {@link BulkItemField}; one new value for all.</li>
 * <li>The filter is the Medicine list's (same validation, status defaults to ACTIVE). More than
 * {@code maxRows} matched medicines is refused.</li>
 * <li>Only medicines that would actually change count (a medicine already holding the value is "unchanged"). The
 * person confirms the previewed count ({@code expectedCount}); if the live count differs, nothing is written
 * (409 BULK_SELECTION_CHANGED).</li>
 * <li>Up to {@code approvalThreshold} medicines: applied at once in one transaction (APPLIED). More: PENDING_APPROVAL,
 * nothing changed, until a different person with {@code catalog.bulk.approve} approves (re-checking the live count,
 * then applying in one transaction) or rejects it. If the count changed by approval time the job stays pending and
 * the approver gets 409; it can be rejected and started again.</li>
 * <li>Audit: one UPDATE ITEM entry per changed medicine (only the changed fields) plus the job's own entries.</li>
 * </ol>
 */
@Service
public class BulkUpdateService {

    public static final String UPDATE = "catalog.bulk.update";
    public static final String APPROVE = "catalog.bulk.approve";
    public static final String ENTITY_ITEM = "ITEM";

    private static final TypeReference<LinkedHashMap<String, String>> CHANGES = new TypeReference<>() { };

    private final BulkUpdateStore store;
    private final ItemQueries queries;
    private final ItemListService items;
    private final BulkUpdateProperties props;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final AuditPeople people;
    private final Validator validator;
    private final JsonMapper json;
    private final Clock clock;

    BulkUpdateService(BulkUpdateStore store, ItemQueries queries, ItemListService items, BulkUpdateProperties props,
            PermissionChecker permissions, AuditRecorder audit, AuditPeople people, Validator validator,
            JsonMapper json, Clock clock) {
        this.store = store;
        this.queries = queries;
        this.items = items;
        this.props = props;
        this.permissions = permissions;
        this.audit = audit;
        this.people = people;
        this.validator = validator;
        this.json = json;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ shapes

    /** The Medicine list's filters. {@code status} null = ACTIVE; {@code schedule} NONE = not set yet. */
    public record BulkFilter(String q, UUID manufacturerId, String dosageForm, String schedule, StatusFilter status) {
    }

    /** What to change: the kind of master, which of them, and the new value per field key (blank / null clears). */
    public record BulkRequest(String entity, BulkFilter filter, Map<String, String> changes) {
    }

    public record BulkSampleRow(UUID id, String name, String code, Map<String, String> before,
            Map<String, String> after) {
    }

    /**
     * What a change would do. {@code affectedCount} = medicines that would change, {@code unchangedCount} = matched
     * medicines that already have the new values; the sample is the first rows by name.
     */
    public record BulkPreview(int affectedCount, int unchangedCount, boolean approvalRequired, int threshold,
            int maxRows, List<BulkSampleRow> sample) {
    }

    public record BulkJobView(UUID id, long jobNumber, String number, String entity, String status, BulkFilter filter,
            Map<String, String> changes, int affectedCount, String rejectReason, UUID createdBy, String createdByName,
            Instant createdAt, UUID approvedBy, String approvedByName, Instant approvedAt, UUID rejectedBy,
            String rejectedByName, Instant rejectedAt, Instant appliedAt, Instant updatedAt, long version) {
    }

    /** API_GUIDELINES.md page envelope. */
    public record BulkJobPage(List<BulkJobView> items, int page, int size, long totalItems, int totalPages) {
    }

    /** A validated selection: the medicines matched and the ones that would change. */
    private record Plan(ItemQueries.Filter filter, BulkFilter stored, Map<BulkItemField, String> changes, long matched,
            long changing) {
    }

    // ------------------------------------------------------------------ preview, create

    /** Writes nothing. */
    @Transactional(readOnly = true)
    public BulkPreview preview(BulkRequest r) {
        permissions.require(UPDATE);
        UUID tenantId = TenantContext.requireTenantId();
        Plan plan = plan(tenantId, r.entity(), r.filter(), r.changes());
        List<BulkSampleRow> sample = store.targets(plan.filter(), plan.changes(), props.sampleSize(), false).stream()
                .map(t -> new BulkSampleRow(t.id(), t.name(), t.code(), byKey(t.before()),
                        BulkItemChanges.byKey(plan.changes())))
                .toList();
        return new BulkPreview((int) plan.changing(), (int) (plan.matched() - plan.changing()),
                props.approvalRequired(plan.changing()), props.approvalThreshold(), props.maxRows(), sample);
    }

    /**
     * Applies the change at once (up to the threshold) or leaves it waiting for approval. {@code expectedCount} is the
     * previewed number of medicines that would change.
     */
    @Transactional
    public BulkJobView create(BulkRequest r, int expectedCount) {
        permissions.require(UPDATE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = userId();
        Instant now = clock.instant();
        Plan plan = plan(tenantId, r.entity(), r.filter(), r.changes());
        if (plan.changing() != expectedCount) {
            throw selectionChanged("The selection changed, preview again.");
        }
        boolean needsApproval = props.approvalRequired(plan.changing());
        long jobNumber = store.nextJobNumber(tenantId);
        String number = props.jobNumber(jobNumber);
        UUID id = store.insertJob(tenantId, jobNumber, ENTITY_ITEM, write(plan.stored()),
                write(BulkItemChanges.byKey(plan.changes())), (int) plan.changing(),
                (needsApproval ? BulkStatus.PENDING_APPROVAL : BulkStatus.APPLIED).name(), userId, now);
        if (needsApproval) {
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.BULK_UPDATE_JOB, id,
                    "Started bulk update " + number + " for " + plan.changing() + " medicines, waiting for approval")
                    .after(jobAudit(number, BulkStatus.PENDING_APPROVAL, plan.changing(), plan.changes())));
        } else {
            applyLocked(tenantId, userId, now, number, plan.filter(), plan.changes(), (int) plan.changing(), false);
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.BULK_UPDATE_JOB, id,
                    "Applied bulk update " + number + " to " + plan.changing() + " medicines")
                    .after(jobAudit(number, BulkStatus.APPLIED, plan.changing(), plan.changes())));
        }
        return view(tenantId, store.findJob(tenantId, id, false).orElseThrow());
    }

    // ------------------------------------------------------------------ approve, reject

    /**
     * A different person approves a waiting job: the live count is checked again, then the change is applied in one
     * transaction. If the count changed the job stays PENDING_APPROVAL and this is 409 BULK_SELECTION_CHANGED.
     */
    @Transactional
    public BulkJobView approve(UUID id, long version) {
        permissions.require(APPROVE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = userId();
        Instant now = clock.instant();
        JobRow job = lockWaiting(tenantId, id, version, userId);
        Map<BulkItemField, String> changes = BulkItemChanges.parse(readChanges(job), validator);
        BulkFilter stored = readFilter(job);
        ItemQueries.Filter filter = resolve(tenantId, stored);
        checkAgainstData(tenantId, filter, changes);
        if (queries.count(filter) > props.maxRows()) {
            throw tooMany();
        }
        String number = props.jobNumber(job.jobNumber());
        applyLocked(tenantId, userId, now, number, filter, changes, job.affectedCount(), true);
        store.markApproved(tenantId, id, userId, now);
        audit.record(AuditEvent.of(AuditAction.APPROVE, AuditEntity.BULK_UPDATE_JOB, id,
                "Approved bulk update " + number + " and changed " + job.affectedCount() + " medicines")
                .before(Map.of("status", BulkStatus.PENDING_APPROVAL.name()))
                .after(Map.of("status", BulkStatus.APPLIED.name(), "affectedCount", job.affectedCount())));
        return view(tenantId, store.findJob(tenantId, id, false).orElseThrow());
    }

    /** A different person rejects a waiting job; nothing is changed. The reason is optional (up to 200 characters). */
    @Transactional
    public BulkJobView reject(UUID id, long version, String reason) {
        permissions.require(APPROVE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = userId();
        String why = reason == null || reason.isBlank() ? null : reason.trim();
        if (why != null && why.length() > 200) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMMON_VALIDATION_FAILED",
                    "Some request values are not valid.").setProperty("errors", List.of(Map.of("field", "reason",
                            "code", "SIZE", "message", "Use up to 200 characters.")));
        }
        JobRow job = lockWaiting(tenantId, id, version, userId);
        String number = props.jobNumber(job.jobNumber());
        store.markRejected(tenantId, id, userId, why, clock.instant());
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("status", BulkStatus.REJECTED.name());
        after.put("reason", why);
        audit.record(AuditEvent.of(AuditAction.REJECT, AuditEntity.BULK_UPDATE_JOB, id,
                "Rejected bulk update " + number).before(Map.of("status", BulkStatus.PENDING_APPROVAL.name()))
                .after(after));
        return view(tenantId, store.findJob(tenantId, id, false).orElseThrow());
    }

    // ------------------------------------------------------------------ read

    @Transactional(readOnly = true)
    public BulkJobPage list(BulkStatus status, int page, int size) {
        permissions.require(UPDATE);
        UUID tenantId = TenantContext.requireTenantId();
        String s = status == null ? null : status.name();
        long total = store.countJobs(tenantId, s);
        long offset = (long) page * size;
        List<JobRow> rows = offset >= total ? List.of() : store.listJobs(tenantId, s, (int) offset, size);
        Map<UUID, String> names = people.names(tenantId);
        int totalPages = (int) ((total + size - 1) / size);
        return new BulkJobPage(rows.stream().map(r -> view(r, names)).toList(), page, size, total, totalPages);
    }

    @Transactional(readOnly = true)
    public BulkJobView get(UUID id) {
        permissions.require(UPDATE);
        UUID tenantId = TenantContext.requireTenantId();
        return view(tenantId, store.findJob(tenantId, id, false).orElseThrow(BulkUpdateService::notFound));
    }

    // ------------------------------------------------------------------ internals

    /** Checks entity, changes and filter, counts, and refuses what can't be done. */
    private Plan plan(UUID tenantId, String entity, BulkFilter filter, Map<String, String> rawChanges) {
        if (entity == null || !ENTITY_ITEM.equals(entity.trim().toUpperCase(java.util.Locale.ROOT))) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "BULK_ENTITY_NOT_SUPPORTED",
                    "Only medicines can be changed in bulk for now.");
        }
        Map<BulkItemField, String> changes = BulkItemChanges.parse(rawChanges, validator);
        ItemQueries.Filter f = resolve(tenantId, filter);
        long matched = queries.count(f);
        if (matched > props.maxRows()) {
            throw tooMany();
        }
        checkAgainstData(tenantId, f, changes);
        long changing = store.countChanging(f, changes);
        if (changing == 0) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "BULK_NOTHING_TO_CHANGE", matched == 0
                    ? "No medicines match this filter."
                    : "The matching medicines already have these values.");
        }
        return new Plan(f, normalised(f), changes, matched, changing);
    }

    /** What only the data can say: the category is one of yours, and no usual discount is above the new maximum. */
    private void checkAgainstData(UUID tenantId, ItemQueries.Filter f, Map<BulkItemField, String> changes) {
        String category = changes.get(BulkItemField.CATEGORY);
        if (category != null) {
            changes.put(BulkItemField.CATEGORY, store.category(tenantId, category).orElseThrow(() ->
                    new MarunthagamException(HttpStatus.BAD_REQUEST, "CATALOG_CATEGORY_NOT_FOUND",
                            "Choose one of your active categories.").setProperty("field", "changes.category")));
        }
        String cap = changes.get(BulkItemField.MAX_DISCOUNT);
        long above = cap == null ? 0 : store.usualDiscountAbove(f, cap);
        if (above > 0) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "CATALOG_DISCOUNT_ORDER_INVALID",
                    above + (above == 1 ? " medicine has" : " medicines have") + " a usual sale discount above " + cap
                            + "%. Lower it on the medicine first, or choose a higher maximum.")
                    .setProperty("field", "changes.maxDiscountPct");
        }
    }

    /** The Medicine list's own validation, so the same filter gives the same 400s. */
    private ItemQueries.Filter resolve(UUID tenantId, BulkFilter b) {
        BulkFilter filter = b == null ? new BulkFilter(null, null, null, null, null) : b;
        return items.filter(tenantId, new Query(filter.q(), filter.manufacturerId(), filter.dosageForm(),
                filter.schedule(), filter.status() == null ? StatusFilter.ACTIVE : filter.status(), 0, 1));
    }

    /** The filter as stored (trimmed, schedule upper-case, status spelled out) so a re-run means the same thing. */
    private static BulkFilter normalised(ItemQueries.Filter f) {
        StatusFilter status = f.active() == null ? StatusFilter.ALL
                : f.active() ? StatusFilter.ACTIVE : StatusFilter.INACTIVE;
        return new BulkFilter(f.search(), f.manufacturerId(), f.dosageForm(), f.schedule(), status);
    }

    /**
     * Locks the medicines that would change, checks the live count equals the one the person confirmed, then
     * writes them in batches with their audit entries. Everything is in the caller's transaction.
     */
    private void applyLocked(UUID tenantId, UUID userId, Instant now, String number, ItemQueries.Filter filter,
            Map<BulkItemField, String> changes, int expected, boolean approving) {
        List<Target> targets = store.targets(filter, changes, null, true);
        if (targets.size() != expected) {
            throw selectionChanged(approving
                    ? "The selection changed since this was requested. Reject it and start a new one."
                    : "The selection changed, preview again.");
        }
        for (int from = 0; from < targets.size(); from += props.batchSize()) {
            List<Target> batch = targets.subList(from, Math.min(from + props.batchSize(), targets.size()));
            store.applyBatch(tenantId, batch.stream().map(Target::id).toList(), changes, userId, now);
            audit.recordAll(batch.stream().map(t -> itemEvent(number, changes, t)).toList());
        }
    }

    /** One entry per medicine, with only the fields that really changed on it. */
    private static AuditEvent itemEvent(String number, Map<BulkItemField, String> changes, Target t) {
        Map<String, Object> before = new LinkedHashMap<>();
        Map<String, Object> after = new LinkedHashMap<>();
        for (Map.Entry<BulkItemField, String> e : changes.entrySet()) {
            String old = t.before().get(e.getKey());
            if (!Objects.equals(old, e.getValue())) {
                before.put(e.getKey().key(), old);
                after.put(e.getKey().key(), e.getValue());
            }
        }
        String labels = changes.keySet().stream().filter(f -> before.containsKey(f.key())).map(BulkItemField::label)
                .collect(Collectors.joining(", "));
        return AuditEvent.of(AuditAction.UPDATE, AuditEntity.ITEM, t.id(),
                "Bulk update " + number + " changed " + labels + " of " + t.name()).before(before).after(after);
    }

    private static Map<String, Object> jobAudit(String number, BulkStatus status, long count,
            Map<BulkItemField, String> changes) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("number", number);
        m.put("status", status.name());
        m.put("affectedCount", count);
        m.put("changes", BulkItemChanges.byKey(changes));
        return m;
    }

    /** The job, locked, if it is the version the person saw, still waiting, and not their own. */
    private JobRow lockWaiting(UUID tenantId, UUID id, long version, UUID userId) {
        JobRow job = store.findJob(tenantId, id, true).orElseThrow(BulkUpdateService::notFound);
        if (job.version() != version) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this bulk update just now. Reload to see the latest.");
        }
        if (!BulkStatus.PENDING_APPROVAL.name().equals(job.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "BULK_JOB_NOT_PENDING",
                    "This bulk update is not waiting for approval.");
        }
        if (userId.equals(job.createdBy())) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "BULK_SELF_APPROVAL_NOT_ALLOWED",
                    "A different person must approve or reject your bulk update.");
        }
        return job;
    }

    private BulkJobView view(UUID tenantId, JobRow r) {
        return view(r, people.names(tenantId));
    }

    private BulkJobView view(JobRow r, Map<UUID, String> names) {
        return new BulkJobView(r.id(), r.jobNumber(), props.jobNumber(r.jobNumber()), r.entity(), r.status(),
                readFilter(r), readChanges(r), r.affectedCount(), r.rejectReason(), r.createdBy(),
                names.get(r.createdBy()), r.createdAt(), r.approvedBy(), name(names, r.approvedBy()), r.approvedAt(),
                r.rejectedBy(), name(names, r.rejectedBy()), r.rejectedAt(), r.appliedAt(), r.updatedAt(),
                r.version());
    }

    private static String name(Map<UUID, String> names, UUID id) {
        return id == null ? null : names.get(id);
    }

    private BulkFilter readFilter(JobRow r) {
        return json.readValue(r.filter(), BulkFilter.class);
    }

    private Map<String, String> readChanges(JobRow r) {
        return json.readValue(r.changes(), CHANGES);
    }

    private String write(Object value) {
        return json.writeValueAsString(value);
    }

    private static Map<String, String> byKey(Map<BulkItemField, String> values) {
        return BulkItemChanges.byKey(values);
    }

    private static UUID userId() {
        return TenantContext.userId().orElseThrow(() -> new IllegalStateException("A bulk update needs a signed-in person"));
    }

    private MarunthagamException tooMany() {
        return new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "BULK_TOO_MANY",
                "More than " + props.maxRows() + " medicines match. Narrow the filter.");
    }

    private static MarunthagamException selectionChanged(String message) {
        return new MarunthagamException(HttpStatus.CONFLICT, "BULK_SELECTION_CHANGED", message);
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "BULK_JOB_NOT_FOUND", "This bulk update doesn't exist.");
    }
}
