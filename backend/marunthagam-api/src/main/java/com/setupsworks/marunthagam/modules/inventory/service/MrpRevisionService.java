package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.inventory.domain.MrpChange;
import com.setupsworks.marunthagam.modules.inventory.domain.StockRules;
import com.setupsworks.marunthagam.modules.inventory.repository.BatchDetailStore;
import com.setupsworks.marunthagam.modules.inventory.repository.MrpRevisionStore;
import com.setupsworks.marunthagam.modules.inventory.repository.MrpRevisionStore.Line;
import com.setupsworks.marunthagam.modules.inventory.repository.MrpRevisionStore.Revision;
import com.setupsworks.marunthagam.modules.inventory.repository.MrpRevisionStore.Row;
import com.setupsworks.marunthagam.modules.inventory.repository.StockStore;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MRP revision (INV-19): the new price a manufacturer notified, from today or a later day, for one batch or every batch of the
 * medicine, in all branches. From that day the stock already on the shelf is sold at the new price; the lines keep the old prices and
 * what was on hand, which is the list of packs to relabel. Posted documents keep the price they were made with. Raising an MRP is
 * refused unless {@code stock.mrp_increase_allowed} is on, and then only for one named batch. Reading needs inventory.stock.view,
 * changing inventory.mrp.revise. Sources: RESEARCHED_ANSWERS.md "MRP revision".
 */
@Service
public class MrpRevisionService {

    public static final String REVISE = "inventory.mrp.revise";
    static final int LIMIT = 100;
    private static final int MOST_DAYS_AHEAD = 365;

    /** {@code batchId} null = every batch of {@code itemId} above the new MRP. */
    public record NewRevision(UUID itemId, UUID batchId, BigDecimal mrp, BigDecimal ptr, BigDecimal pts, LocalDate effectiveFrom, String reason) {
    }

    @Schema(name = "MrpRevisionLine")
    public record LineView(UUID batchId, String branchName, String batchNo, String oldMrp, String newMrp, String oldPtr, String newPtr,
            @Schema(description = "On hand when the price changed: packs to relabel") String qtyOnHand,
            @Schema(description = "False: the branch already had this batch at the new MRP, so it was left alone") boolean changed) {
    }

    @Schema(name = "MrpRevision")
    public record View(UUID id, UUID itemId, String itemName, String batchNo, String newMrp, String newPtr, String newPts, LocalDate effectiveFrom,
            String reason, @Schema(description = "SCHEDULED, APPLIED or CANCELLED") String status, Instant appliedAt, Instant createdAt, String createdByName,
            List<LineView> lines) {
    }

    @Schema(name = "MrpRevisions")
    public record Views(List<View> items) {
    }

    @Schema(name = "ItemPriceEntry")
    public record PriceEntry(Instant at, String batchNo, String branchName, @Schema(description = "Absent: the MRP it came in at") String oldMrp,
            String mrp, String reason) {
    }

    @Schema(name = "ItemPriceHistory")
    public record PriceHistory(List<PriceEntry> items) {
    }

    private final MrpRevisionStore store;
    private final BatchDetailStore batches;
    private final StockStore stock;
    private final SettingsFacade settings;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    MrpRevisionService(MrpRevisionStore store, BatchDetailStore batches, StockStore stock, SettingsFacade settings, PermissionChecker permissions,
            AuditRecorder audit, Clock clock) {
        this.store = store;
        this.batches = batches;
        this.stock = stock;
        this.settings = settings;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Views list(UUID itemId) {
        permissions.require(StockService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        requireItem(tenantId, itemId);
        return new Views(views(tenantId, store.ofItem(tenantId, itemId, LIMIT)));
    }

    @Transactional(readOnly = true)
    public PriceHistory history(UUID itemId) {
        permissions.require(StockService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        requireItem(tenantId, itemId);
        return new PriceHistory(store.prices(tenantId, itemId, LIMIT).stream()
                .map(h -> new PriceEntry(h.at(), h.batchNo(), h.branchName(), text(h.oldMrp()), text(h.mrp()), h.reason())).toList());
    }

    @Transactional
    public View create(NewRevision in) {
        permissions.require(REVISE);
        UUID tenantId = TenantContext.requireTenantId();
        requireItem(tenantId, in.itemId());
        LocalDate today = StockRules.today(clock);
        LocalDate from = in.effectiveFrom() == null ? today : in.effectiveFrom();
        if (from.isBefore(today) || from.isAfter(today.plusDays(MOST_DAYS_AHEAD))) {
            throw field(HttpStatus.BAD_REQUEST, "INVENTORY_MRP_DATE_INVALID", "effectiveFrom", "Choose today or a day within the next year.");
        }
        String reason = in.reason().trim().replaceAll("\\s+", " ");
        if (reason.length() < 3) {
            throw field(HttpStatus.BAD_REQUEST, "INVENTORY_MRP_REASON_INVALID", "reason", "Give a reason of 3 to 200 characters.");
        }
        if (in.ptr() != null && in.ptr().compareTo(in.mrp()) > 0) {
            throw field(HttpStatus.BAD_REQUEST, "INVENTORY_MRP_RATE_ABOVE", "ptr", "The PTR can't be more than the MRP.");
        }
        if (in.pts() != null && in.pts().compareTo(in.ptr() == null ? in.mrp() : in.ptr()) > 0) {
            throw field(HttpStatus.BAD_REQUEST, "INVENTORY_MRP_RATE_ABOVE", "pts", "The PTS can't be more than the PTR.");
        }
        BatchDetailStore.Batch one = in.batchId() == null ? null : batches.find(tenantId, in.batchId()).filter(b -> b.itemId().equals(in.itemId()))
                .orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "INVENTORY_BATCH_NOT_FOUND", "This batch doesn't exist."));
        String batchNo = one == null ? null : one.batchNo();
        LocalDate expiry = one == null ? null : one.expiryDate();
        List<Row> rows = store.reached(tenantId, in.itemId(), batchNo, expiry, in.mrp(), true);
        if (rows.isEmpty()) {
            throw field(HttpStatus.CONFLICT, "INVENTORY_MRP_NOTHING_TO_CHANGE", "mrp", one == null ? "No batch of this medicine has a higher MRP than this."
                    : "This batch already has this MRP.");
        }
        if (rows.stream().anyMatch(r -> r.mrp().compareTo(in.mrp()) < 0) && !settings.flag("stock.mrp_increase_allowed")) {
            throw field(HttpStatus.UNPROCESSABLE_ENTITY, "INVENTORY_MRP_INCREASE_OFF", "mrp",
                    "The new MRP is higher than the one on the pack. Packs can't be sold above their printed price, so this is switched off in Settings.");
        }
        for (Row r : rows) {
            if (store.taken(tenantId, in.itemId(), r, in.mrp())) {
                throw field(HttpStatus.CONFLICT, "INVENTORY_MRP_BATCH_EXISTS", "mrp", r.branchName() + " already has batch " + r.batchNo()
                        + " at this MRP as well. Move the stock onto that one with a stock adjustment.");
            }
            if (in.ptr() == null && r.ptr() != null && r.ptr().compareTo(in.mrp()) > 0) {
                throw field(HttpStatus.BAD_REQUEST, "INVENTORY_MRP_PTR_NEEDED", "ptr", "Enter the new PTR: batch " + r.batchNo() + " has a PTR above the new MRP.");
            }
        }
        UUID id = Uuids.v7();
        Instant now = clock.instant();
        try {
            store.insert(tenantId, id, in.itemId(), batchNo, expiry, in.mrp(), in.ptr(), in.pts(), from, reason, TenantContext.userId().orElse(null), now);
        } catch (DuplicateKeyException e) {
            throw field(HttpStatus.CONFLICT, "INVENTORY_MRP_ALREADY_SCHEDULED", "effectiveFrom", "A price change is already waiting for its date here. Cancel it first.");
        }
        if (from.isAfter(today)) {
            Map<String, Object> after = new LinkedHashMap<>();
            after.put("mrp", text(in.mrp()));
            after.put("effectiveFrom", from.toString());
            after.put("batchNo", batchNo);
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.MRP_REVISION, id, "Planned a new MRP from " + from + ": " + reason).after(after));
        } else {
            apply(tenantId, id);
        }
        return view(tenantId, id);
    }

    @Transactional
    public View cancel(UUID id) {
        permissions.require(REVISE);
        UUID tenantId = TenantContext.requireTenantId();
        Revision r = store.find(tenantId, id, true).orElseThrow(MrpRevisionService::notFound);
        if (!"SCHEDULED".equals(r.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "INVENTORY_MRP_NOT_SCHEDULED",
                    "This price change is " + r.status().toLowerCase(java.util.Locale.ROOT) + ", so it can't be cancelled.");
        }
        store.setStatus(tenantId, id, "CANCELLED", null, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.CANCEL, AuditEntity.MRP_REVISION, id, "Cancelled the new MRP planned for " + r.effectiveFrom()));
        return view(tenantId, id);
    }

    /** The job's step for the tenant in context: every revision whose day has come. Returns how many were applied. */
    @Transactional
    public int applyDue() {
        UUID tenantId = TenantContext.requireTenantId();
        List<UUID> due = store.due(tenantId, StockRules.today(clock));
        due.forEach(id -> apply(tenantId, id));
        return due.size();
    }

    private void apply(UUID tenantId, UUID id) {
        Revision r = store.find(tenantId, id, true).orElseThrow(MrpRevisionService::notFound);
        if (!"SCHEDULED".equals(r.status())) {
            return; // another server applied it first
        }
        UUID by = TenantContext.userId().orElse(null);
        Instant now = clock.instant();
        boolean mayRise = settings.flag("stock.mrp_increase_allowed");
        for (Row row : store.reached(tenantId, r.itemId(), r.batchNo(), r.expiry(), r.newMrp(), true)) {
            boolean changed = (mayRise || row.mrp().compareTo(r.newMrp()) > 0) && !store.taken(tenantId, r.itemId(), row, r.newMrp());
            MrpChange c = MrpChange.of(r.newMrp(), r.newPtr(), r.newPts(), row.ptr(), row.pts(), row.sellingRate());
            store.apply(tenantId, id, row, c, changed, by, now);
            if (changed) {
                audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.BATCH, row.batchId(), "New MRP for batch " + row.batchNo() + " of " + r.itemName()
                        + " at " + row.branchName() + ": " + r.reason()).before(prices(row.mrp(), row.ptr())).after(prices(c.mrp(), c.ptr())));
            }
        }
        store.setStatus(tenantId, id, "APPLIED", now, by, now);
    }

    private static Map<String, Object> prices(BigDecimal mrp, BigDecimal ptr) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("mrp", text(mrp));
        m.put("ptr", text(ptr));
        return m;
    }

    private View view(UUID tenantId, UUID id) {
        return views(tenantId, List.of(store.find(tenantId, id, false).orElseThrow(MrpRevisionService::notFound))).getFirst();
    }

    private List<View> views(UUID tenantId, List<Revision> rows) {
        Map<UUID, List<Line>> lines = store.lines(tenantId, rows.stream().map(Revision::id).toList()).stream().collect(Collectors.groupingBy(Line::revisionId));
        return rows.stream().map(r -> new View(r.id(), r.itemId(), r.itemName(), r.batchNo(), text(r.newMrp()), text(r.newPtr()), text(r.newPts()), r.effectiveFrom(),
                r.reason(), r.status(), r.appliedAt(), r.createdAt(), r.createdByName(), lines.getOrDefault(r.id(), List.of()).stream()
                        .map(l -> new LineView(l.batchId(), l.branchName(), l.batchNo(), text(l.oldMrp()), text(l.newMrp()), text(l.oldPtr()), text(l.newPtr()),
                                text(l.qty()), l.changed())).toList())).toList();
    }

    private void requireItem(UUID tenantId, UUID itemId) {
        if (stock.item(tenantId, itemId).isEmpty()) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "INVENTORY_ITEM_NOT_FOUND", "This medicine doesn't exist.");
        }
    }

    private static String text(BigDecimal v) {
        return v == null ? null : StockRules.text(v);
    }

    private static MarunthagamException field(HttpStatus status, String code, String field, String message) {
        return new MarunthagamException(status, code, message).setProperty("field", field);
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "INVENTORY_MRP_REVISION_NOT_FOUND", "This price change doesn't exist.");
    }
}
