package com.setupsworks.marunthagam.modules.party.service;

import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.api.PartiesMerged;
import com.setupsworks.marunthagam.modules.party.api.PartyLinkCounter;
import com.setupsworks.marunthagam.modules.party.domain.PartyMergeRules;
import com.setupsworks.marunthagam.modules.party.repository.PartyMergeStore;
import com.setupsworks.marunthagam.modules.party.repository.PartyMergeStore.PartyRow;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Party merge (/masters/parties/merge, PTY-31, {@code party.record.merge}): a duplicate supplier, customer or retailer
 * ({@code mergeId}) is merged into another of the same type ({@code keepId}). The duplicate is never deleted: it
 * becomes inactive, points at the survivor and can't be changed again; every module re-points its records through
 * {@link PartiesMerged}, in this transaction. Final: no unmerge. Both rows are locked in id order so two people
 * merging the same pair in opposite directions can't deadlock. Rules are the builder's, Prakalya to confirm.
 */
@Service
public class PartyMergeService {

    public static final String MERGE = "party.record.merge";

    private final PartyMergeStore store;
    private final List<PartyLinkCounter> counters;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    PartyMergeService(PartyMergeStore store, List<PartyLinkCounter> counters, PermissionChecker permissions,
            AuditRecorder audit, ApplicationEventPublisher events, Clock clock) {
        this.store = store;
        this.counters = counters;
        this.permissions = permissions;
        this.audit = audit;
        this.events = events;
        this.clock = clock;
    }

    /** {@code keepVersion} / {@code mergeVersion}: the versions the person saw (optimistic lock). */
    public record MergeCommand(UUID keepId, UUID mergeId, long keepVersion, long mergeVersion,
            boolean confirmGstinDiffers) {
    }

    @Schema(name = "PartyMergeSurvivor")
    public record Survivor(UUID id, String code, String name, long version) {
    }

    @Schema(name = "PartyMergeMovedRows")
    public record MovedRows(String key, String label, int count) {
    }

    /** The surviving party (its new version is the ETag), the id merged away and what moved per kind of record. */
    @Schema(name = "PartyMergeResult")
    public record MergeResult(String kind, Survivor survivor, UUID mergedId, List<MovedRows> moved) {
    }

    @Schema(name = "PartyMergeCandidate")
    public record Candidate(UUID id, String code, String name, String gstin, String city, boolean active,
            long version) {
    }

    @Schema(name = "PartyMergeCandidatePage")
    public record CandidatePage(List<Candidate> items, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "PartyMergeSide")
    public record Side(UUID id, String code, String name, String gstin, String city, boolean active, long version) {
    }

    /** One row of the side-by-side table; {@code differs} is true when the two values are not the same. */
    @Schema(name = "PartyMergeField")
    public record Field(String key, String label, String keepValue, String mergeValue, boolean differs) {
    }

    /** What a merge would move: {@code mergeCount} rows of the duplicate; {@code moves} false = they stay on it. */
    @Schema(name = "PartyMergeLink")
    public record Link(String key, String label, long keepCount, long mergeCount, boolean moves) {
    }

    @Schema(name = "PartyMergePreview")
    public record Preview(String kind, Side keep, Side merge, List<Field> fields, boolean gstinDiffers,
            List<Link> links) {
    }

    @Transactional(readOnly = true)
    public CandidatePage candidates(String kindText, String q, int page, int size) {
        permissions.require(MERGE);
        String kind = kind(kindText);
        String search = q == null || q.isBlank() ? null : q.trim();
        if (search != null && search.length() < 2) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PARTY_SEARCH_TOO_SHORT", "Type at least 2 characters to search.");
        }
        UUID tenantId = TenantContext.requireTenantId();
        long total = store.countCandidates(tenantId, kind, search);
        List<Candidate> items = store.candidates(tenantId, kind, search, page * size, size).stream()
                .map(c -> new Candidate(c.id(), c.code(), c.name(), c.gstin(), c.city(), c.active(), c.version()))
                .toList();
        return new CandidatePage(items, page, size, total, (int) Math.ceil(total / (double) size));
    }

    @Transactional(readOnly = true)
    public Preview preview(UUID keepId, UUID mergeId) {
        permissions.require(MERGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (keepId.equals(mergeId)) {
            throw same();
        }
        PartyRow keep = store.find(tenantId, keepId).orElseThrow(PartyMergeService::notFound);
        PartyRow merge = store.find(tenantId, mergeId).orElseThrow(PartyMergeService::notFound);
        checkPair(keep, merge);

        List<Field> fields = new ArrayList<>();
        field(fields, "code", "Code", keep.code(), merge.code());
        field(fields, "name", "Name", keep.name(), merge.name());
        field(fields, "printName", "Print name", keep.printName(), merge.printName());
        field(fields, "gstin", "GSTIN", keep.gstin(), merge.gstin());
        field(fields, "stateCode", "State code", keep.stateCode(), merge.stateCode());
        field(fields, "phone", "Phone", keep.phone(), merge.phone());
        field(fields, "city", "City", keep.city(), merge.city());
        field(fields, "registrationType", "Registration type", keep.registrationType(), merge.registrationType());
        field(fields, "partyKind", "Party kind", keep.partyKind(), merge.partyKind());
        field(fields, "creditDays", "Credit days", number(keep.creditDays()), number(merge.creditDays()));
        field(fields, "creditLimit", "Credit limit", money(keep.creditLimit()), money(merge.creditLimit()));
        field(fields, "group", "Customer group", keep.groupName(), merge.groupName());
        field(fields, "discountPct", "Default discount %", money(keep.discountPct()), money(merge.discountPct()));
        return new Preview(keep.type(), side(keep), side(merge), fields,
                PartyMergeRules.gstinDiffers(keep.gstin(), merge.gstin()), links(tenantId, keepId, mergeId));
    }

    @Transactional
    public MergeResult merge(MergeCommand c) {
        permissions.require(MERGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        Instant now = clock.instant();

        if (c.keepId().equals(c.mergeId())) {
            throw same();
        }
        // Lock in a fixed order (by id) whichever way round the two were sent.
        boolean keepFirst = c.keepId().compareTo(c.mergeId()) < 0;
        List<PartyRow> locked = store.lockInOrder(tenantId, keepFirst ? c.keepId() : c.mergeId(),
                keepFirst ? c.mergeId() : c.keepId());
        PartyRow keep = locked.stream().filter(r -> r.id().equals(c.keepId())).findFirst()
                .orElseThrow(PartyMergeService::notFound);
        PartyRow merge = locked.stream().filter(r -> r.id().equals(c.mergeId())).findFirst()
                .orElseThrow(PartyMergeService::notFound);

        checkPair(keep, merge);
        if (keep.version() != c.keepVersion() || merge.version() != c.mergeVersion()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed one of these parties just now. Reload to see the latest and try again.");
        }
        if (PartyMergeRules.gstinDiffers(keep.gstin(), merge.gstin()) && !c.confirmGstinDiffers()) {
            throw unprocessable("PARTY_MERGE_GSTIN_MISMATCH", "These two have different GSTINs, so they may be two "
                    + "different businesses. Confirm that they are the same one to merge them.");
        }

        store.markMerged(tenantId, merge.id(), keep.id(), userId, now);
        store.touch(tenantId, keep.id(), userId, now);

        PartiesMerged event = new PartiesMerged(tenantId, keep.type(), keep.id(), merge.id());
        events.publishEvent(event);
        int licences = store.moveLicences(tenantId, keep.id(), merge.id());
        event.moved("party_licence", "Licences", licences);

        AuditEntity entity = "SUPPLIER".equals(keep.type()) ? AuditEntity.SUPPLIER : AuditEntity.CUSTOMER;
        Map<String, Object> moved = new LinkedHashMap<>(event.movedRows());
        long total = event.movedRows().values().stream().mapToLong(Integer::longValue).sum();
        // Codes and counts only: a retail customer's name is a person's name.
        Map<String, Object> before = new LinkedHashMap<>();
        before.put("active", true);
        before.put("mergedIntoId", null);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("active", false);
        after.put("mergedIntoId", keep.id().toString());
        after.put("movedRows", moved);
        audit.record(AuditEvent.of(AuditAction.MERGE, entity, merge.id(), "Merged " + label(merge) + " into "
                + label(keep) + " (" + total + " records moved)").before(before).after(after));
        Map<String, Object> keepBefore = new LinkedHashMap<>();
        keepBefore.put("mergedFromId", null);
        Map<String, Object> keepAfter = new LinkedHashMap<>();
        keepAfter.put("mergedFromId", merge.id().toString());
        keepAfter.put("movedRows", moved);
        audit.record(AuditEvent.of(AuditAction.MERGE, entity, keep.id(), "Merged " + label(merge) + " into this "
                + keep.type().toLowerCase() + " (" + total + " records moved)")
                .before(keepBefore).after(keepAfter));

        PartyRow survivor = store.find(tenantId, keep.id()).orElseThrow(PartyMergeService::notFound);
        List<MovedRows> movedView = event.movedRows().entrySet().stream()
                .map(e -> new MovedRows(e.getKey(), event.movedLabels().get(e.getKey()), e.getValue())).toList();
        return new MergeResult(keep.type(), new Survivor(survivor.id(), survivor.code(), survivor.name(),
                survivor.version()), merge.id(), movedView);
    }

    /** Same kind, neither merged yet, both active: the rules that need no versions (also used by the preview). */
    private static void checkPair(PartyRow keep, PartyRow merge) {
        if (!PartyMergeRules.sameKind(keep.type(), merge.type())) {
            throw unprocessable("PARTY_MERGE_KIND_MISMATCH",
                    "Only two parties of the same kind can be merged (supplier with supplier, customer with customer, "
                            + "retailer with retailer).");
        }
        if (keep.mergedIntoId() != null || merge.mergedIntoId() != null) {
            throw unprocessable("PARTY_MERGE_ALREADY_MERGED", "A party that was already merged into another can't be merged again.");
        }
        if (!keep.active() || !merge.active()) {
            throw unprocessable("PARTY_MERGE_INACTIVE", "Both parties must be active to be merged.");
        }
    }

    private List<Link> links(UUID tenantId, UUID keepId, UUID mergeId) {
        Map<String, Link> byKey = new LinkedHashMap<>();
        for (PartyLinkCounter counter : counters) {
            Map<String, PartyLinkCounter.Link> keepLinks = new LinkedHashMap<>();
            counter.count(tenantId, keepId).forEach(l -> keepLinks.put(l.key(), l));
            Map<String, PartyLinkCounter.Link> mergeLinks = new LinkedHashMap<>();
            counter.count(tenantId, mergeId).forEach(l -> mergeLinks.put(l.key(), l));
            Map<String, PartyLinkCounter.Link> all = new LinkedHashMap<>(keepLinks);
            mergeLinks.forEach(all::putIfAbsent);
            for (PartyLinkCounter.Link l : all.values()) {
                long k = keepLinks.containsKey(l.key()) ? keepLinks.get(l.key()).count() : 0;
                long m = mergeLinks.containsKey(l.key()) ? mergeLinks.get(l.key()).count() : 0;
                if (k + m > 0) {
                    byKey.put(l.key(), new Link(l.key(), l.label(), k, m, l.moves()));
                }
            }
        }
        return List.copyOf(byKey.values());
    }

    private static void field(List<Field> into, String key, String label, String keepValue, String mergeValue) {
        into.add(new Field(key, label, blank(keepValue), blank(mergeValue),
                PartyMergeRules.valuesDiffer(keepValue, mergeValue)));
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s;
    }

    private static String number(Integer n) {
        return n == null ? null : n.toString();
    }

    private static String money(java.math.BigDecimal v) {
        return v == null ? null : v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static Side side(PartyRow r) {
        return new Side(r.id(), r.code(), r.name(), r.gstin(), r.city(), r.active(), r.version());
    }

    private static String label(PartyRow r) {
        return r.type().toLowerCase() + " " + Objects.toString(r.code(), r.id().toString());
    }

    private static String kind(String text) {
        String k = PartyMergeRules.kind(text);
        if (k == null) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PARTY_MERGE_KIND_INVALID",
                    "Choose suppliers, customers or retailers.");
        }
        return k;
    }

    private static MarunthagamException same() {
        return unprocessable("PARTY_MERGE_SAME", "Pick two different parties to merge.");
    }

    /** 404 for an unknown id, a doctor and another tenant's party alike. */
    static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "PARTY_NOT_FOUND", "This supplier or customer doesn't exist.");
    }

    /** 409: a merged party stays readable but can't be changed. */
    public static MarunthagamException merged() {
        return com.setupsworks.marunthagam.modules.party.api.MergedParty.refusal();
    }

    private static MarunthagamException unprocessable(String code, String message) {
        return new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, code, message);
    }
}
