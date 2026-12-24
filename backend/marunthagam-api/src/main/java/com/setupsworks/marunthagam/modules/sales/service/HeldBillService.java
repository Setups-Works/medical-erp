package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditPeople;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade.ItemRef;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.inventory.api.BatchLookup;
import com.setupsworks.marunthagam.modules.inventory.api.StockReservations;
import com.setupsworks.marunthagam.modules.inventory.api.BatchLookup.BatchRef;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup.CustomerRef;
import com.setupsworks.marunthagam.modules.sales.domain.HeldBillRules;
import com.setupsworks.marunthagam.modules.sales.domain.HeldBillStatus;
import com.setupsworks.marunthagam.modules.sales.repository.HeldBillStore;
import com.setupsworks.marunthagam.modules.sales.repository.HeldBillStore.Header;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Suspended (held) bills (POS-09): a bill the counter sets aside so the next customer can be served. Reading needs
 * {@code sales.held.view}; holding and discarding need {@code sales.held.manage}. Tenant from the token only.
 *
 * <p>Rules this task set itself (Prakalya to confirm; the list is also in the module AGENTS.md):
 * <ul>
 * <li>A held bill reserves no stock (INV-17 is P5), works out no price or tax and takes no invoice number. Lines keep
 * what the POS sent (quantity, free quantity, MRP, rate, discount) as a snapshot, never recomputed; the medicine name
 * and batch number are snapshotted from the server's own records.</li>
 * <li>It is read-only: to change it, hold a new one. Discarding is soft (DISCARDED, kept on record). Any holder of
 * {@code sales.held.manage} may discard any held bill of the business, not only the one who held it (counters change
 * shifts). Nothing expires automatically. RESUMED is set by the POS screen later; nothing writes it today.</li>
 * <li>At most {@code meno.sales.held-max-lines} lines (100) on one bill and {@code meno.sales.held-max-open} (50) open
 * held bills per branch. A medicine may be on more than one line (two batches).</li>
 * <li>The bill belongs to a branch the person works at (the request may leave it out when they work at one). The
 * medicine must be active (a discontinued one is allowed here: the POS refuses it when the bill is resumed). A batch
 * must belong to the line's medicine and to the bill's branch. A customer must be an active customer or retailer; a
 * walk-in has no customer and may carry a typed name.</li>
 * <li>Idempotency-Key: the same key from the same person returns the bill the first call made (200), as long as it is
 * for the same branch; another branch with a used key is COMMON_IDEMPOTENCY_MISMATCH (422).</li>
 * <li>The list shows the bills of every branch of the business unless filtered; its summary counts follow the branch and
 * "mine" filters but not the status or search.</li>
 * </ul>
 */
@Service
public class HeldBillService {

    public static final String VIEW = "sales.held.view";
    public static final String MANAGE = "sales.held.manage";

    private final StockReservations reservations;
    private final HeldBillStore store;
    private final CatalogFacade catalog;
    private final BatchLookup batches;
    private final CustomerLookup customers;
    private final BranchDirectory branches;
    private final BranchAccess branchAccess;
    private final AuditPeople people;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final HeldBillProperties properties;
    private final Clock clock;

    HeldBillService(StockReservations reservations, HeldBillStore store, CatalogFacade catalog, BatchLookup batches, CustomerLookup customers,
            BranchDirectory branches, BranchAccess branchAccess, AuditPeople people, PermissionChecker permissions,
            AuditRecorder audit, HeldBillProperties properties, Clock clock) {
        this.reservations = reservations;
        this.store = store;
        this.catalog = catalog;
        this.batches = batches;
        this.customers = customers;
        this.branches = branches;
        this.branchAccess = branchAccess;
        this.people = people;
        this.permissions = permissions;
        this.audit = audit;
        this.properties = properties;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ what the screens receive (numbers as text)

    public record HeldBillSummary(UUID id, UUID branchId, String branchName, String label, String customerName,
            UUID partyId, UUID heldById, String heldByName, Instant heldAt, int lineCount, String qtyTotal,
            String status, String notes, long version) {
    }

    /** What the screen may offer on a bill and why not. A held bill is resumed at the counter (POS billing, Recall). */
    public record HeldBillAction(String key, boolean available, String reason) {
    }

    public record HeldBillSummaryCounts(long openCount, long discardedCount) {
    }

    public record HeldBillLimits(int maxLines, int maxOpenPerBranch) {
    }

    /** API_GUIDELINES.md page envelope plus the strip, the actions and the limits the page needs. */
    public record HeldBillPage(List<HeldBillSummary> items, int page, int size, long totalItems, int totalPages,
            HeldBillSummaryCounts summary, List<HeldBillAction> actions, HeldBillLimits limits) {
    }

    public record HeldBillLine(int lineNo, UUID itemId, String itemName, UUID batchId, String batchNo, String qty,
            String freeQty, String mrp, String rate, String discountPct) {
    }

    public record HeldBillDetail(UUID id, UUID branchId, String branchName, String label, UUID partyId,
            String customerName, String notes, String status, Instant heldAt, UUID heldById, String heldByName,
            Instant discardedAt, UUID discardedById, String discardedByName, int lineCount, String qtyTotal,
            long version, List<HeldBillLine> lines, List<HeldBillAction> actions) {
    }

    /** {@code replayed}: an earlier hold with the same Idempotency-Key was returned. */
    public record Created(HeldBillDetail bill, boolean replayed) {
    }

    public record NewLine(UUID itemId, UUID batchId, String qty, String freeQty, String mrp, String rate,
            String discountPct) {
    }

    public record NewHeldBill(UUID branchId, String label, UUID partyId, String customerName, String notes,
            List<NewLine> lines) {
    }

    public record Filters(String status, UUID branchId, String q, boolean mine) {
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public HeldBillPage list(Filters f, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        UUID me = TenantContext.userId().orElse(null);
        String search = f.q() == null ? null : f.q().trim().replaceAll("\\s+", " ");
        if (search != null && search.isEmpty()) {
            search = null;
        }
        if (search != null && search.length() < HeldBillRules.SEARCH_MIN) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_HELD_SEARCH_TOO_SHORT",
                    "Type at least " + HeldBillRules.SEARCH_MIN + " letters to search.").setProperty("field", "q");
        }
        String status = statusFilter(f.status());
        UUID holder = f.mine() ? me : null;
        HeldBillStore.Filter filter = new HeldBillStore.Filter(status, f.branchId(), holder,
                search == null ? null : HeldBillStore.likePattern(search));
        long total = store.count(tenantId, filter);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        Map<UUID, String> names = people.names(tenantId);
        List<HeldBillSummary> rows = offset >= total ? List.of()
                : store.page(tenantId, filter, (int) offset, size).stream().map(h -> summary(h, names)).toList();
        HeldBillStore.Counts counts = store.counts(tenantId, f.branchId(), holder);
        return new HeldBillPage(rows, page, size, total, (int) ((total + size - 1) / size),
                new HeldBillSummaryCounts(counts.open(), counts.discarded()), actions(true),
                new HeldBillLimits(properties.heldMaxLines(), properties.heldMaxOpen()));
    }

    @Transactional(readOnly = true)
    public HeldBillDetail get(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return detail(tenantId, find(tenantId, id, false));
    }

    // ------------------------------------------------------------------ writes

    @Transactional
    public Created hold(NewHeldBill cmd, UUID idempotencyKey) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElseThrow(() -> new MarunthagamException(HttpStatus.UNAUTHORIZED,
                "COMMON_UNAUTHENTICATED", "Sign in again to continue."));
        if (idempotencyKey != null) {
            Header earlier = store.findByIdempotencyKey(tenantId, userId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return replay(tenantId, earlier, cmd);
            }
        }
        String label = HeldBillRules.text(cmd.label(), HeldBillRules.LABEL_MAX, "SALES_HELD_LABEL_INVALID", "label",
                "label");
        String notes = HeldBillRules.text(cmd.notes(), HeldBillRules.NOTES_MAX, "SALES_HELD_NOTES_INVALID", "notes",
                "notes");
        String typedName = HeldBillRules.text(cmd.customerName(), HeldBillRules.CUSTOMER_NAME_MAX,
                "SALES_HELD_CUSTOMER_NAME_INVALID", "customerName", "customer name");
        List<ParsedLine> parsed = parseLines(cmd.lines());
        UUID branchId = branch(tenantId, userId, cmd.branchId());
        String customerName = typedName;
        if (cmd.partyId() != null) {
            CustomerRef customer = customers.find(tenantId, cmd.partyId()).orElseThrow(() -> new MarunthagamException(
                    HttpStatus.NOT_FOUND, "SALES_HELD_PARTY_NOT_FOUND", "This customer doesn't exist.")
                    .setProperty("field", "partyId"));
            if (!customer.active()) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_HELD_PARTY_INACTIVE",
                        customer.name() + " is not active, so a bill can't be held for them.")
                        .setProperty("field", "partyId");
            }
            customerName = customer.name(); // the snapshot is the master's name, not what the screen typed
        }
        List<HeldBillStore.NewLine> lines = resolveLines(tenantId, branchId, parsed);
        // One hold at a time per branch: the limit check and the insert must not interleave with another hold.
        store.lockBranchForHold(tenantId, branchId);
        if (store.countOpen(tenantId, branchId) >= properties.heldMaxOpen()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_HELD_LIMIT_REACHED",
                    "This branch already has " + properties.heldMaxOpen()
                            + " suspended bills. Finish or discard one before holding another.");
        }
        UUID id;
        try {
            id = store.insert(new HeldBillStore.NewBill(tenantId, branchId, userId, label, cmd.partyId(), customerName,
                    notes, idempotencyKey, clock.instant()), lines);
        } catch (DuplicateKeyException e) {
            // The same key arrived twice at the same moment: the unique index let one through, return that one.
            Header earlier = idempotencyKey == null ? null
                    : store.findByIdempotencyKey(tenantId, userId, idempotencyKey).orElse(null);
            if (earlier == null) {
                throw e;
            }
            return replay(tenantId, earlier, cmd);
        }
        HeldBillDetail bill = detail(tenantId, find(tenantId, id, false));
        // INV-17: the medicines on the bill are claimed (free quantity included) until it is discarded or resumed.
        reservations.reserve(tenantId, branchId, StockReservations.HELD_BILL, id, label, bill.lines().stream()
                .map(l -> new StockReservations.Claim(l.itemId(), new BigDecimal(l.qty()).add(l.freeQty() == null ? BigDecimal.ZERO : new BigDecimal(l.freeQty())))).toList(), userId);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.HELD_BILL, id,
                "Held a bill" + (label == null ? "" : " (" + label + ")") + " with " + bill.lineCount() + " lines")
                .after(snapshot(bill)));
        return new Created(bill, false);
    }

    /** HELD to DISCARDED. {@code ifMatch} is the version the screen last read. */
    @Transactional
    public HeldBillDetail discard(UUID id, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        Header bill = find(tenantId, id, true);
        if (!status(bill.status()).canDiscard()) {
            // Said before the version check: a bill someone else just discarded is "no longer held", not "changed".
            throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_HELD_NOT_HELD",
                    "Only a suspended bill can be discarded. This one is " + bill.status().toLowerCase(Locale.ROOT)
                            + ".");
        }
        if (Versions.fromIfMatch(ifMatch) != bill.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        store.markDiscarded(tenantId, id, userId, clock.instant());
        reservations.release(tenantId, StockReservations.HELD_BILL, id, "Held bill discarded", userId);
        HeldBillDetail after = detail(tenantId, find(tenantId, id, false));
        Map<String, Object> before = new LinkedHashMap<>();
        before.put("status", bill.status());
        Map<String, Object> next = new LinkedHashMap<>();
        next.put("status", after.status());
        next.put("discardedAt", String.valueOf(after.discardedAt()));
        audit.record(AuditEvent.of(AuditAction.DISCARD, AuditEntity.HELD_BILL, id,
                "Discarded a held bill" + (bill.label() == null ? "" : " (" + bill.label() + ")")).before(before)
                .after(next));
        return after;
    }

    // ------------------------------------------------------------------ helpers

    private Created replay(UUID tenantId, Header earlier, NewHeldBill cmd) {
        if (cmd.branchId() != null && !earlier.branchId().equals(cmd.branchId())) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMMON_IDEMPOTENCY_MISMATCH",
                    "This request was already used for a different suspended bill.");
        }
        return new Created(detail(tenantId, earlier), true);
    }

    /** A line after the number checks (no database needed). */
    private record ParsedLine(UUID itemId, UUID batchId, BigDecimal qty, BigDecimal freeQty, BigDecimal mrp,
            BigDecimal rate, BigDecimal discountPct) {
    }

    private List<ParsedLine> parseLines(List<NewLine> lines) {
        if (lines == null || lines.isEmpty()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_HELD_LINES_REQUIRED",
                    "Add at least one medicine to the bill.").setProperty("field", "lines");
        }
        if (lines.size() > properties.heldMaxLines()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_HELD_TOO_MANY_LINES",
                    "A suspended bill can have at most " + properties.heldMaxLines()
                            + " medicines. Bill part of it first.").setProperty("field", "lines");
        }
        List<ParsedLine> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            NewLine l = lines.get(i);
            String at = "lines[" + i + "].";
            if (l.itemId() == null) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_HELD_ITEM_REQUIRED", "Choose a medicine.")
                        .setProperty("field", at + "itemId");
            }
            out.add(new ParsedLine(l.itemId(), l.batchId(), HeldBillRules.qty(l.qty(), at + "qty"),
                    HeldBillRules.freeQty(l.freeQty(), at + "freeQty"), HeldBillRules.money(l.mrp(), at + "mrp"),
                    HeldBillRules.money(l.rate(), at + "rate"),
                    HeldBillRules.percent(l.discountPct(), at + "discountPct")));
        }
        return out;
    }

    /** Medicines and batches must exist in this business; the names saved are the server's own. */
    private List<HeldBillStore.NewLine> resolveLines(UUID tenantId, UUID branchId, List<ParsedLine> parsed) {
        Set<UUID> batchIds = parsed.stream().map(ParsedLine::batchId).filter(b -> b != null)
                .collect(Collectors.toSet());
        Map<UUID, BatchRef> found = batches.find(tenantId, batchIds).stream()
                .collect(Collectors.toMap(BatchRef::id, Function.identity()));
        Map<UUID, ItemRef> items = new LinkedHashMap<>();
        List<HeldBillStore.NewLine> out = new ArrayList<>();
        for (int i = 0; i < parsed.size(); i++) {
            ParsedLine l = parsed.get(i);
            String itemField = "lines[" + i + "].itemId";
            ItemRef item = items.get(l.itemId());
            if (item == null) {
                item = catalog.findItem(l.itemId()).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                        "SALES_HELD_ITEM_NOT_FOUND", "This medicine doesn't exist.").setProperty("field", itemField));
                items.put(l.itemId(), item);
            }
            if (!item.active()) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_HELD_ITEM_INACTIVE",
                        item.name() + " is not active, so it can't be held on a bill.").setProperty("field", itemField);
            }
            String batchNo = null;
            if (l.batchId() != null) {
                String batchField = "lines[" + i + "].batchId";
                BatchRef batch = found.get(l.batchId());
                if (batch == null) {
                    throw new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_HELD_BATCH_NOT_FOUND",
                            "This batch doesn't exist.").setProperty("field", batchField);
                }
                if (!batch.itemId().equals(l.itemId()) || !batch.branchId().equals(branchId)) {
                    throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_HELD_BATCH_MISMATCH",
                            "This batch is not of " + item.name() + " at this branch.").setProperty("field", batchField);
                }
                batchNo = batch.batchNo();
            }
            out.add(new HeldBillStore.NewLine(l.itemId(), item.name(), l.batchId(), batchNo, l.qty(), l.freeQty(),
                    l.mrp(), l.rate(), l.discountPct()));
        }
        return out;
    }

    /** The branch asked for when it is the business's and the person works there, else their only branch. */
    private UUID branch(UUID tenantId, UUID userId, UUID wanted) {
        List<BranchSummary> all = branches.branches(tenantId);
        if (wanted != null && all.stream().noneMatch(b -> b.id().equals(wanted))) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_HELD_BRANCH_NOT_FOUND", "This branch doesn't exist.")
                    .setProperty("field", "branchId");
        }
        Set<UUID> usableIds = branchAccess.usable(tenantId, userId, all.stream().map(BranchSummary::id).toList());
        List<BranchSummary> usable = all.stream().filter(b -> usableIds.contains(b.id())).toList();
        if (wanted != null) {
            return usable.stream().map(BranchSummary::id).filter(wanted::equals).findFirst().orElseThrow(
                    () -> new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_HELD_BRANCH_INVALID",
                            "Choose one of the branches you work at.").setProperty("field", "branchId"));
        }
        if (usable.size() == 1) {
            return usable.get(0).id();
        }
        if (usable.isEmpty()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_HELD_NO_BRANCH",
                    "You are not assigned to a branch yet. Ask the owner to add you to one.");
        }
        throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_HELD_BRANCH_REQUIRED",
                "Choose the branch this bill is held at.").setProperty("field", "branchId");
    }

    private Header find(UUID tenantId, UUID id, boolean forUpdate) {
        return store.find(tenantId, id, forUpdate).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "SALES_HELD_NOT_FOUND", "This suspended bill doesn't exist."));
    }

    private static HeldBillStatus status(String text) {
        return HeldBillStatus.valueOf(text);
    }

    /** HELD, DISCARDED or ALL (the default, also for a blank value is HELD); ALL = no filter. */
    private static String statusFilter(String text) {
        if (text == null || text.isBlank()) {
            return HeldBillStatus.HELD.name();
        }
        String s = text.trim().toUpperCase(Locale.ROOT);
        if (s.equals("ALL")) {
            return null;
        }
        if (s.equals(HeldBillStatus.HELD.name()) || s.equals(HeldBillStatus.DISCARDED.name())) {
            return s;
        }
        throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_HELD_STATUS_INVALID",
                "Status must be HELD, DISCARDED or ALL.").setProperty("field", "status");
    }

    private static List<HeldBillAction> actions(boolean held) {
        return List.of(new HeldBillAction("RESUME", held, held ? null : "Only a bill that is still on hold can be recalled at the counter."));
    }

    private static String name(Map<UUID, String> names, UUID id) {
        return id == null ? null : names.getOrDefault(id, "Former team member");
    }

    private static HeldBillSummary summary(Header h, Map<UUID, String> names) {
        return new HeldBillSummary(h.id(), h.branchId(), h.branchName(), h.label(), h.customerName(), h.partyId(),
                h.heldBy(), name(names, h.heldBy()), h.heldAt(), h.lineCount(), HeldBillRules.plain(h.qtyTotal()),
                h.status(), h.notes(), h.version());
    }

    private HeldBillDetail detail(UUID tenantId, Header h) {
        Map<UUID, String> names = people.names(tenantId);
        List<HeldBillLine> lines = store.lines(tenantId, h.id()).stream()
                .map(l -> new HeldBillLine(l.lineNo(), l.itemId(), l.itemName(), l.batchId(), l.batchNo(),
                        HeldBillRules.plain(l.qty()), HeldBillRules.plain(l.freeQty()), HeldBillRules.plain(l.mrp()),
                        HeldBillRules.plain(l.rate()), HeldBillRules.plain(l.discountPct())))
                .toList();
        return new HeldBillDetail(h.id(), h.branchId(), h.branchName(), h.label(), h.partyId(), h.customerName(),
                h.notes(), h.status(), h.heldAt(), h.heldBy(), name(names, h.heldBy()), h.discardedAt(),
                h.discardedBy(), name(names, h.discardedBy()), h.lineCount(), HeldBillRules.plain(h.qtyTotal()),
                h.version(), lines, actions(HeldBillStatus.HELD.name().equals(h.status())));
    }

    /** What the audit trail keeps of a new bill: the header and the lines as saved (no customer name: personal data). */
    private static Map<String, Object> snapshot(HeldBillDetail b) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("branchId", b.branchId().toString());
        if (b.label() != null) {
            m.put("label", b.label());
        }
        if (b.partyId() != null) {
            m.put("partyId", b.partyId().toString());
        }
        m.put("status", b.status());
        m.put("lines", b.lines().stream().map(l -> {
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("item", l.itemName());
            if (l.batchNo() != null) {
                line.put("batch", l.batchNo());
            }
            line.put("qty", l.qty());
            return line;
        }).toList());
        return m;
    }
}
