package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryChallanRules;
import com.setupsworks.marunthagam.modules.sales.domain.SalesOrderRules;
import com.setupsworks.marunthagam.modules.sales.repository.ChallanParcelStore;
import com.setupsworks.marunthagam.modules.sales.repository.ChallanParcelStore.NewParcel;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryChallanStore;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryChallanStore.Header;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryChallanStore.Line;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Parcels (cases) of a delivery challan, the packing slip per case, and the delivery acknowledgement (POD) register (WHS-20). Reading needs
 * sales.challan.view, changing the parcels sales.challan.manage. Builder's rules (confidence C, RESEARCHED_ANSWERS.md): parcels are set while the challan
 * is PACKED, replacing the earlier set (the challan's parcel count follows); a case holds 1 or more challan lines and must hold something; the pieces of a
 * line over all cases may not pass its quantity plus free quantity; not everything has to be put in a case (the rest is shown as unassigned). A case's
 * weight is optional.
 */
@Service
public class ChallanParcelService {

    public static final int NOTE_MAX = 200;
    private static final int PAGE_MAX = 100;

    @Schema(name = "ChallanCaseLine")
    public record CaseLine(int lineNo, String itemCode, String itemName, String qty) {
    }

    @Schema(name = "ChallanCase")
    public record Case(int caseNo, String weightKg, String note, List<CaseLine> lines) {
    }

    @Schema(name = "ChallanUnassigned")
    public record Unassigned(int lineNo, String itemCode, String itemName, String qty) {
    }

    @Schema(name = "ChallanParcels")
    public record Parcels(UUID challanId, String docNo, LocalDate docDate, String status, String customerName, String orderNo, int parcels, long version, List<Case> cases, List<Unassigned> unassigned) {
    }

    @Schema(name = "ChallanCaseLineInput")
    public record CaseLineInput(Integer lineNo, String qty) {
    }

    @Schema(name = "ChallanCaseInput")
    public record CaseInput(String weightKg, String note, List<CaseLineInput> lines) {
    }

    @Schema(name = "PodRow")
    public record PodRow(UUID id, String docNo, LocalDate docDate, String customerName, String state, String lrNo, String transporterName, java.time.Instant dispatchedAt, java.time.Instant deliveredAt,
            String receivedBy, int days) {
    }

    @Schema(name = "PodSummary")
    public record PodSummary(long awaiting, long delivered) {
    }

    @Schema(name = "PodPage")
    public record PodPage(List<PodRow> items, PodSummary summary, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "ShipmentRow")
    public record ShipmentRow(UUID id, String docNo, LocalDate docDate, String orderNo, String customerName, String stage, int parcels, String lrNo, String transporterName, String vehicleNo, java.time.Instant since, int days,
            boolean late) {
    }

    @Schema(name = "ShipmentSummary")
    public record ShipmentSummary(long packed, long inTransit, long late, long deliveredThisWeek, int lateAfterDays) {
    }

    @Schema(name = "ShipmentPage")
    public record ShipmentPage(List<ShipmentRow> items, ShipmentSummary summary, int page, int size, long totalItems, int totalPages) {
    }

    private final DeliveryChallanProperties properties;
    private final DeliveryChallanStore challans;
    private final ChallanParcelStore store;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    ChallanParcelService(DeliveryChallanStore challans, ChallanParcelStore store, PermissionChecker permissions, AuditRecorder audit, Clock clock, DeliveryChallanProperties properties) {
        this.properties = properties;
        this.challans = challans;
        this.store = store;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Parcels get(UUID id) {
        permissions.require(DeliveryChallanService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return view(tenantId, find(tenantId, id, false));
    }

    @Transactional
    public Parcels replace(UUID id, List<CaseInput> input, String ifMatch) {
        permissions.require(DeliveryChallanService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Header c = find(tenantId, id, true);
        if (Versions.fromIfMatch(ifMatch) != c.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
        }
        if (!"PACKED".equals(c.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_CHALLAN_NOT_PACKED", "Cases can be set only while the challan is packed. This one is " + c.status().toLowerCase(Locale.ROOT) + ".");
        }
        if (input == null || input.isEmpty() || input.size() > DeliveryChallanRules.PARCELS_MAX) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_PARCEL_COUNT_INVALID", "Add 1 to " + DeliveryChallanRules.PARCELS_MAX + " cases.").setProperty("field", "cases");
        }
        Map<Integer, BigDecimal> room = new HashMap<>();
        for (Line l : challans.lines(tenantId, id)) {
            room.put(l.lineNo(), l.qty().add(l.freeQty()));
        }
        List<NewParcel> out = new ArrayList<>();
        for (int i = 0; i < input.size(); i++) {
            CaseInput ci = input.get(i);
            String at = "cases[" + i + "].";
            if (ci == null || ci.lines() == null || ci.lines().isEmpty()) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_PARCEL_EMPTY", "Case " + (i + 1) + " is empty. Put at least one medicine in it.").setProperty("field", at + "lines");
            }
            BigDecimal weight = weight(ci.weightKg(), at + "weightKg");
            String note = SalesOrderRules.clean(ci.note());
            if (note != null && (note.length() > NOTE_MAX || note.chars().anyMatch(Character::isISOControl))) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_PARCEL_NOTE_INVALID", "Write a note of up to " + NOTE_MAX + " characters, on one line.").setProperty("field", at + "note");
            }
            List<Integer> nos = new ArrayList<>();
            List<BigDecimal> qtys = new ArrayList<>();
            for (int j = 0; j < ci.lines().size(); j++) {
                CaseLineInput li = ci.lines().get(j);
                String lat = at + "lines[" + j + "].";
                if (li == null || li.lineNo() == null || !room.containsKey(li.lineNo())) {
                    throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_PARCEL_LINE_INVALID", "Choose a line of this challan.").setProperty("field", lat + "lineNo");
                }
                if (nos.contains(li.lineNo())) {
                    throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_PARCEL_LINE_DUPLICATE", "A line appears twice in case " + (i + 1) + ".").setProperty("field", lat + "lineNo");
                }
                BigDecimal q = quantity(li.qty(), lat + "qty");
                BigDecimal left = room.get(li.lineNo()).subtract(q);
                if (left.signum() < 0) {
                    throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_PARCEL_QTY_EXCEEDED", "Line " + li.lineNo() + " has only " + plain(room.get(li.lineNo()).add(q)) + " left to put in cases.")
                            .setProperty("field", lat + "qty");
                }
                room.put(li.lineNo(), left);
                nos.add(li.lineNo());
                qtys.add(q);
            }
            out.add(new NewParcel(i + 1, weight, note, nos, qtys));
        }
        store.replace(tenantId, id, out, TenantContext.userId().orElse(null), clock.instant());
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("cases", out.size());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.DELIVERY_CHALLAN, id, "Set " + out.size() + " case" + (out.size() == 1 ? "" : "s") + " on challan " + c.docNo()).before(Map.of("cases", c.parcels())).after(after));
        return view(tenantId, find(tenantId, id, false));
    }

    @Transactional(readOnly = true)
    public PodPage pod(String state, UUID customerId, LocalDate from, LocalDate to, int page, int size) {
        permissions.require(DeliveryChallanService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String st = state == null || state.isBlank() || state.equalsIgnoreCase("ALL") ? null : state.trim().toUpperCase(Locale.ROOT);
        if (st != null && !st.equals("AWAITING") && !st.equals("DELIVERED")) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_POD_STATE_INVALID", "State must be AWAITING, DELIVERED or ALL.");
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_POD_DATE_RANGE_INVALID", "The 'from' date can't be after the 'to' date.");
        }
        int sz = Math.min(Math.max(size, 1), PAGE_MAX);
        String status = st == null ? null : st.equals("AWAITING") ? "DISPATCHED" : "DELIVERED";
        long total = store.podCount(tenantId, status, customerId, from, to);
        long offset = (long) page * sz;
        List<PodRow> rows = offset >= total ? List.of() : store.pod(tenantId, status, customerId, from, to, clock.instant(), (int) offset, sz).stream()
                .map(r -> new PodRow(r.id(), r.docNo(), r.docDate(), r.customerName(), "DELIVERED".equals(r.status()) ? "DELIVERED" : "AWAITING", r.lrNo(), r.transporterName(), r.dispatchedAt(), r.deliveredAt(), r.receivedBy(), r.days()))
                .toList();
        long[] c = store.podCounts(tenantId);
        return new PodPage(rows, new PodSummary(c[0], c[1]), page, sz, total, (int) ((total + sz - 1) / sz));
    }

    /** Shipment tracking (/wholesale/delivery): where every live challan stands and for how long. stage PACKED | DISPATCHED | DELIVERED, default the two open ones; late = open for lateAfterDays or more. */
    @Transactional(readOnly = true)
    public ShipmentPage track(String stage, boolean lateOnly, String q, int page, int size) {
        permissions.require(DeliveryChallanService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String st = stage == null || stage.isBlank() || stage.equalsIgnoreCase("OPEN") ? null : stage.trim().toUpperCase(Locale.ROOT);
        if (st != null && !List.of("PACKED", "DISPATCHED", "DELIVERED").contains(st)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_TRACK_STAGE_INVALID", "Stage must be PACKED, DISPATCHED, DELIVERED or OPEN.");
        }
        String search = q == null ? "" : q.trim().replaceAll("\\s+", " ");
        if (!search.isEmpty() && search.length() < 2) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_TRACK_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
        }
        String like = search.isEmpty() ? null : "%" + search.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        int sz = Math.min(Math.max(size, 1), PAGE_MAX);
        java.time.Instant now = clock.instant();
        int late = properties.lateAfterDays();
        long total = store.trackCount(tenantId, st, lateOnly, like, late, now);
        long offset = (long) page * sz;
        List<ShipmentRow> rows = offset >= total ? List.of() : store.track(tenantId, st, lateOnly, like, late, now, (int) offset, sz).stream()
                .map(r -> new ShipmentRow(r.id(), r.docNo(), r.docDate(), r.orderNo(), r.customerName(), r.status(), r.parcels(), r.lrNo(), r.transporterName(), r.vehicleNo(), r.since(), r.days(), !"DELIVERED".equals(r.status()) && r.days() >= late))
                .toList();
        long[] c = store.trackCounts(tenantId, late, now);
        return new ShipmentPage(rows, new ShipmentSummary(c[0], c[1], c[2], c[3], late), page, sz, total, (int) ((total + sz - 1) / sz));
    }

    // ------------------------------------------------------------------ helpers

    private Header find(UUID tenantId, UUID id, boolean forUpdate) {
        return challans.find(tenantId, id, forUpdate).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_CHALLAN_NOT_FOUND", "This challan doesn't exist."));
    }

    private Parcels view(UUID tenantId, Header h) {
        List<ChallanParcelStore.Parcel> parcels = store.parcels(tenantId, h.id());
        List<ChallanParcelStore.PackedLine> packed = store.packed(tenantId, h.id());
        Map<Integer, BigDecimal> left = new LinkedHashMap<>();
        Map<Integer, Line> lines = new HashMap<>();
        for (Line l : challans.lines(tenantId, h.id())) {
            left.put(l.lineNo(), l.qty().add(l.freeQty()));
            lines.put(l.lineNo(), l);
        }
        List<Case> cases = new ArrayList<>();
        for (ChallanParcelStore.Parcel p : parcels) {
            List<CaseLine> cl = packed.stream().filter(x -> x.caseNo() == p.caseNo()).map(x -> new CaseLine(x.lineNo(), x.itemCode(), x.itemName(), plain(x.qty()))).toList();
            packed.stream().filter(x -> x.caseNo() == p.caseNo()).forEach(x -> left.merge(x.lineNo(), x.qty().negate(), BigDecimal::add));
            cases.add(new Case(p.caseNo(), p.weightKg() == null ? null : p.weightKg().setScale(3, RoundingMode.UNNECESSARY).toPlainString(), p.note(), cl));
        }
        List<Unassigned> un = left.entrySet().stream().filter(e -> e.getValue().signum() > 0).map(e -> new Unassigned(e.getKey(), lines.get(e.getKey()).itemCode(), lines.get(e.getKey()).itemName(), plain(e.getValue()))).toList();
        return new Parcels(h.id(), h.docNo(), h.docDate(), h.status(), h.customerName(), h.orderNo(), h.parcels(), h.version(), cases, un);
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
        throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_PARCEL_WEIGHT_INVALID", "Enter the weight in kg above 0, up to 3 decimals, or leave it empty.").setProperty("field", field);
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
        throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_PARCEL_QTY_INVALID", "Enter a quantity above 0, up to 3 decimals.").setProperty("field", field);
    }

    private static String plain(BigDecimal v) {
        return v.setScale(3, RoundingMode.HALF_UP).toPlainString();
    }
}
