package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.sales.domain.ChallanParcel;
import com.setupsworks.marunthagam.modules.sales.domain.ChallanParcelLine;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryChallan;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryChallanLine;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryChallanRules;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryChallanStatus;
import com.setupsworks.marunthagam.modules.sales.domain.SalesOrderRules;
import com.setupsworks.marunthagam.modules.sales.dto.request.ChallanCaseLineRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.ChallanCaseRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.ChallanParcelsRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.ChallanCaseLineResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.ChallanCaseResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.ChallanParcelsResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.ChallanUnassignedResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PodPageResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PodSummaryResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.ShipmentPageResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.ShipmentSummaryResponse;
import com.setupsworks.marunthagam.modules.sales.mapper.ChallanParcelMapper;
import com.setupsworks.marunthagam.modules.sales.mapper.SalesText;
import com.setupsworks.marunthagam.modules.sales.repository.ChallanParcelRepository;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryChallanRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Parcels (cases) of a delivery challan, the packing slip per case, and the delivery acknowledgement (POD) register (WHS-20). 
 * Builder's rules (confidence C, RESEARCHED_ANSWERS.md): parcels are set while the challan
 * is PACKED, replacing the earlier set (the challan's parcel count follows); a case holds 1 or more challan lines and must hold something; the pieces of a
 * line over all cases may not pass its quantity plus free quantity; not everything has to be put in a case (the rest is shown as unassigned). A case's
 * weight is optional.
 */
@Service
public class ChallanParcelService {

    public static final int NOTE_MAX = 200;
    private static final UUID NO_ID = new UUID(0, 0);
    private static final LocalDate LAST_DAY = LocalDate.of(9999, 12, 31);
    /** Not yet delivered. */
    private static final List<DeliveryChallanStatus> OPEN = List.of(DeliveryChallanStatus.PACKED, DeliveryChallanStatus.DISPATCHED);

    private final DeliveryChallanProperties properties;
    private final DeliveryChallanRepository challans;
    private final ChallanParcelRepository parcels;
    private final ChallanParcelMapper mapper;
    private final AuditRecorder audit;
    private final Clock clock;

    ChallanParcelService(DeliveryChallanRepository challans, ChallanParcelRepository parcels, ChallanParcelMapper mapper, AuditRecorder audit, Clock clock, DeliveryChallanProperties properties) {
        this.properties = properties;
        this.challans = challans;
        this.parcels = parcels;
        this.mapper = mapper;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ChallanParcelsResponse get(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        return view(found(challans.findByTenantIdAndId(tenantId, id)));
    }

    @Transactional
    public ChallanParcelsResponse replace(UUID id, ChallanParcelsRequest in, long version) {
        List<ChallanCaseRequest> input = in.cases();
        UUID tenantId = TenantContext.requireTenantId();
        DeliveryChallan c = found(challans.findForUpdate(tenantId, id));
        if (version != c.getVersion()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
        }
        if (c.getStatus() != DeliveryChallanStatus.PACKED) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "SALES_CHALLAN_NOT_PACKED", "Cases can be set only while the challan is packed. This one is " + c.getStatus().name().toLowerCase(Locale.ROOT) + ".");
        }
        if (input == null || input.isEmpty() || input.size() > DeliveryChallanRules.PARCELS_MAX) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_PARCEL_COUNT_INVALID", "Add 1 to " + DeliveryChallanRules.PARCELS_MAX + " cases.").setProperty("field", "cases");
        }
        Map<Integer, BigDecimal> room = new HashMap<>();
        for (DeliveryChallanLine l : c.getLines()) {
            room.put(l.getLineNo(), l.getPieces());
        }
        UUID userId = TenantContext.userId().orElse(null);
        Instant now = clock.instant();
        List<ChallanParcel> out = new ArrayList<>();
        for (int i = 0; i < input.size(); i++) {
            ChallanCaseRequest ci = input.get(i);
            String at = "cases[" + i + "].";
            if (ci == null || ci.lines() == null || ci.lines().isEmpty()) {
                throw new MarunthagamException(ErrorKind.INVALID, "SALES_PARCEL_EMPTY", "Case " + (i + 1) + " is empty. Put at least one medicine in it.").setProperty("field", at + "lines");
            }
            BigDecimal weight = weight(ci.weightKg(), at + "weightKg");
            String note = SalesOrderRules.clean(ci.note());
            if (note != null && (note.length() > NOTE_MAX || note.chars().anyMatch(Character::isISOControl))) {
                throw new MarunthagamException(ErrorKind.INVALID, "SALES_PARCEL_NOTE_INVALID", "Write a note of up to " + NOTE_MAX + " characters, on one line.").setProperty("field", at + "note");
            }
            Set<Integer> nos = new HashSet<>();
            List<ChallanParcel.Content> contents = new ArrayList<>();
            for (int j = 0; j < ci.lines().size(); j++) {
                ChallanCaseLineRequest li = ci.lines().get(j);
                String lat = at + "lines[" + j + "].";
                if (li == null || li.lineNo() == null || !room.containsKey(li.lineNo())) {
                    throw new MarunthagamException(ErrorKind.INVALID, "SALES_PARCEL_LINE_INVALID", "Choose a line of this challan.").setProperty("field", lat + "lineNo");
                }
                if (!nos.add(li.lineNo())) {
                    throw new MarunthagamException(ErrorKind.INVALID, "SALES_PARCEL_LINE_DUPLICATE", "A line appears twice in case " + (i + 1) + ".").setProperty("field", lat + "lineNo");
                }
                BigDecimal q = quantity(li.qty(), lat + "qty");
                BigDecimal left = room.get(li.lineNo()).subtract(q);
                if (left.signum() < 0) {
                    throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_PARCEL_QTY_EXCEEDED", "Line " + li.lineNo() + " has only " + SalesText.quantity(room.get(li.lineNo()).add(q)) + " left to put in cases.")
                            .setProperty("field", lat + "qty");
                }
                room.put(li.lineNo(), left);
                contents.add(new ChallanParcel.Content(li.lineNo(), q));
            }
            out.add(new ChallanParcel(c, i + 1, weight, note, contents, userId, now));
        }
        Map<String, Object> before = Map.of("cases", c.getParcels());
        parcels.deleteOfChallan(tenantId, id);
        parcels.saveAll(out);
        c.packedInto(out.size(), userId, now);
        challans.flush();
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("cases", out.size());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.DELIVERY_CHALLAN, id, "Set " + out.size() + " case" + (out.size() == 1 ? "" : "s") + " on challan " + c.getDocNo()).before(before).after(after));
        return view(c);
    }

    @Transactional(readOnly = true)
    public PodPageResponse pod(String state, UUID customerId, LocalDate from, LocalDate to, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String st = state == null || state.isBlank() || state.equalsIgnoreCase("ALL") ? null : state.trim().toUpperCase(Locale.ROOT);
        if (st != null && !st.equals("AWAITING") && !st.equals("DELIVERED")) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_POD_STATE_INVALID", "State must be AWAITING, DELIVERED or ALL.");
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_POD_DATE_RANGE_INVALID", "The 'from' date can't be after the 'to' date.");
        }
        List<DeliveryChallanStatus> states = st == null ? List.of(DeliveryChallanStatus.DISPATCHED, DeliveryChallanStatus.DELIVERED)
                : List.of(st.equals("AWAITING") ? DeliveryChallanStatus.DISPATCHED : DeliveryChallanStatus.DELIVERED);
        // The longest waiting come first while they are awaited; otherwise the latest.
        Sort order = Sort.by("AWAITING".equals(st) ? Sort.Direction.ASC : Sort.Direction.DESC, "dispatchedAt", "docNo");
        Instant now = clock.instant();
        Page<DeliveryChallan> found = challans.findSent(tenantId, states, customerId == null, customerId == null ? NO_ID : customerId, from == null ? LocalDate.EPOCH : from,
                to == null ? LAST_DAY : to, Paging.at(page, size).withSort(order));
        DeliveryChallanRepository.PodCounts counts = challans.countSent(tenantId);
        return new PodPageResponse(found.map(c -> mapper.toPod(c, c.getStatus() == DeliveryChallanStatus.DELIVERED ? "DELIVERED" : "AWAITING",
                days(c.getDispatchedAt(), c.getDeliveredAt() == null ? now : c.getDeliveredAt()))).getContent(),
                new PodSummaryResponse(counts.getAwaiting(), counts.getDelivered()), page, size, found.getTotalElements(), found.getTotalPages());
    }

    /** Shipment tracking (/wholesale/delivery): where every live challan stands and for how long. stage PACKED | DISPATCHED | DELIVERED, default the two open ones; late = open for lateAfterDays or more. */
    @Transactional(readOnly = true)
    public ShipmentPageResponse track(String stage, boolean lateOnly, String q, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String st = stage == null || stage.isBlank() || stage.equalsIgnoreCase("OPEN") ? null : stage.trim().toUpperCase(Locale.ROOT);
        if (st != null && !List.of("PACKED", "DISPATCHED", "DELIVERED").contains(st)) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_TRACK_STAGE_INVALID", "Stage must be PACKED, DISPATCHED, DELIVERED or OPEN.");
        }
        String search = q == null ? "" : q.trim().replaceAll("\\s+", " ");
        if (!search.isEmpty() && search.length() < 2) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_TRACK_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
        }
        Instant now = clock.instant();
        int late = properties.lateAfterDays();
        Instant lateSince = now.minus(Duration.ofDays(late));
        List<DeliveryChallanStatus> states = (st == null || lateOnly ? OPEN : List.of(DeliveryChallanStatus.valueOf(st))).stream()
                .filter(x -> st == null || x.name().equals(st)).toList();
        Sort order = Sort.by("DELIVERED".equals(st) ? Sort.Order.desc("since") : Sort.Order.asc("since"), Sort.Order.asc("docNo"));
        // Delivered is never late: asked for together, nothing is found.
        Page<DeliveryChallan> found = challans.track(tenantId, states, lateOnly ? lateSince : now.plus(Duration.ofDays(1)),
                search.isEmpty() ? "%" : SearchText.contains(search), Paging.at(page, size).withSort(order));
        DeliveryChallanRepository.TrackCounts counts = challans.countTracked(tenantId, lateSince, now.minus(Duration.ofDays(7)));
        return new ShipmentPageResponse(found.map(c -> {
            int days = days(c.getSince(), now);
            return mapper.toShipment(c, days, c.getStatus() != DeliveryChallanStatus.DELIVERED && days >= late);
        }).getContent(), new ShipmentSummaryResponse(counts.getPacked(), counts.getInTransit(), counts.getLate(), counts.getDelivered(), late),
                page, size, found.getTotalElements(), found.getTotalPages());
    }

    /** Whole days from one moment to the other. */
    private static int days(Instant from, Instant to) {
        return (int) Math.floorDiv(Duration.between(from, to).toSeconds(), Duration.ofDays(1).toSeconds());
    }

    // ------------------------------------------------------------------ helpers

    private static DeliveryChallan found(Optional<DeliveryChallan> challan) {
        return challan.orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_CHALLAN_NOT_FOUND", "This challan doesn't exist."));
    }

    private ChallanParcelsResponse view(DeliveryChallan c) {
        Map<Integer, BigDecimal> left = new LinkedHashMap<>();
        Map<Integer, DeliveryChallanLine> lines = new HashMap<>();
        for (DeliveryChallanLine l : c.getLines()) {
            left.put(l.getLineNo(), l.getPieces());
            lines.put(l.getLineNo(), l);
        }
        List<ChallanCaseResponse> cases = new ArrayList<>();
        for (ChallanParcel p : parcels.findByTenantIdAndChallanIdOrderByCaseNo(c.getTenantId(), c.getId())) {
            List<ChallanCaseLineResponse> packed = new ArrayList<>();
            for (ChallanParcelLine x : p.getLines()) {
                DeliveryChallanLine l = lines.get(x.getLineNo());
                packed.add(new ChallanCaseLineResponse(x.getLineNo(), l.getItemCode(), l.getItemName(), SalesText.quantity(x.getQty())));
                left.merge(x.getLineNo(), x.getQty().negate(), BigDecimal::add);
            }
            cases.add(new ChallanCaseResponse(p.getCaseNo(), SalesText.quantity(p.getWeightKg()), p.getNote(), packed));
        }
        List<ChallanUnassignedResponse> unassigned = left.entrySet().stream().filter(e -> e.getValue().signum() > 0)
                .map(e -> new ChallanUnassignedResponse(e.getKey(), lines.get(e.getKey()).getItemCode(), lines.get(e.getKey()).getItemName(), SalesText.quantity(e.getValue()))).toList();
        return new ChallanParcelsResponse(c.getId(), c.getDocNo(), c.getDocDate(), c.getStatus().name(), c.getCustomerName(), c.getOrderNo(), c.getParcels(), c.getVersion(), cases, unassigned);
    }

    private static BigDecimal weight(String text, String field) {
        String t = SalesOrderRules.clean(text);
        if (t == null) {
            return null;
        }
        try {
            BigDecimal w = new BigDecimal(t);
            if (w.signum() > 0 && w.compareTo(new BigDecimal("100000")) < 0 && w.scale() <= 3) {
                return w.setScale(3, RoundingMode.UNNECESSARY);
            }
        } catch (NumberFormatException e) {
            // falls through to the refusal below
        }
        throw new MarunthagamException(ErrorKind.INVALID, "SALES_PARCEL_WEIGHT_INVALID", "Enter the weight in kg above 0, up to 3 decimals, or leave it empty.").setProperty("field", field);
    }

    private static BigDecimal quantity(String text, String field) {
        String t = SalesOrderRules.clean(text);
        try {
            BigDecimal q = new BigDecimal(t == null ? "" : t);
            if (q.signum() > 0 && q.compareTo(new BigDecimal("100000")) < 0 && q.scale() <= 3) {
                return q.setScale(3, RoundingMode.UNNECESSARY);
            }
        } catch (NumberFormatException e) {
            // falls through to the refusal below
        }
        throw new MarunthagamException(ErrorKind.INVALID, "SALES_PARCEL_QTY_INVALID", "Enter a quantity above 0, up to 3 decimals.").setProperty("field", field);
    }
}
