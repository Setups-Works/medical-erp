package com.setupsworks.marunthagam.modules.channels.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.modules.channels.domain.OrderStatus;
import com.setupsworks.marunthagam.modules.channels.repository.OnlineStore;
import com.setupsworks.marunthagam.modules.channels.repository.OnlineStore.Line;
import com.setupsworks.marunthagam.modules.channels.repository.OnlineStore.Order;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.BillingItems;
import com.setupsworks.marunthagam.modules.files.api.FileKind;
import com.setupsworks.marunthagam.modules.files.api.FileStore;
import com.setupsworks.marunthagam.modules.files.api.StoredFileContent;
import com.setupsworks.marunthagam.modules.notification.api.WhatsAppMedia;
import com.setupsworks.marunthagam.modules.sales.api.DraftBills;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The staff side of /orders/online: see, match, accept as a draft bill, move and reject orders. */
@Service
public class OnlineOrderService {

    public static final String VIEW = "online.order.view";
    public static final String MANAGE = "online.order.manage";
    static final String PURPOSE = "ONLINE_RX";

    @Schema(name = "OnlineOrderSummary")
    public record Summary(UUID id, String channel, String externalRef, String status, String customerName, int lines, boolean hasPrescription,
            Instant receivedAt) {
    }

    @Schema(name = "OnlineOrderPage")
    public record Page(List<Summary> items, int page, int size, long totalItems, int totalPages, boolean canManage) {
    }

    @Schema(name = "OnlineOrderLine")
    public record DetailLine(int lineNo, String text, UUID itemId, String itemName, String schedule, BigDecimal qty) {
    }

    @Schema(name = "OnlineOrderDetail")
    public record Detail(Summary order, String phone, String address, String note, List<DetailLine> lines, List<String> next, UUID heldBillId,
            String rejectReason, boolean canManage, long version) {
    }

    public record LineEdit(String text, UUID itemId, BigDecimal qty) {
    }

    private final OnlineStore store;
    private final OnlineContext context;
    private final ChannelProperties properties;
    private final BillingItems items;
    private final DraftBills drafts;
    private final FileStore files;
    private final WhatsAppMedia media;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    OnlineOrderService(OnlineStore store, OnlineContext context, ChannelProperties properties, BillingItems items, DraftBills drafts, FileStore files,
            WhatsAppMedia media, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.context = context;
        this.properties = properties;
        this.items = items;
        this.drafts = drafts;
        this.files = files;
        this.media = media;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Page list(String status, String channel, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        long total = store.count(status, channel);
        return new Page(store.orders(status, channel, page, size).stream()
                .map(o -> summary(o, context.details(tenantId, o.id(), o.details()), store.lines(o.id()).size())).toList(),
                page, size, total, (int) ((total + size - 1) / size), permissions.has(MANAGE));
    }

    @Transactional(readOnly = true)
    public Detail get(UUID id) {
        permissions.require(VIEW);
        return detail(find(id));
    }

    /** Matching the customer's words to medicines and quantities; only before the order is accepted. */
    @Transactional
    public Detail edit(UUID id, List<LineEdit> edits, long version) {
        permissions.require(MANAGE);
        Order order = find(id);
        require(order, "NEW");
        if (edits.size() > properties.maxLines()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "ONLINE_TOO_MANY_LINES", "An order takes at most " + properties.maxLines() + " lines.");
        }
        List<Line> lines = new ArrayList<>();
        for (LineEdit e : edits) {
            lines.add(new Line(lines.size() + 1, e.text().strip(), e.itemId(), e.qty()));
        }
        known(lines);
        moved(store.move(id, version, "NEW", null, null, TenantContext.userId().orElse(null), clock.instant()));
        store.replaceLines(id, lines);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ONLINE_ORDER, id, "Matched the lines of an online order"));
        return detail(find(id));
    }

    /** Accept: a held bill the counter recalls and bills, so stock, tax and prescription checks stay where they are. */
    @Transactional
    public Detail accept(UUID id, long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Order order = find(id);
        require(order, "NEW");
        List<Line> lines = store.lines(id);
        if (lines.isEmpty() || lines.stream().anyMatch(l -> l.itemId() == null || l.qty() == null)) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "ONLINE_LINES_UNMATCHED", "Choose a medicine and a quantity for every line first.");
        }
        Details details = context.details(tenantId, id, order.details());
        String name = details.name() == null ? null : details.name().replaceAll("\\p{Cntrl}", " ").strip();
        UUID held = drafts.hold(order.branchId(), "Online order " + shortNo(id), name == null || name.length() <= 100 ? name : name.substring(0, 100),
                "Online order by " + order.channel(), lines.stream().map(l -> new DraftBills.Line(l.itemId(), l.qty())).toList(), id);
        moved(store.move(id, version, "ACCEPTED", held, null, TenantContext.userId().orElse(null), clock.instant()));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ONLINE_ORDER, id, "Accepted an online order as a draft bill"));
        return detail(find(id));
    }

    @Transactional
    public Detail reject(UUID id, String reason, long version) {
        permissions.require(MANAGE);
        require(find(id), "NEW");
        moved(store.move(id, version, "REJECTED", null, reason.strip(), TenantContext.userId().orElse(null), clock.instant()));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ONLINE_ORDER, id, "Rejected an online order"));
        return detail(find(id));
    }

    @Transactional
    public Detail advance(UUID id, String status, long version) {
        permissions.require(MANAGE);
        Order order = find(id);
        if (!OrderStatus.next(order.status()).contains(status)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "ONLINE_STEP_INVALID", "This order can't move there.");
        }
        if ("CANCELLED".equals(status) && order.heldBillId() != null) {
            drafts.discard(order.heldBillId());
        }
        moved(store.move(id, version, status, null, null, TenantContext.userId().orElse(null), clock.instant()));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ONLINE_ORDER, id, "Online order moved to " + status));
        return detail(find(id));
    }

    /** The customer's prescription; a WhatsApp picture is fetched and kept the first time it is opened. */
    @Transactional
    public StoredFileContent prescription(UUID id) {
        permissions.require(VIEW);
        Order order = find(id);
        UUID fileId = order.fileId();
        if (fileId == null && order.mediaId() != null) {
            var got = media.fetch(order.mediaId(), properties.maxPrescriptionBytes());
            fileId = files.put(PURPOSE, "prescription", got.bytes(), java.util.Set.of(FileKind.JPEG, FileKind.PNG, FileKind.PDF),
                    properties.maxPrescriptionBytes()).id();
            store.file(id, fileId);
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ONLINE_ORDER, id, "Saved the prescription sent on WhatsApp"));
        }
        if (fileId == null) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "ONLINE_NO_PRESCRIPTION", "No prescription came with this order.");
        }
        return files.get(fileId).orElseThrow(OnlineOrderService::notFound);
    }

    private Detail detail(Order o) {
        UUID tenantId = TenantContext.requireTenantId();
        Details d = context.details(tenantId, o.id(), o.details());
        List<Line> lines = store.lines(o.id());
        Map<UUID, BillingItems.Item> known = found(tenantId, lines);
        return new Detail(summary(o, d, lines.size()), d.phone(), d.address(), d.note(), lines.stream().map(l -> {
            var item = l.itemId() == null ? null : known.get(l.itemId());
            return new DetailLine(l.lineNo(), l.text(), l.itemId(), item == null ? null : item.name(), item == null ? null : item.schedule(), l.qty());
        }).toList(), OrderStatus.next(o.status()), o.heldBillId(), o.rejectReason(), permissions.has(MANAGE), o.version());
    }

    private Map<UUID, BillingItems.Item> found(UUID tenantId, List<Line> lines) {
        var ids = lines.stream().map(Line::itemId).filter(java.util.Objects::nonNull).distinct().toList();
        return ids.isEmpty() ? Map.of() : items.find(tenantId, ids).stream().collect(Collectors.toMap(BillingItems.Item::id, i -> i));
    }

    private void known(List<Line> lines) {
        var found = found(TenantContext.requireTenantId(), lines);
        if (lines.stream().anyMatch(l -> l.itemId() != null && !found.containsKey(l.itemId()))) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "ONLINE_ITEM_UNKNOWN", "Choose a medicine from your own list.").setProperty("field", "itemId");
        }
    }

    private static Summary summary(Order o, Details d, int lines) {
        return new Summary(o.id(), o.channel(), o.externalRef(), o.status(), d.name(), lines, o.fileId() != null || o.mediaId() != null, o.receivedAt());
    }

    static String shortNo(UUID id) {
        String s = id.toString();
        return s.substring(s.length() - 8).toUpperCase(java.util.Locale.ROOT);
    }

    private Order find(UUID id) {
        return store.order(id).orElseThrow(OnlineOrderService::notFound);
    }

    static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "ONLINE_ORDER_NOT_FOUND", "This order doesn't exist.");
    }

    private static void require(Order order, String status) {
        if (!status.equals(order.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "ONLINE_STEP_INVALID", "This order has already moved on.");
        }
    }

    private static void moved(boolean ok) {
        if (!ok) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this order. Refresh and try again.");
        }
    }
}
