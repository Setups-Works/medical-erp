package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.inventory.repository.StockReservationStore;
import com.setupsworks.marunthagam.modules.inventory.repository.StockReservationStore.Filter;
import com.setupsworks.marunthagam.modules.inventory.repository.StockReservationStore.Row;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stock reservation (INV-17): what is claimed for confirmed orders, held bills and by hand, and what is left available
 * (on hand - reserved). Orders and held bills reserve through the inventory API; a person reserves by hand here. A claim never
 * moves stock. Rows are limited to the branches the person works at. Needs inventory.reservation.view; reserving by hand and
 * releasing a manual claim need inventory.reservation.manage. A manual claim is refused beyond what is available; claims
 * from orders and held bills are recorded regardless and show as over-reserved. Builder's rules, confidence C.
 */
@Service
public class StockReservationService {

    public static final String VIEW = "inventory.reservation.view";
    public static final String MANAGE = "inventory.reservation.manage";
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");
    private static final List<String> SOURCES = List.of("HELD_BILL", "SALES_ORDER", "MANUAL");
    private static final int TEXT_MAX = 200;

    @Schema(name = "StockReservationBranch")
    public record BranchOption(UUID id, String name) {
    }

    @Schema(name = "StockReservationOptions")
    public record Options(List<BranchOption> branches, List<String> sourceTypes, int manualMaxDays, int textMaxLength, boolean canManage) {
    }

    @Schema(name = "StockReservationRow")
    public record Line(UUID id, UUID branchId, String branchName, UUID itemId, String itemCode, String itemName, String qty, String sourceType, UUID sourceId, String reference, String status,
            LocalDate expiresOn, Instant reservedAt, Instant releasedAt, String releaseReason, String onHand, String reservedTotal, String available, boolean overReserved, long version) {
    }

    @Schema(name = "StockReservationPage")
    public record Page(List<Line> items, long activeCount, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "StockAvailabilityRow")
    public record Availability(UUID branchId, String branchName, UUID itemId, String itemCode, String itemName, String onHand, String reserved, String available, boolean overReserved, long claims) {
    }

    @Schema(name = "StockAvailabilityPage")
    public record AvailabilityPage(List<Availability> items, int page, int size, long totalItems, int totalPages) {
    }

    public record NewReservation(UUID branchId, UUID itemId, String qty, String reference, LocalDate expiresOn) {
    }

    private final StockReservationStore store;
    private final StockReservationProperties properties;
    private final CatalogFacade catalog;
    private final BranchDirectory branches;
    private final BranchAccess branchAccess;
    private final AuditRecorder audit;
    private final PermissionChecker permissions;
    private final Clock clock;

    StockReservationService(StockReservationStore store, StockReservationProperties properties, CatalogFacade catalog, BranchDirectory branches, BranchAccess branchAccess, AuditRecorder audit,
            PermissionChecker permissions, Clock clock) {
        this.store = store;
        this.properties = properties;
        this.catalog = catalog;
        this.branches = branches;
        this.branchAccess = branchAccess;
        this.audit = audit;
        this.permissions = permissions;
        this.clock = clock;
    }

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), BUSINESS_ZONE);
    }

    private Set<UUID> mine(UUID tenantId) {
        var all = branches.branches(tenantId).stream().map(BranchDirectory.BranchSummary::id).toList();
        return branchAccess.usable(tenantId, TenantContext.userId().orElse(null), all);
    }

    @Transactional(readOnly = true)
    public Options options() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Set<UUID> mine = mine(tenantId);
        List<BranchOption> list = branches.branches(tenantId).stream().filter(b -> mine.contains(b.id())).map(b -> new BranchOption(b.id(), b.name())).toList();
        return new Options(list, SOURCES, properties.manualMaxDays(), TEXT_MAX, permissions.has(MANAGE));
    }

    @Transactional(readOnly = true)
    public Page list(String status, String sourceType, UUID branchId, String q, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String st = status == null || status.isBlank() || status.equalsIgnoreCase("ALL") ? null : status.trim().toUpperCase(Locale.ROOT);
        if (st != null && !st.equals("ACTIVE") && !st.equals("RELEASED")) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_RESERVATION_STATUS_INVALID", "Status must be ACTIVE, RELEASED or ALL.");
        }
        String src = sourceType == null || sourceType.isBlank() ? null : sourceType.trim().toUpperCase(Locale.ROOT);
        if (src != null && !SOURCES.contains(src)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_RESERVATION_SOURCE_INVALID", "Source must be one of " + String.join(", ", SOURCES) + ".");
        }
        Filter f = new Filter(scope(tenantId, branchId), st, src, like(q));
        long total = store.count(tenantId, today(), f);
        long offset = (long) page * size;
        List<Line> rows = offset >= total ? List.of() : store.page(tenantId, today(), f, (int) offset, size).stream().map(this::line).toList();
        return new Page(rows, store.countActive(tenantId, today(), f.branches()), page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public AvailabilityPage availability(UUID branchId, String q, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        var scope = scope(tenantId, branchId);
        String like = like(q);
        long total = store.countAvailability(tenantId, today(), scope, like);
        long offset = (long) page * size;
        List<Availability> rows = offset >= total ? List.of() : store.availability(tenantId, today(), scope, like, (int) offset, size).stream().map(a -> {
            BigDecimal avail = a.onHand().subtract(a.reserved());
            return new Availability(a.branchId(), a.branchName(), a.itemId(), a.itemCode(), a.itemName(), qty(a.onHand()), qty(a.reserved()), qty(avail), avail.signum() < 0, a.claims());
        }).toList();
        return new AvailabilityPage(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    /** What one medicine has on hand, reserved and available at a branch (for the reserve form; also for a medicine with no claim). */
    @Transactional(readOnly = true)
    public Availability availabilityOf(UUID branchId, UUID itemId) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        usableBranch(tenantId, branchId);
        var item = catalog.findItem(itemId).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "INVENTORY_RESERVATION_ITEM_NOT_FOUND", "This medicine doesn't exist."));
        BigDecimal onHand = store.onHand(tenantId, branchId, itemId);
        BigDecimal reserved = store.reserved(tenantId, today(), branchId, itemId);
        BigDecimal avail = onHand.subtract(reserved);
        return new Availability(branchId, null, itemId, null, item.name(), qty(onHand), qty(reserved), qty(avail), avail.signum() < 0, 0);
    }

    @Transactional
    public Line reserve(NewReservation cmd, UUID idempotencyKey) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (idempotencyKey != null) {
            UUID earlier = store.findByKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return line(find(tenantId, earlier, false));
            }
        }
        BigDecimal qty = quantity(cmd.qty());
        String reference = text(cmd.reference(), "reference");
        UUID branch = usableBranch(tenantId, cmd.branchId());
        if (cmd.itemId() == null || catalog.findItem(cmd.itemId()).isEmpty()) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "INVENTORY_RESERVATION_ITEM_NOT_FOUND", "This medicine doesn't exist.").setProperty("field", "itemId");
        }
        LocalDate today = today();
        if (cmd.expiresOn() != null && (cmd.expiresOn().isBefore(today) || ChronoUnit.DAYS.between(today, cmd.expiresOn()) > properties.manualMaxDays())) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_RESERVATION_EXPIRY_INVALID",
                    "Pick a date from today up to " + properties.manualMaxDays() + " days ahead, or leave it empty.").setProperty("field", "expiresOn");
        }
        store.lock(tenantId, branch, cmd.itemId());
        BigDecimal available = store.onHand(tenantId, branch, cmd.itemId()).subtract(store.reserved(tenantId, today, branch, cmd.itemId()));
        if (qty.compareTo(available) > 0) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "INVENTORY_RESERVATION_EXCEEDS_AVAILABLE",
                    "Only " + qty(available.max(BigDecimal.ZERO)) + " is available to reserve.").setProperty("field", "qty");
        }
        UUID id = Uuids.v7();
        try {
            store.insert(id, tenantId, branch, cmd.itemId(), qty, "MANUAL", null, reference, cmd.expiresOn(), idempotencyKey, TenantContext.userId().orElse(null), clock.instant());
        } catch (DuplicateKeyException e) {
            UUID earlier = idempotencyKey == null ? null : store.findByKey(tenantId, idempotencyKey).orElse(null);
            if (earlier == null) {
                throw e;
            }
            return line(find(tenantId, earlier, false));
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.STOCK_RESERVATION, id, "Reserved " + qty(qty) + " by hand" + (reference == null ? "" : " for " + reference)));
        return line(find(tenantId, id, false));
    }

    @Transactional
    public Line release(UUID id, String reasonText, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Row r = find(tenantId, id, true);
        usableBranch(tenantId, r.branchId());
        if (!"ACTIVE".equals(r.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "INVENTORY_RESERVATION_NOT_ACTIVE", "This reservation is already released.");
        }
        if (!"MANUAL".equals(r.sourceType())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "INVENTORY_RESERVATION_NOT_MANUAL", "This is held for an order or a held bill. Cancel the order or discard the bill to release it.");
        }
        if (Versions.fromIfMatch(ifMatch) != r.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
        }
        String reason = reasonText == null ? "" : reasonText.trim().replaceAll("\\s+", " ");
        if (reason.length() < 3 || reason.length() > TEXT_MAX || reason.chars().anyMatch(Character::isISOControl)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_RESERVATION_REASON_INVALID", "Give a reason of 3 to " + TEXT_MAX + " characters.").setProperty("field", "reason");
        }
        store.release(tenantId, id, reason, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.CANCEL, AuditEntity.STOCK_RESERVATION, id, "Released a reservation of " + qty(r.qty()) + ": " + reason));
        return line(find(tenantId, id, false));
    }

    // ------------------------------------------------------------------ helpers

    private Set<UUID> scope(UUID tenantId, UUID branchId) {
        Set<UUID> mine = mine(tenantId);
        if (branchId != null && !mine.contains(branchId)) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "INVENTORY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
        return branchId != null ? Set.of(branchId) : mine;
    }

    private UUID usableBranch(UUID tenantId, UUID wanted) {
        Set<UUID> mine = mine(tenantId);
        if (wanted == null && mine.size() == 1) {
            return mine.iterator().next();
        }
        if (wanted == null || !mine.contains(wanted)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_RESERVATION_BRANCH_INVALID", "Choose one of the branches you work at.").setProperty("field", "branchId");
        }
        return wanted;
    }

    private Row find(UUID tenantId, UUID id, boolean forUpdate) {
        Row r = store.find(tenantId, today(), id, forUpdate).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "INVENTORY_RESERVATION_NOT_FOUND", "This reservation doesn't exist."));
        if (!mine(tenantId).contains(r.branchId())) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "INVENTORY_RESERVATION_NOT_FOUND", "This reservation doesn't exist.");
        }
        return r;
    }

    private static BigDecimal quantity(String text) {
        BigDecimal q;
        try {
            q = new BigDecimal(text == null ? "" : text.trim());
        } catch (NumberFormatException e) {
            q = null;
        }
        if (q == null || q.signum() <= 0 || q.scale() > 4 || q.compareTo(new BigDecimal("99999999")) > 0) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_RESERVATION_QTY_INVALID", "Enter a quantity above 0 with up to 4 decimals.").setProperty("field", "qty");
        }
        return q;
    }

    private static String text(String v, String field) {
        if (v == null || v.isBlank()) {
            return null;
        }
        String t = v.trim().replaceAll("\\s+", " ");
        if (t.length() > TEXT_MAX || t.chars().anyMatch(Character::isISOControl)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_RESERVATION_TEXT_INVALID", "Use up to " + TEXT_MAX + " characters, on one line.").setProperty("field", field);
        }
        return t;
    }

    private static String like(String q) {
        String search = q == null ? "" : q.trim().replaceAll("\\s+", " ");
        if (search.isEmpty()) {
            return null;
        }
        if (search.length() < 2) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
        }
        return "%" + search.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }

    private Line line(Row r) {
        BigDecimal avail = r.onHand().subtract(r.reserved());
        boolean active = "ACTIVE".equals(r.status()) && (r.expiresOn() == null || !r.expiresOn().isBefore(today()));
        String status = active ? "ACTIVE" : "RELEASED";
        return new Line(r.id(), r.branchId(), r.branchName(), r.itemId(), r.itemCode(), r.itemName(), qty(r.qty()), r.sourceType(), r.sourceId(), r.reference(), status, r.expiresOn(), r.createdAt(),
                r.releasedAt(), r.releaseReason() == null && !active && "ACTIVE".equals(r.status()) ? "Expired" : r.releaseReason(), qty(r.onHand()), qty(r.reserved()), qty(avail), avail.signum() < 0, r.version());
    }

    private static String qty(BigDecimal v) {
        return v.setScale(4, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }
}
