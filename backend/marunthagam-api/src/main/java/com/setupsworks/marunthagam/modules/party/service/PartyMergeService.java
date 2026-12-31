package com.setupsworks.marunthagam.modules.party.service;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.api.PartiesMerged;
import com.setupsworks.marunthagam.modules.party.api.PartyLinkCounter;
import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.domain.PartyAddress;
import com.setupsworks.marunthagam.modules.party.domain.PartyMergeRules;
import com.setupsworks.marunthagam.modules.party.domain.PartyType;
import com.setupsworks.marunthagam.modules.party.dto.request.PartyMergeRequest;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyMergeCandidatePageResponse;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyMergePreviewResponse;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyMergePreviewResponse.Link;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyMergeResponse;
import com.setupsworks.marunthagam.modules.party.dto.response.PartyMergeResponse.MovedRows;
import com.setupsworks.marunthagam.modules.party.mapper.PartyMergeMapper;
import com.setupsworks.marunthagam.modules.party.repository.PartyAddressRepository;
import com.setupsworks.marunthagam.modules.party.repository.PartyAddressRepository.PartyCity;
import com.setupsworks.marunthagam.modules.party.repository.PartyLicenceRepository;
import com.setupsworks.marunthagam.modules.party.repository.PartyRepository;
import com.setupsworks.marunthagam.modules.party.repository.PartySpecifications;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Party merge (/masters/parties/merge, PTY-31): a duplicate supplier, customer or retailer
 * ({@code mergeId}) is merged into another of the same type ({@code keepId}). The duplicate is never deleted: it
 * becomes inactive, points at the survivor and can't be changed again; every module re-points its records through
 * {@link PartiesMerged}, in this transaction. Final: no unmerge. Both rows are locked in id order so two people
 * merging the same pair in opposite directions can't deadlock. Rules are the builder's, Prakalya to confirm.
 */
@Service
public class PartyMergeService {

    private final PartyRepository parties;
    private final PartyAddressRepository addresses;
    private final PartyLicenceRepository licences;
    private final PartyMergeMapper mapper;
    private final List<PartyLinkCounter> counters;
    private final AuditRecorder audit;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    PartyMergeService(PartyRepository parties, PartyAddressRepository addresses, PartyLicenceRepository licences,
            PartyMergeMapper mapper, List<PartyLinkCounter> counters, AuditRecorder audit,
            ApplicationEventPublisher events, Clock clock) {
        this.parties = parties;
        this.addresses = addresses;
        this.licences = licences;
        this.mapper = mapper;
        this.counters = counters;
        this.audit = audit;
        this.events = events;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PartyMergeCandidatePageResponse candidates(String kindText, String q, int page, int size) {
        String kind = PartyMergeRules.kind(kindText);
        if (kind == null) {
            throw PartyErrors.invalid("PARTY_MERGE_KIND_INVALID", "Choose suppliers, customers or retailers.");
        }
        UUID tenantId = TenantContext.requireTenantId();
        Page<Party> found = parties.findAll(PartySpecifications.matching(tenantId, Set.of(PartyType.valueOf(kind)),
                PartySearch.term(q), null).and(PartySpecifications.notMerged()), Paging.at(page, size));
        Map<UUID, String> cities = found.isEmpty() ? Map.of()
                : addresses.billingCities(tenantId, found.map(Party::getId).getContent()).stream()
                        .collect(Collectors.toMap(PartyCity::getPartyId, PartyCity::getCity));
        return new PartyMergeCandidatePageResponse(
                found.map(p -> mapper.toCandidate(p, cities.get(p.getId()))).getContent(), page, size,
                found.getTotalElements(), found.getTotalPages());
    }

    @Transactional(readOnly = true)
    public PartyMergePreviewResponse preview(UUID keepId, UUID mergeId) {
        requireTwo(keepId, mergeId);
        UUID tenantId = TenantContext.requireTenantId();
        Party keep = mergeable(parties.findByTenantIdAndId(tenantId, keepId).orElse(null));
        Party merge = mergeable(parties.findByTenantIdAndId(tenantId, mergeId).orElse(null));
        checkPair(keep, merge);
        String keepCity = city(keep);
        String mergeCity = city(merge);
        return new PartyMergePreviewResponse(keep.getType().name(), mapper.toSide(keep, keepCity),
                mapper.toSide(merge, mergeCity), mapper.toFields(keep, keepCity, merge, mergeCity),
                PartyMergeRules.gstinDiffers(keep.getGstin(), merge.getGstin()), links(tenantId, keepId, mergeId));
    }

    @Transactional
    public PartyMergeResponse merge(PartyMergeRequest in) {
        requireTwo(in.keepId(), in.mergeId());
        UUID tenantId = TenantContext.requireTenantId();
        // Lock in a fixed order (by id) whichever way round the two were sent.
        boolean keepFirst = in.keepId().compareTo(in.mergeId()) < 0;
        Party first = parties.findForUpdate(tenantId, keepFirst ? in.keepId() : in.mergeId()).orElse(null);
        Party second = parties.findForUpdate(tenantId, keepFirst ? in.mergeId() : in.keepId()).orElse(null);
        Party keep = mergeable(keepFirst ? first : second);
        Party merge = mergeable(keepFirst ? second : first);

        checkPair(keep, merge);
        if (keep.getVersion() != in.keepVersion() || merge.getVersion() != in.mergeVersion()) {
            throw PartyErrors.conflict("COMMON_VERSION_CONFLICT",
                    "Someone else changed one of these parties just now. Reload to see the latest and try again.");
        }
        if (PartyMergeRules.gstinDiffers(keep.getGstin(), merge.getGstin())
                && !Boolean.TRUE.equals(in.confirmGstinDiffers())) {
            throw PartyErrors.refused("PARTY_MERGE_GSTIN_MISMATCH", "These two have different GSTINs, so they may be "
                    + "two different businesses. Confirm that they are the same one to merge them.");
        }

        Instant now = clock.instant();
        merge.mergeInto(keep, TenantContext.userId().orElse(null), now);
        parties.flush(); // the listeners read the party table by SQL
        String kind = keep.getType().name();
        PartiesMerged event = new PartiesMerged(tenantId, kind, keep.getId(), merge.getId());
        events.publishEvent(event);
        event.moved("party_licence", "Licences", licences.moveToSurvivor(tenantId, keep.getId(), merge.getId()));
        record(event, keep, merge);

        return new PartyMergeResponse(kind, mapper.toSurvivor(keep), merge.getId(), event.movedRows().entrySet()
                .stream().map(e -> new MovedRows(e.getKey(), event.movedLabels().get(e.getKey()), e.getValue()))
                .toList());
    }

    /** On both parties. Codes and counts only: a retail customer's name is a person's name. */
    private void record(PartiesMerged event, Party keep, Party merge) {
        AuditEntity entity = PartyAccess.auditEntity(keep);
        Map<String, Object> moved = new LinkedHashMap<>(event.movedRows());
        long total = event.movedRows().values().stream().mapToLong(Integer::longValue).sum();
        Map<String, Object> before = new LinkedHashMap<>();
        before.put("active", true);
        before.put("mergedIntoId", null);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("active", false);
        after.put("mergedIntoId", keep.getId().toString());
        after.put("movedRows", moved);
        audit.record(AuditEvent.of(AuditAction.MERGE, entity, merge.getId(), "Merged " + label(merge) + " into "
                + label(keep) + " (" + total + " records moved)").before(before).after(after));
        Map<String, Object> keepBefore = new LinkedHashMap<>();
        keepBefore.put("mergedFromId", null);
        Map<String, Object> keepAfter = new LinkedHashMap<>();
        keepAfter.put("mergedFromId", merge.getId().toString());
        keepAfter.put("movedRows", moved);
        audit.record(AuditEvent.of(AuditAction.MERGE, entity, keep.getId(), "Merged " + label(merge) + " into this "
                + keep.getType().name().toLowerCase(Locale.ROOT) + " (" + total + " records moved)")
                .before(keepBefore).after(keepAfter));
    }

    private static void requireTwo(UUID keepId, UUID mergeId) {
        if (keepId.equals(mergeId)) {
            throw PartyErrors.refused("PARTY_MERGE_SAME", "Pick two different parties to merge.");
        }
    }

    /** 404 for an unknown id, a doctor and another tenant's party alike. */
    private static Party mergeable(Party party) {
        if (party == null || party.getType() == PartyType.DOCTOR) {
            throw PartyErrors.notFound();
        }
        return party;
    }

    /** Same kind, neither merged yet, both active: the rules that need no versions (also used by the preview). */
    private static void checkPair(Party keep, Party merge) {
        if (keep.getType() != merge.getType()) {
            throw PartyErrors.refused("PARTY_MERGE_KIND_MISMATCH",
                    "Only two parties of the same kind can be merged (supplier with supplier, customer with customer, "
                            + "retailer with retailer).");
        }
        if (keep.isMerged() || merge.isMerged()) {
            throw PartyErrors.refused("PARTY_MERGE_ALREADY_MERGED",
                    "A party that was already merged into another can't be merged again.");
        }
        if (!keep.isActive() || !merge.isActive()) {
            throw PartyErrors.refused("PARTY_MERGE_INACTIVE", "Both parties must be active to be merged.");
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

    private String city(Party party) {
        return addresses.findBilling(party.getTenantId(), party.getId()).map(PartyAddress::getCity).orElse(null);
    }

    private static String label(Party p) {
        return p.getType().name().toLowerCase(Locale.ROOT) + " " + Objects.toString(p.getCode(), p.getId().toString());
    }
}
