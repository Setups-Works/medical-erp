package com.setupsworks.marunthagam.modules.channels.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.modules.channels.repository.OnlineStore;
import com.setupsworks.marunthagam.modules.channels.repository.OnlineStore.Channel;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.BillingItems;
import com.setupsworks.marunthagam.modules.files.api.FileKind;
import com.setupsworks.marunthagam.modules.files.api.FileStore;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.TenantFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The business's own order page (OMN-02). No account: the shop key names the business, and the reference the browser makes
 * for an order is the customer's secret to follow or cancel it (only its hash is stored).
 */
@Service
public class ShopService {

    private static final String CHANNEL = "CUSTOMER_APP";

    @Schema(name = "ShopInfo")
    public record Shop(String name, String branch, boolean prescriptionAlways) {
    }

    @Schema(name = "ShopProduct")
    public record Product(UUID itemId, String name, String pack, boolean available, boolean prescriptionNeeded) {
    }

    public record Wanted(UUID itemId, BigDecimal qty) {
    }

    public record NewOrder(UUID ref, String name, String phone, String address, String note, List<Wanted> lines) {
    }

    @Schema(name = "ShopTrackedLine")
    public record TrackedLine(UUID itemId, String name, BigDecimal qty) {
    }

    @Schema(name = "ShopTracked")
    public record Tracked(String number, String status, String reason, java.time.Instant receivedAt, List<TrackedLine> lines, boolean canCancel) {
    }

    private final OnlineStore store;
    private final IntakeService intake;
    private final ChannelService channels;
    private final ChannelProperties properties;
    private final BillingItems items;
    private final FileStore files;
    private final TenantFacade tenants;
    private final BranchDirectory branches;
    private final AuditRecorder audit;
    private final java.time.Clock clock;
    private final TransactionTemplate tx;

    ShopService(OnlineStore store, IntakeService intake, ChannelService channels, ChannelProperties properties, BillingItems items, FileStore files,
            TenantFacade tenants, BranchDirectory branches, AuditRecorder audit, java.time.Clock clock, PlatformTransactionManager transactions) {
        this.store = store;
        this.intake = intake;
        this.channels = channels;
        this.properties = properties;
        this.items = items;
        this.files = files;
        this.tenants = tenants;
        this.branches = branches;
        this.audit = audit;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactions);
    }

    public Shop shop(String shopKey) {
        return in(shopKey, c -> {
            UUID tenantId = TenantContext.requireTenantId();
            return new Shop(tenants.displayName(tenantId).orElse(""), branches.branches(tenantId).stream()
                    .filter(b -> b.id().equals(c.branchId())).map(BranchDirectory.BranchSummary::name).findFirst().orElse(""), c.rxAlways());
        });
    }

    /** No prices and no quantities: only whether the shop has it. */
    public List<Product> search(String shopKey, String text) {
        return in(shopKey, c -> {
            UUID tenantId = TenantContext.requireTenantId();
            var found = items.search(tenantId, text.strip(), 20).stream().filter(i -> !i.discontinued()).toList();
            var stock = channels.available(tenantId, c.branchId(), found.stream().map(BillingItems.Item::id).toList());
            return found.stream().map(i -> new Product(i.id(), i.name(), i.packLabel(),
                    stock.getOrDefault(i.id(), BigDecimal.ZERO).signum() > 0, scheduled(i))).toList();
        });
    }

    public Tracked order(String shopKey, NewOrder in, byte[] prescription) {
        return in(shopKey, c -> {
            UUID tenantId = TenantContext.requireTenantId();
            String ref = IntakeService.hash(in.ref().toString());
            var earlier = store.byRef(CHANNEL, ref);
            if (earlier.isPresent()) {
                return tracked(earlier.get());
            }
            var ids = in.lines().stream().map(Wanted::itemId).distinct().toList();
            var known = items.find(tenantId, ids).stream().filter(i -> !i.discontinued())
                    .collect(Collectors.toMap(BillingItems.Item::id, Function.identity()));
            if (known.size() != ids.size()) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "ONLINE_ITEM_UNKNOWN", "Pick the medicines from the list.").setProperty("field", "lines");
            }
            boolean needed = c.rxAlways() || known.values().stream().anyMatch(ShopService::scheduled);
            if (needed && (prescription == null || prescription.length == 0)) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "ONLINE_PRESCRIPTION_NEEDED", "Add a photo or PDF of your prescription.")
                        .setProperty("field", "prescription");
            }
            UUID fileId = prescription == null || prescription.length == 0 ? null
                    : files.put(OnlineOrderService.PURPOSE, "prescription", prescription,
                            java.util.Set.of(FileKind.JPEG, FileKind.PNG, FileKind.PDF), properties.maxPrescriptionBytes()).id();
            intake.take(new IntakeService.Incoming(CHANNEL, ref, new Details(in.name().strip(), in.phone().strip(), in.address(), in.note()),
                    in.lines().stream().map(l -> new IntakeService.IncomingLine(null, l.itemId(), known.get(l.itemId()).name(), l.qty())).toList(), fileId));
            return tracked(store.byRef(CHANNEL, ref).orElseThrow(OnlineOrderService::notFound));
        });
    }

    public Tracked track(String shopKey, UUID ref) {
        return in(shopKey, c -> tracked(find(ref)));
    }

    public Tracked cancel(String shopKey, UUID ref) {
        return in(shopKey, c -> {
            var order = find(ref);
            if (!"NEW".equals(order.status()) || !store.move(order.id(), order.version(), "CANCELLED", null, null, null, clock.instant())) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "ONLINE_STEP_INVALID", "The shop has already taken this order up. Please call them.");
            }
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ONLINE_ORDER, order.id(), "The customer cancelled an online order"));
            return tracked(find(ref));
        });
    }

    private OnlineStore.Order find(UUID ref) {
        return store.byRef(CHANNEL, IntakeService.hash(ref.toString())).orElseThrow(OnlineOrderService::notFound);
    }

    private Tracked tracked(OnlineStore.Order o) {
        return new Tracked(OnlineOrderService.shortNo(o.id()), o.status(), o.rejectReason(), o.receivedAt(),
                store.lines(o.id()).stream().map(l -> new TrackedLine(l.itemId(), l.text(), l.qty())).toList(), "NEW".equals(o.status()));
    }

    private static boolean scheduled(BillingItems.Item item) {
        return item.schedule() != null && !item.schedule().isBlank() && !"NONE".equalsIgnoreCase(item.schedule()) && !"OTC".equalsIgnoreCase(item.schedule());
    }

    /** Finds the business by its shop key, then runs the work in one transaction under that business. */
    private <T> T in(String shopKey, Function<Channel, T> work) {
        var ref = TenantContext.callAsSystem(() -> tx.execute(s -> store.byShopKey(shopKey)))
                .orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "ONLINE_SHOP_NOT_FOUND", "This order page is not available."));
        return TenantContext.callAs(ref.tenantId(), null, () -> tx.execute(s -> work.apply(store.channel(ref.code()).orElseThrow(OnlineOrderService::notFound))));
    }
}
