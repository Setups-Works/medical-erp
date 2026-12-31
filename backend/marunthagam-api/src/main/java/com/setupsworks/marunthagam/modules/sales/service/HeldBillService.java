package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditPeople;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade.ItemRef;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.inventory.api.BatchLookup;
import com.setupsworks.marunthagam.modules.inventory.api.BatchLookup.BatchRef;
import com.setupsworks.marunthagam.modules.inventory.api.StockReservations;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup.CustomerRef;
import com.setupsworks.marunthagam.modules.sales.domain.HeldBill;
import com.setupsworks.marunthagam.modules.sales.domain.HeldBillRules;
import com.setupsworks.marunthagam.modules.sales.domain.HeldBillStatus;
import com.setupsworks.marunthagam.modules.sales.domain.SaleBranch;
import com.setupsworks.marunthagam.modules.sales.dto.request.HeldBillFilter;
import com.setupsworks.marunthagam.modules.sales.dto.request.HeldBillHoldRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.HeldBillLineRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.HeldBillActionResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.HeldBillCountsResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.HeldBillDetailResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.HeldBillLimitsResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.HeldBillPageResponse;
import com.setupsworks.marunthagam.modules.sales.mapper.HeldBillMapper;
import com.setupsworks.marunthagam.modules.sales.repository.HeldBillRepository;
import com.setupsworks.marunthagam.modules.sales.repository.SaleReferences;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Page;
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
    private static final UUID NO_ID = new UUID(0, 0);

    private final HeldBillRepository bills;
    private final HeldBillMapper mapper;
    private final SaleReferences references;
    private final CatalogFacade catalog;
    private final BatchLookup batches;
    private final CustomerLookup customers;
    private final BranchDirectory branches;
    private final BranchAccess branchAccess;
    private final AuditPeople people;
    private final AuditRecorder audit;
    private final HeldBillProperties properties;
    private final Clock clock;

    HeldBillService(StockReservations reservations, HeldBillRepository bills, HeldBillMapper mapper, SaleReferences references, CatalogFacade catalog, BatchLookup batches, CustomerLookup customers,
            BranchDirectory branches, BranchAccess branchAccess, AuditPeople people, AuditRecorder audit, HeldBillProperties properties, Clock clock) {
        this.reservations = reservations;
        this.bills = bills;
        this.mapper = mapper;
        this.references = references;
        this.catalog = catalog;
        this.batches = batches;
        this.customers = customers;
        this.branches = branches;
        this.branchAccess = branchAccess;
        this.people = people;
        this.audit = audit;
        this.properties = properties;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ what the screens receive (numbers as text)

    /** {@code replayed}: an earlier hold with the same Idempotency-Key was returned. */
    public record Created(HeldBillDetailResponse bill, boolean replayed) {
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public HeldBillPageResponse list(HeldBillFilter f, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID me = TenantContext.userId().orElse(null);
        String search = f.q() == null ? null : f.q().trim().replaceAll("\\s+", " ");
        if (search != null && search.isEmpty()) {
            search = null;
        }
        if (search != null && search.length() < HeldBillRules.SEARCH_MIN) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_HELD_SEARCH_TOO_SHORT",
                    "Type at least " + HeldBillRules.SEARCH_MIN + " letters to search.").setProperty("field", "q");
        }
        List<HeldBillStatus> states = states(f.status());
        UUID holder = f.mine() ? me : null;
        HeldBillRepository.Filter filter = new HeldBillRepository.Filter(states, f.branchId() == null, orNone(f.branchId()), holder == null, orNone(holder),
                search == null ? "%" : SearchText.contains(search));
        Page<HeldBill> found = bills.search(tenantId, filter, Paging.at(page, size));
        Map<UUID, String> names = people.names(tenantId);
        HeldBillRepository.Counts counts = bills.countStates(tenantId, filter);
        return new HeldBillPageResponse(found.map(b -> mapper.toSummary(b, name(names, b.getHeldBy()))).getContent(), page, size,
                found.getTotalElements(), found.getTotalPages(), new HeldBillCountsResponse(counts.getOpen(), counts.getDiscarded()),
                actions(true), new HeldBillLimitsResponse(properties.heldMaxLines(), properties.heldMaxOpen()));
    }

    private static UUID orNone(UUID id) {
        return id == null ? NO_ID : id;
    }

    @Transactional(readOnly = true)
    public HeldBillDetailResponse get(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        return detail(found(bills.findByTenantIdAndId(tenantId, id)));
    }

    // ------------------------------------------------------------------ writes

    @Transactional
    public Created hold(HeldBillHoldRequest cmd, UUID idempotencyKey) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElseThrow();
        if (idempotencyKey != null) {
            // The same key twice at the same moment: the second waits here, then finds the first one's bill.
            bills.lockKey("held-bill-key:" + tenantId + ":" + idempotencyKey);
            HeldBill earlier = bills.findByTenantIdAndHeldByAndIdempotencyKey(tenantId, userId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return replay(earlier, cmd);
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
                    ErrorKind.NOT_FOUND, "SALES_HELD_PARTY_NOT_FOUND", "This customer doesn't exist.")
                    .setProperty("field", "partyId"));
            if (!customer.active()) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_HELD_PARTY_INACTIVE",
                        customer.name() + " is not active, so a bill can't be held for them.")
                        .setProperty("field", "partyId");
            }
            customerName = customer.name(); // the snapshot is the master's name, not what the screen typed
        }
        List<HeldBill.Line> lines = resolveLines(tenantId, branchId, parsed);
        // One hold at a time per branch: the limit check and the insert must not interleave with another hold.
        bills.lockKey("held-bill:" + tenantId + ":" + branchId);
        if (bills.countByTenantIdAndBranch_IdAndStatus(tenantId, branchId, HeldBillStatus.HELD) >= properties.heldMaxOpen()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "SALES_HELD_LIMIT_REACHED",
                    "This branch already has " + properties.heldMaxOpen()
                            + " suspended bills. Finish or discard one before holding another.");
        }
        HeldBill held = new HeldBill(tenantId, references.of(SaleBranch.class, branchId), new HeldBill.Note(label, cmd.partyId(), customerName, notes),
                lines, idempotencyKey, userId, clock.instant());
        bills.saveAndFlush(held);
        UUID id = held.getId();
        HeldBillDetailResponse bill = detail(held);
        // INV-17: the medicines on the bill are claimed (free quantity included) until it is discarded or resumed.
        reservations.reserve(tenantId, branchId, StockReservations.HELD_BILL, id, label, bill.lines().stream()
                .map(l -> new StockReservations.Claim(l.itemId(), new BigDecimal(l.qty()).add(l.freeQty() == null ? BigDecimal.ZERO : new BigDecimal(l.freeQty())))).toList(), userId);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.HELD_BILL, id,
                "Held a bill" + (label == null ? "" : " (" + label + ")") + " with " + bill.lineCount() + " lines")
                .after(snapshot(bill)));
        return new Created(bill, false);
    }

    /** HELD to DISCARDED. {@code version} is the one the screen last read. */
    @Transactional
    public HeldBillDetailResponse discard(UUID id, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        HeldBill bill = found(bills.findForUpdate(tenantId, id));
        if (!bill.getStatus().canDiscard()) {
            // Said before the version check: a bill someone else just discarded is "no longer held", not "changed".
            throw new MarunthagamException(ErrorKind.CONFLICT, "SALES_HELD_NOT_HELD",
                    "Only a suspended bill can be discarded. This one is " + bill.getStatus().name().toLowerCase(Locale.ROOT)
                            + ".");
        }
        if (version != bill.getVersion()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        bill.discard(userId, clock.instant());
        bills.flush();
        reservations.release(tenantId, StockReservations.HELD_BILL, id, "Held bill discarded", userId);
        HeldBillDetailResponse after = detail(bill);
        Map<String, Object> before = new LinkedHashMap<>();
        before.put("status", HeldBillStatus.HELD.name());
        Map<String, Object> next = new LinkedHashMap<>();
        next.put("status", after.status());
        next.put("discardedAt", String.valueOf(after.discardedAt()));
        audit.record(AuditEvent.of(AuditAction.DISCARD, AuditEntity.HELD_BILL, id,
                "Discarded a held bill" + (bill.getLabel() == null ? "" : " (" + bill.getLabel() + ")")).before(before)
                .after(next));
        return after;
    }

    // ------------------------------------------------------------------ helpers

    private Created replay(HeldBill earlier, HeldBillHoldRequest cmd) {
        if (cmd.branchId() != null && !earlier.getBranchId().equals(cmd.branchId())) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "COMMON_IDEMPOTENCY_MISMATCH",
                    "This request was already used for a different suspended bill.");
        }
        return new Created(detail(earlier), true);
    }

    /** A line after the number checks (no database needed). */
    private record ParsedLine(UUID itemId, UUID batchId, BigDecimal qty, BigDecimal freeQty, BigDecimal mrp,
            BigDecimal rate, BigDecimal discountPct) {
    }

    private List<ParsedLine> parseLines(List<HeldBillLineRequest> lines) {
        if (lines == null || lines.isEmpty()) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_HELD_LINES_REQUIRED",
                    "Add at least one medicine to the bill.").setProperty("field", "lines");
        }
        if (lines.size() > properties.heldMaxLines()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_HELD_TOO_MANY_LINES",
                    "A suspended bill can have at most " + properties.heldMaxLines()
                            + " medicines. Bill part of it first.").setProperty("field", "lines");
        }
        List<ParsedLine> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            HeldBillLineRequest l = lines.get(i);
            String at = "lines[" + i + "].";
            if (l.itemId() == null) {
                throw new MarunthagamException(ErrorKind.INVALID, "SALES_HELD_ITEM_REQUIRED", "Choose a medicine.")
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
    private List<HeldBill.Line> resolveLines(UUID tenantId, UUID branchId, List<ParsedLine> parsed) {
        Set<UUID> batchIds = parsed.stream().map(ParsedLine::batchId).filter(b -> b != null)
                .collect(Collectors.toSet());
        Map<UUID, BatchRef> found = batches.find(tenantId, batchIds).stream()
                .collect(Collectors.toMap(BatchRef::id, Function.identity()));
        Map<UUID, ItemRef> items = new LinkedHashMap<>();
        List<HeldBill.Line> out = new ArrayList<>();
        for (int i = 0; i < parsed.size(); i++) {
            ParsedLine l = parsed.get(i);
            String itemField = "lines[" + i + "].itemId";
            ItemRef item = items.get(l.itemId());
            if (item == null) {
                item = catalog.findItem(l.itemId()).orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND,
                        "SALES_HELD_ITEM_NOT_FOUND", "This medicine doesn't exist.").setProperty("field", itemField));
                items.put(l.itemId(), item);
            }
            if (!item.active()) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_HELD_ITEM_INACTIVE",
                        item.name() + " is not active, so it can't be held on a bill.").setProperty("field", itemField);
            }
            String batchNo = null;
            if (l.batchId() != null) {
                String batchField = "lines[" + i + "].batchId";
                BatchRef batch = found.get(l.batchId());
                if (batch == null) {
                    throw new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_HELD_BATCH_NOT_FOUND",
                            "This batch doesn't exist.").setProperty("field", batchField);
                }
                if (!batch.itemId().equals(l.itemId()) || !batch.branchId().equals(branchId)) {
                    throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_HELD_BATCH_MISMATCH",
                            "This batch is not of " + item.name() + " at this branch.").setProperty("field", batchField);
                }
                batchNo = batch.batchNo();
            }
            out.add(new HeldBill.Line(l.itemId(), item.name(), l.batchId(), batchNo, l.qty(), l.freeQty(),
                    l.mrp(), l.rate(), l.discountPct()));
        }
        return out;
    }

    /** The branch asked for when it is the business's and the person works there, else their only branch. */
    private UUID branch(UUID tenantId, UUID userId, UUID wanted) {
        List<BranchSummary> all = branches.branches(tenantId);
        if (wanted != null && all.stream().noneMatch(b -> b.id().equals(wanted))) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_HELD_BRANCH_NOT_FOUND", "This branch doesn't exist.")
                    .setProperty("field", "branchId");
        }
        Set<UUID> usableIds = branchAccess.usable(tenantId, userId, all.stream().map(BranchSummary::id).toList());
        List<BranchSummary> usable = all.stream().filter(b -> usableIds.contains(b.id())).toList();
        if (wanted != null) {
            return usable.stream().map(BranchSummary::id).filter(wanted::equals).findFirst().orElseThrow(
                    () -> new MarunthagamException(ErrorKind.INVALID, "SALES_HELD_BRANCH_INVALID",
                            "Choose one of the branches you work at.").setProperty("field", "branchId"));
        }
        if (usable.size() == 1) {
            return usable.get(0).id();
        }
        if (usable.isEmpty()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_HELD_NO_BRANCH",
                    "You are not assigned to a branch yet. Ask the owner to add you to one.");
        }
        throw new MarunthagamException(ErrorKind.INVALID, "SALES_HELD_BRANCH_REQUIRED",
                "Choose the branch this bill is held at.").setProperty("field", "branchId");
    }

    private static HeldBill found(Optional<HeldBill> bill) {
        return bill.orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_HELD_NOT_FOUND", "This suspended bill doesn't exist."));
    }

    /** HELD, DISCARDED or ALL (the default, also for a blank value is HELD); ALL = every one. */
    private static List<HeldBillStatus> states(String text) {
        if (text == null || text.isBlank()) {
            return List.of(HeldBillStatus.HELD);
        }
        String s = text.trim().toUpperCase(Locale.ROOT);
        if (s.equals("ALL")) {
            return List.of(HeldBillStatus.values());
        }
        if (s.equals(HeldBillStatus.HELD.name()) || s.equals(HeldBillStatus.DISCARDED.name())) {
            return List.of(HeldBillStatus.valueOf(s));
        }
        throw new MarunthagamException(ErrorKind.INVALID, "SALES_HELD_STATUS_INVALID",
                "Status must be HELD, DISCARDED or ALL.").setProperty("field", "status");
    }

    private static List<HeldBillActionResponse> actions(boolean held) {
        return List.of(new HeldBillActionResponse("RESUME", held, held ? null : "Only a bill that is still on hold can be recalled at the counter."));
    }

    private static String name(Map<UUID, String> names, UUID id) {
        return id == null ? null : names.getOrDefault(id, "Former team member");
    }

    private HeldBillDetailResponse detail(HeldBill b) {
        Map<UUID, String> names = people.names(b.getTenantId());
        return mapper.toDetail(b, name(names, b.getHeldBy()), name(names, b.getDiscardedBy()), actions(b.getStatus() == HeldBillStatus.HELD));
    }

    /** What the audit trail keeps of a new bill: the header and the lines as saved (no customer name: personal data). */
    private static Map<String, Object> snapshot(HeldBillDetailResponse b) {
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
