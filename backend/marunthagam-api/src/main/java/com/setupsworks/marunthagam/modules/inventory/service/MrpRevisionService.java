package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.inventory.domain.MrpChange;
import com.setupsworks.marunthagam.modules.inventory.domain.MrpRevision;
import com.setupsworks.marunthagam.modules.inventory.domain.MrpRevisionLine;
import com.setupsworks.marunthagam.modules.inventory.domain.StockRules;
import com.setupsworks.marunthagam.modules.inventory.dto.request.MrpRevisionRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.response.ItemPriceHistoryResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.MrpRevisionResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.MrpRevisionsResponse;
import com.setupsworks.marunthagam.modules.inventory.mapper.MrpRevisionMapper;
import com.setupsworks.marunthagam.modules.inventory.repository.BatchDetailQueries;
import com.setupsworks.marunthagam.modules.inventory.repository.MrpRevisionLineRepository;
import com.setupsworks.marunthagam.modules.inventory.repository.MrpRevisionQueries.Line;
import com.setupsworks.marunthagam.modules.inventory.repository.MrpRevisionQueries.Revision;
import com.setupsworks.marunthagam.modules.inventory.repository.MrpRevisionQueries.Row;
import com.setupsworks.marunthagam.modules.inventory.repository.MrpRevisionQueries;
import com.setupsworks.marunthagam.modules.inventory.repository.MrpRevisionRepository;
import com.setupsworks.marunthagam.modules.inventory.repository.StockBatchRepository;
import com.setupsworks.marunthagam.modules.inventory.repository.StockQueries;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.TenantContext;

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

    private final MrpRevisionRepository revisions;
    private final MrpRevisionLineRepository lines;
    private final StockBatchRepository stockBatches;
    private final MrpRevisionQueries store;
    private final BatchDetailQueries batches;
    private final StockQueries stock;
    private final SettingsFacade settings;
    private final AuditRecorder audit;
    private final Clock clock;
    private final MrpRevisionMapper mapper;

    MrpRevisionService(MrpRevisionRepository revisions, MrpRevisionLineRepository lines, StockBatchRepository stockBatches,
            MrpRevisionQueries store, BatchDetailQueries batches, StockQueries stock, SettingsFacade settings, AuditRecorder audit, Clock clock, MrpRevisionMapper mapper) {
        this.mapper = mapper;
        this.revisions = revisions;
        this.lines = lines;
        this.stockBatches = stockBatches;
        this.store = store;
        this.batches = batches;
        this.stock = stock;
        this.settings = settings;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public MrpRevisionsResponse list(UUID itemId) {
        UUID tenantId = TenantContext.requireTenantId();
        requireItem(tenantId, itemId);
        return new MrpRevisionsResponse(views(tenantId, store.ofItem(tenantId, itemId, LIMIT)));
    }

    @Transactional(readOnly = true)
    public ItemPriceHistoryResponse history(UUID itemId) {
        UUID tenantId = TenantContext.requireTenantId();
        requireItem(tenantId, itemId);
        return new ItemPriceHistoryResponse(store.prices(tenantId, itemId, LIMIT).stream().map(mapper::toPrice).toList());
    }

    @Transactional
    public MrpRevisionResponse create(MrpRevisionRequest in) {
        UUID tenantId = TenantContext.requireTenantId();
        requireItem(tenantId, in.itemId());
        BigDecimal mrp = new BigDecimal(in.mrp());
        BigDecimal ptr = decimal(in.ptr());
        BigDecimal pts = decimal(in.pts());
        LocalDate today = StockRules.today(clock);
        LocalDate from = in.effectiveFrom() == null ? today : in.effectiveFrom();
        if (from.isBefore(today) || from.isAfter(today.plusDays(MOST_DAYS_AHEAD))) {
            throw field(ErrorKind.INVALID, "INVENTORY_MRP_DATE_INVALID", "effectiveFrom", "Choose today or a day within the next year.");
        }
        String reason = in.reason().trim().replaceAll("\\s+", " ");
        if (reason.length() < 3) {
            throw field(ErrorKind.INVALID, "INVENTORY_MRP_REASON_INVALID", "reason", "Give a reason of 3 to 200 characters.");
        }
        if (ptr != null && ptr.compareTo(mrp) > 0) {
            throw field(ErrorKind.INVALID, "INVENTORY_MRP_RATE_ABOVE", "ptr", "The PTR can't be more than the MRP.");
        }
        if (pts != null && pts.compareTo(ptr == null ? mrp : ptr) > 0) {
            throw field(ErrorKind.INVALID, "INVENTORY_MRP_RATE_ABOVE", "pts", "The PTS can't be more than the PTR.");
        }
        BatchDetailQueries.Batch one = in.batchId() == null ? null : batches.find(tenantId, in.batchId()).filter(b -> b.itemId().equals(in.itemId()))
                .orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "INVENTORY_BATCH_NOT_FOUND", "This batch doesn't exist."));
        String batchNo = one == null ? null : one.batchNo();
        LocalDate expiry = one == null ? null : one.expiryDate();
        List<Row> rows = store.reached(tenantId, in.itemId(), batchNo, expiry, mrp);
        if (rows.isEmpty()) {
            throw field(ErrorKind.CONFLICT, "INVENTORY_MRP_NOTHING_TO_CHANGE", "mrp", one == null ? "No batch of this medicine has a higher MRP than this."
                    : "This batch already has this MRP.");
        }
        if (rows.stream().anyMatch(r -> r.mrp().compareTo(mrp) < 0) && !settings.flag("stock.mrp_increase_allowed")) {
            throw field(ErrorKind.RULE_VIOLATION, "INVENTORY_MRP_INCREASE_OFF", "mrp",
                    "The new MRP is higher than the one on the pack. Packs can't be sold above their printed price, so this is switched off in Settings.");
        }
        for (Row r : rows) {
            if (store.taken(tenantId, in.itemId(), r, mrp)) {
                throw field(ErrorKind.CONFLICT, "INVENTORY_MRP_BATCH_EXISTS", "mrp", r.branchName() + " already has batch " + r.batchNo()
                        + " at this MRP as well. Move the stock onto that one with a stock adjustment.");
            }
            if (ptr == null && r.ptr() != null && r.ptr().compareTo(mrp) > 0) {
                throw field(ErrorKind.INVALID, "INVENTORY_MRP_PTR_NEEDED", "ptr", "Enter the new PTR: batch " + r.batchNo() + " has a PTR above the new MRP.");
            }
        }
        revisions.lockKey("mrp-revision:" + tenantId + ":" + in.itemId());
        if (revisions.findScheduled(tenantId, in.itemId()).stream()
                .anyMatch(r -> Objects.equals(r.getBatchNo(), batchNo) && Objects.equals(r.getExpiryDate(), expiry))) {
            throw field(ErrorKind.CONFLICT, "INVENTORY_MRP_ALREADY_SCHEDULED", "effectiveFrom", "A price change is already waiting for its date here. Cancel it first.");
        }
        MrpRevision saved = revisions.save(new MrpRevision(tenantId, in.itemId(), batchNo, expiry, mrp, ptr, pts, from, reason,
                TenantContext.userId().orElse(null), clock.instant()));
        UUID id = saved.getId();
        if (from.isAfter(today)) {
            Map<String, Object> after = new LinkedHashMap<>();
            after.put("mrp", text(mrp));
            after.put("effectiveFrom", from.toString());
            after.put("batchNo", batchNo);
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.MRP_REVISION, id, "Planned a new MRP from " + from + ": " + reason).after(after));
        } else {
            apply(tenantId, saved);
        }
        return view(tenantId, id);
    }

    @Transactional
    public MrpRevisionResponse cancel(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        MrpRevision r = revisions.findForUpdate(tenantId, id).orElseThrow(MrpRevisionService::notFound);
        if (!r.isScheduled()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "INVENTORY_MRP_NOT_SCHEDULED",
                    "This price change is " + r.getStatus().toLowerCase(Locale.ROOT) + ", so it can't be cancelled.");
        }
        r.cancel(TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.CANCEL, AuditEntity.MRP_REVISION, id, "Cancelled the new MRP planned for " + r.getEffectiveFrom()));
        return view(tenantId, id);
    }

    /** The job's step for the tenant in context: every revision whose day has come. Returns how many were applied. */
    @Transactional
    public int applyDue() {
        UUID tenantId = TenantContext.requireTenantId();
        List<UUID> due = revisions.findDue(tenantId, StockRules.today(clock));
        due.forEach(id -> revisions.findForUpdate(tenantId, id).ifPresent(r -> apply(tenantId, r)));
        return due.size();
    }

    private void apply(UUID tenantId, MrpRevision r) {
        if (!r.isScheduled()) {
            return; // another server applied it first
        }
        UUID by = TenantContext.userId().orElse(null);
        Instant now = clock.instant();
        boolean mayRise = settings.flag("stock.mrp_increase_allowed");
        String itemName = stock.item(tenantId, r.getItemId()).orElseThrow().name();
        for (Row row : store.reached(tenantId, r.getItemId(), r.getBatchNo(), r.getExpiryDate(), r.getNewMrp())) {
            boolean changed = (mayRise || row.mrp().compareTo(r.getNewMrp()) > 0) && !store.taken(tenantId, r.getItemId(), row, r.getNewMrp());
            MrpChange c = MrpChange.of(r.getNewMrp(), r.getNewPtr(), r.getNewPts(), row.ptr(), row.pts(), row.sellingRate());
            if (changed) {
                stockBatches.findForUpdate(tenantId, row.batchId()).orElseThrow().reprice(c, by, now);
                audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.BATCH, row.batchId(), "New MRP for batch " + row.batchNo() + " of " + itemName
                        + " at " + row.branchName() + ": " + r.getReason()).before(prices(row.mrp(), row.ptr())).after(prices(c.mrp(), c.ptr())));
            }
            lines.save(new MrpRevisionLine(tenantId, r.getId(), row.batchId(), row.branchId(), row.batchNo(), row.mrp(), row.ptr(), row.pts(),
                    row.sellingRate(), c.mrp(), c.ptr(), c.pts(), c.sellingRate(), row.qty(), changed));
        }
        r.applied(by, now);
    }

    private static Map<String, Object> prices(BigDecimal mrp, BigDecimal ptr) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("mrp", text(mrp));
        m.put("ptr", text(ptr));
        return m;
    }

    private MrpRevisionResponse view(UUID tenantId, UUID id) {
        return views(tenantId, List.of(store.find(tenantId, id).orElseThrow(MrpRevisionService::notFound))).getFirst();
    }

    private List<MrpRevisionResponse> views(UUID tenantId, List<Revision> rows) {
        Map<UUID, List<Line>> reached = store.lines(tenantId, rows.stream().map(Revision::id).toList()).stream()
                .collect(Collectors.groupingBy(Line::revisionId));
        return rows.stream().map(r -> mapper.toResponse(r, reached.getOrDefault(r.id(), List.of()).stream().map(mapper::toLine).toList()))
                .toList();
    }

    private static BigDecimal decimal(String v) {
        return v == null ? null : new BigDecimal(v);
    }

    private void requireItem(UUID tenantId, UUID itemId) {
        if (stock.item(tenantId, itemId).isEmpty()) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "INVENTORY_ITEM_NOT_FOUND", "This medicine doesn't exist.");
        }
    }

    private static String text(BigDecimal v) {
        return v == null ? null : StockRules.text(v);
    }

    private static MarunthagamException field(ErrorKind status, String code, String field, String message) {
        return new MarunthagamException(status, code, message).setProperty("field", field);
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "INVENTORY_MRP_REVISION_NOT_FOUND", "This price change doesn't exist.");
    }
}
