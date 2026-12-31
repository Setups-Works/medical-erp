package com.setupsworks.marunthagam.modules.catalog.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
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
import com.setupsworks.marunthagam.modules.audit.api.AuditPeople;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.domain.BulkItemChanges;
import com.setupsworks.marunthagam.modules.catalog.domain.BulkItemField;
import com.setupsworks.marunthagam.modules.catalog.domain.BulkItemFilter;
import com.setupsworks.marunthagam.modules.catalog.domain.BulkStatus;
import com.setupsworks.marunthagam.modules.catalog.domain.BulkUpdateJob;
import com.setupsworks.marunthagam.modules.catalog.domain.Category;
import com.setupsworks.marunthagam.modules.catalog.domain.Item;
import com.setupsworks.marunthagam.modules.catalog.dto.request.BulkFilterRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.request.BulkStatusFilter;
import com.setupsworks.marunthagam.modules.catalog.dto.request.CreateBulkUpdateRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.request.ItemStatusFilter;
import com.setupsworks.marunthagam.modules.catalog.dto.request.PreviewBulkUpdateRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.request.RejectBulkUpdateRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.response.BulkPreviewResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.BulkUpdatePageResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.BulkUpdateResponse;
import com.setupsworks.marunthagam.modules.catalog.mapper.BulkUpdateMapper;
import com.setupsworks.marunthagam.modules.catalog.repository.BulkUpdateJobRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.CategoryRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemFilter;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemSpecifications;
import com.setupsworks.marunthagam.security.TenantContext;

import jakarta.validation.Validator;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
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

    /** A validated selection: the medicines matched and the ones that would change. */
    private record Plan(ItemFilter filter, Map<BulkItemField, String> changes, Category category, long matched,
            long changing) {
    }

    private final BulkUpdateJobRepository jobs;
    private final ItemRepository items;
    private final CategoryRepository categories;
    private final ItemListService lists;
    private final BulkUpdateProperties props;
    private final BulkUpdateMapper mapper;
    private final AuditRecorder audit;
    private final AuditPeople people;
    private final Validator validator;
    private final Clock clock;

    BulkUpdateService(BulkUpdateJobRepository jobs, ItemRepository items, CategoryRepository categories,
            ItemListService lists, BulkUpdateProperties props, BulkUpdateMapper mapper, AuditRecorder audit, AuditPeople people,
            Validator validator, Clock clock) {
        this.jobs = jobs;
        this.items = items;
        this.categories = categories;
        this.lists = lists;
        this.props = props;
        this.mapper = mapper;
        this.audit = audit;
        this.people = people;
        this.validator = validator;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ preview, create

    /** Writes nothing. */
    @Transactional(readOnly = true)
    public BulkPreviewResponse preview(PreviewBulkUpdateRequest request) {
        Plan plan = plan(request.entity(), request.filter(), request.changes());
        Map<String, String> after = BulkItemChanges.byKey(plan.changes());
        List<BulkPreviewResponse.SampleRow> sample = items
                .findRange(ItemSpecifications.changing(plan.filter(), plan.changes(), plan.category()), 0,
                        props.sampleSize()).stream()
                .map(i -> new BulkPreviewResponse.SampleRow(i.getId(), i.getName(), i.getCode(),
                        values(i, plan.changes()), after))
                .toList();
        return new BulkPreviewResponse((int) plan.changing(), (int) (plan.matched() - plan.changing()),
                props.approvalRequired(plan.changing()), props.approvalThreshold(), props.maxRows(), sample);
    }

    /** Applies the change at once (up to the threshold) or leaves it waiting for approval. */
    @Transactional
    public BulkUpdateResponse create(CreateBulkUpdateRequest request) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = userId();
        Instant now = clock.instant();
        Plan plan = plan(request.entity(), request.filter(), request.changes());
        if (plan.changing() != request.expectedCount()) {
            throw selectionChanged("The selection changed, preview again.");
        }
        boolean waiting = props.approvalRequired(plan.changing());
        jobs.lockNumbers("bulk_update_job:" + tenantId);
        BulkUpdateJob job = jobs.saveAndFlush(new BulkUpdateJob(tenantId, jobs.lastNumber(tenantId) + 1,
                stored(plan.filter()), BulkItemChanges.byKey(plan.changes()), (int) plan.changing(), waiting, userId,
                now));
        String number = props.jobNumber(job.getJobNumber());
        if (!waiting) {
            apply(job, plan.filter(), plan.changes(), plan.category(), "The selection changed, preview again.", userId, now);
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.BULK_UPDATE_JOB, job.getId(), waiting
                ? "Started bulk update " + number + " for " + plan.changing() + " medicines, waiting for approval"
                : "Applied bulk update " + number + " to " + plan.changing() + " medicines").after(auditValues(job)));
        return response(job, people.names(tenantId));
    }

    // ------------------------------------------------------------------ approve, reject

    /**
     * A different person approves a waiting job: the live count is checked again, then the change is applied in one
     * transaction. If the count changed the job stays PENDING_APPROVAL and this is 409 BULK_SELECTION_CHANGED.
     */
    @Transactional
    public BulkUpdateResponse approve(UUID id, long version) {
        UUID userId = userId();
        Instant now = clock.instant();
        BulkUpdateJob job = lockWaiting(id, version, userId);
        Map<BulkItemField, String> changes = BulkItemChanges.parse(job.getChanges(), validator);
        BulkItemFilter f = job.getFilter();
        ItemFilter filter = lists.filter(f.q(), f.manufacturerId(), f.dosageForm(), f.schedule(),
                f.status() == null ? ItemStatusFilter.ACTIVE : ItemStatusFilter.valueOf(f.status()));
        Category category = checkAgainstData(job.getTenantId(), filter, changes);
        if (items.count(ItemSpecifications.byName(filter)) > props.maxRows()) {
            throw tooMany();
        }
        apply(job, filter, changes, category,
                "The selection changed since this was requested. Reject it and start a new one.", userId, now);
        job.approve(userId, now);
        jobs.saveAndFlush(job);
        audit.record(AuditEvent.of(AuditAction.APPROVE, AuditEntity.BULK_UPDATE_JOB, id,
                "Approved bulk update " + props.jobNumber(job.getJobNumber()) + " and changed "
                        + job.getAffectedCount() + " medicines")
                .before(Map.of("status", BulkStatus.PENDING_APPROVAL.name()))
                .after(Map.of("status", BulkStatus.APPLIED.name(), "affectedCount", job.getAffectedCount())));
        return response(job, people.names(job.getTenantId()));
    }

    /** A different person rejects a waiting job; nothing is changed. The request and its reason are optional. */
    @Transactional
    public BulkUpdateResponse reject(UUID id, long version, RejectBulkUpdateRequest request) {
        UUID userId = userId();
        String reason = request == null ? null : ItemTexts.text(request.reason());
        BulkUpdateJob job = lockWaiting(id, version, userId);
        job.reject(reason, userId, clock.instant());
        jobs.saveAndFlush(job);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("status", BulkStatus.REJECTED.name());
        after.put("reason", reason);
        audit.record(AuditEvent.of(AuditAction.REJECT, AuditEntity.BULK_UPDATE_JOB, id,
                "Rejected bulk update " + props.jobNumber(job.getJobNumber()))
                .before(Map.of("status", BulkStatus.PENDING_APPROVAL.name())).after(after));
        return response(job, people.names(job.getTenantId()));
    }

    // ------------------------------------------------------------------ read

    /** Newest first; {@code status} null = all. */
    @Transactional(readOnly = true)
    public BulkUpdatePageResponse list(BulkStatusFilter status, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        Page<BulkUpdateJob> found = status == null ? jobs.findNewest(tenantId, Paging.at(page, size))
                : jobs.findNewest(tenantId, BulkStatus.valueOf(status.name()), Paging.at(page, size));
        Map<UUID, String> names = people.names(tenantId);
        return new BulkUpdatePageResponse(found.getContent().stream().map(j -> response(j, names)).toList(), page, size,
                found.getTotalElements(), found.getTotalPages());
    }

    @Transactional(readOnly = true)
    public BulkUpdateResponse get(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        return response(jobs.findByTenantIdAndId(tenantId, id).orElseThrow(BulkUpdateService::notFound),
                people.names(tenantId));
    }

    // ------------------------------------------------------------------ internals

    /** Checks entity, changes and filter, counts, and refuses what can't be done. */
    private Plan plan(String entity, BulkFilterRequest requested, Map<String, String> rawChanges) {
        if (entity == null || !BulkUpdateJob.ENTITY_ITEM.equals(entity.trim().toUpperCase(Locale.ROOT))) {
            throw refused("BULK_ENTITY_NOT_SUPPORTED", "Only medicines can be changed in bulk for now.");
        }
        Map<BulkItemField, String> changes = BulkItemChanges.parse(rawChanges, validator);
        BulkFilterRequest f = requested == null ? new BulkFilterRequest(null, null, null, null, null) : requested;
        // The Medicine list's own validation, so the same filter gives the same 400s.
        ItemFilter filter = lists.filter(f.q(), f.manufacturerId(), f.dosageForm(), f.schedule(),
                f.status() == null ? ItemStatusFilter.ACTIVE : f.status());
        long matched = items.count(ItemSpecifications.byName(filter));
        if (matched > props.maxRows()) {
            throw tooMany();
        }
        Category category = checkAgainstData(TenantContext.requireTenantId(), filter, changes);
        long changing = items.count(ItemSpecifications.changing(filter, changes, category));
        if (changing == 0) {
            throw refused("BULK_NOTHING_TO_CHANGE", matched == 0 ? "No medicines match this filter."
                    : "The matching medicines already have these values.");
        }
        return new Plan(filter, changes, category, matched, changing);
    }

    /**
     * What only the data can say: the category is one of yours, and no usual discount is above the new maximum.
     * Returns the category to set (null for none) and spells its name in {@code changes} the way it is stored.
     */
    private Category checkAgainstData(UUID tenantId, ItemFilter f, Map<BulkItemField, String> changes) {
        String path = changes.get(BulkItemField.CATEGORY);
        Category category = null;
        if (path != null) {
            category = categories.findActiveByPath(tenantId, CategoryService.KIND_CATEGORY, path).stream().findFirst()
                    .orElseThrow(() -> new MarunthagamException(ErrorKind.INVALID, "CATALOG_CATEGORY_NOT_FOUND",
                            "Choose one of your active categories.").setProperty("field", "changes.category"));
            changes.put(BulkItemField.CATEGORY, category.path());
        }
        String cap = changes.get(BulkItemField.MAX_DISCOUNT);
        long above = cap == null ? 0 : items.count(ItemSpecifications.usualDiscountAbove(f, new BigDecimal(cap)));
        if (above > 0) {
            throw refused("CATALOG_DISCOUNT_ORDER_INVALID", above + (above == 1 ? " medicine has" : " medicines have")
                    + " a usual sale discount above " + cap
                    + "%. Lower it on the medicine first, or choose a higher maximum.")
                    .setProperty("field", "changes.maxDiscountPct");
        }
        return category;
    }

    private static BulkItemFilter stored(ItemFilter f) {
        ItemStatusFilter status = f.active() == null ? ItemStatusFilter.ALL
                : f.active() ? ItemStatusFilter.ACTIVE : ItemStatusFilter.INACTIVE;
        return new BulkItemFilter(f.search(), f.manufacturerId(), f.dosageForm(), f.schedule(), status.name());
    }

    /**
     * Locks the medicines that would change, checks there are as many as the person confirmed, then writes them in
     * batches with their audit entries. Everything is in the caller's transaction.
     */
    private void apply(BulkUpdateJob job, ItemFilter filter, Map<BulkItemField, String> changes, Category category,
            String ifChanged, UUID userId, Instant now) {
        List<Item> found = items.findAllForUpdate(ItemSpecifications.changing(filter, changes, category));
        if (found.size() != job.getAffectedCount()) {
            throw selectionChanged(ifChanged);
        }
        String number = props.jobNumber(job.getJobNumber());
        for (int from = 0; from < found.size(); from += props.batchSize()) {
            List<AuditEvent> events = new ArrayList<>();
            for (Item item : found.subList(from, Math.min(from + props.batchSize(), found.size()))) {
                events.add(itemEvent(number, changes, item));
                item.change(changes, category, userId, now);
            }
            items.flush();
            audit.recordAll(events);
        }
    }

    /** One entry per medicine, with only the fields that will really change on it. */
    private static AuditEvent itemEvent(String number, Map<BulkItemField, String> changes, Item item) {
        Map<String, Object> before = new LinkedHashMap<>();
        Map<String, Object> after = new LinkedHashMap<>();
        changes.forEach((field, value) -> {
            if (!Objects.equals(item.valueOf(field), value)) {
                before.put(field.key(), item.valueOf(field));
                after.put(field.key(), value);
            }
        });
        String labels = changes.keySet().stream().filter(f -> before.containsKey(f.key())).map(BulkItemField::label)
                .collect(Collectors.joining(", "));
        return AuditEvent.of(AuditAction.UPDATE, AuditEntity.ITEM, item.getId(),
                "Bulk update " + number + " changed " + labels + " of " + item.getName()).before(before).after(after);
    }

    private static Map<String, String> values(Item item, Map<BulkItemField, String> changes) {
        Map<String, String> out = new LinkedHashMap<>();
        changes.keySet().forEach(f -> out.put(f.key(), item.valueOf(f)));
        return out;
    }

    private Map<String, Object> auditValues(BulkUpdateJob job) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("number", props.jobNumber(job.getJobNumber()));
        m.put("status", job.getStatus().name());
        m.put("affectedCount", job.getAffectedCount());
        m.put("changes", job.getChanges());
        return m;
    }

    /** The job, locked, if it is the version the person saw, still waiting, and not their own. */
    private BulkUpdateJob lockWaiting(UUID id, long version, UUID userId) {
        BulkUpdateJob job = jobs.findForUpdate(TenantContext.requireTenantId(), id)
                .orElseThrow(BulkUpdateService::notFound);
        if (job.getVersion() != version) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this bulk update just now. Reload to see the latest.");
        }
        if (!job.isWaiting()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "BULK_JOB_NOT_PENDING",
                    "This bulk update is not waiting for approval.");
        }
        if (userId.equals(job.getCreatedBy())) {
            throw refused("BULK_SELF_APPROVAL_NOT_ALLOWED",
                    "A different person must approve or reject your bulk update.");
        }
        return job;
    }

    private BulkUpdateResponse response(BulkUpdateJob job, Map<UUID, String> names) {
        return mapper.toResponse(job, props.jobNumber(job.getJobNumber()), name(names, job.getCreatedBy()),
                name(names, job.getApprovedBy()), name(names, job.getRejectedBy()));
    }

    private static String name(Map<UUID, String> names, UUID id) {
        return id == null ? null : names.get(id);
    }

    private static UUID userId() {
        return TenantContext.userId()
                .orElseThrow(() -> new IllegalStateException("A bulk update needs a signed-in person"));
    }

    private MarunthagamException tooMany() {
        return refused("BULK_TOO_MANY", "More than " + props.maxRows() + " medicines match. Narrow the filter.");
    }

    private static MarunthagamException refused(String code, String message) {
        return new MarunthagamException(ErrorKind.RULE_VIOLATION, code, message);
    }

    private static MarunthagamException selectionChanged(String message) {
        return new MarunthagamException(ErrorKind.CONFLICT, "BULK_SELECTION_CHANGED", message);
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "BULK_JOB_NOT_FOUND", "This bulk update doesn't exist.");
    }
}
