package com.setupsworks.marunthagam.modules.purchase.service;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.files.api.Attachments;
import com.setupsworks.marunthagam.modules.files.api.FileKind;
import com.setupsworks.marunthagam.modules.files.api.StoredFileContent;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.purchase.domain.BillTable;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseInboxStore;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseInboxStore.Bill;
import com.setupsworks.marunthagam.modules.purchase.repository.SupplierImportStore;
import com.setupsworks.marunthagam.modules.purchase.service.PurchaseEntryService.PurchaseEntry;
import com.setupsworks.marunthagam.modules.purchase.service.PurchaseEntryService.PurchaseLineInput;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Supplier bills received by email (/purchase/inbox, PUR-21). A bill becomes a draft purchase invoice only when the
 * supplier, the column mapping, the invoice number and date and every line are known: a draft that silently left lines
 * out would be worse than none. Otherwise it waits with the reasons for a person. A draft moves no stock or money.
 */
@Service
public class PurchaseInboxService {

    public static final String MANAGE = "purchase.inbox.manage";
    static final String OWNER_TYPE = "PURCHASE_INBOX_BILL";

    private static final List<String> STATUSES = List.of("NEEDS_REVIEW", "DRAFTED", "DISMISSED");
    private static final TypeReference<List<String>> TEXTS = new TypeReference<>() { };
    private static final TypeReference<List<InboxRateChange>> CHANGES = new TypeReference<>() { };
    private static final TypeReference<LinkedHashMap<String, String>> COLUMNS = new TypeReference<>() { };
    private static final SecureRandom RANDOM = new SecureRandom();

    public record InboxRateChange(UUID itemId, String itemName, String oldRate, String newRate) {
    }

    /** {@code address} is null until the address is set up; {@code available} false until the server takes mail. */
    public record InboxSettings(boolean available, String address, UUID branchId, List<InboxBranch> branches,
            long maxFileBytes) {
    }

    public record InboxBranch(UUID id, String name) {
    }

    public record InboxBill(UUID id, String sender, String subject, Instant receivedAt, String fileName,
            boolean hasFile, UUID supplierId, String supplierName, String status, List<String> reasons,
            List<InboxRateChange> rateChanges, String invoiceNo, LocalDate invoiceDate, UUID purchaseInvoiceId,
            long version) {
    }

    public record InboxPage(List<InboxBill> items, int page, int size, long totalItems, int totalPages,
            long needsReview) {
    }

    private final PurchaseInboxStore store;
    private final SupplierImportStore mappings;
    private final PurchaseEntryService entries;
    private final PurchaseOrderService orders;
    private final SupplierLookup suppliers;
    private final CatalogFacade catalog;
    private final Attachments attachments;
    private final BillReader reader;
    private final PurchaseInboxProperties properties;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final JsonMapper json;
    private final Clock clock;

    PurchaseInboxService(PurchaseInboxStore store, SupplierImportStore mappings, PurchaseEntryService entries,
            PurchaseOrderService orders, SupplierLookup suppliers, CatalogFacade catalog, Attachments attachments,
            BillReader reader, PurchaseInboxProperties properties, PermissionChecker permissions,
            AuditRecorder audit, JsonMapper json, Clock clock) {
        this.store = store;
        this.mappings = mappings;
        this.entries = entries;
        this.orders = orders;
        this.suppliers = suppliers;
        this.catalog = catalog;
        this.attachments = attachments;
        this.reader = reader;
        this.properties = properties;
        this.permissions = permissions;
        this.audit = audit;
        this.json = json;
        this.clock = clock;
    }

    // ---------------------------------------------------------------- the address

    @Transactional(readOnly = true)
    public InboxSettings settings() {
        permissions.require(MANAGE);
        return settings(TenantContext.requireTenantId());
    }

    /** Sets up the address, or changes its branch; {@code newAddress} replaces it (the old one stops working). */
    @Transactional
    public InboxSettings save(UUID branchId, boolean newAddress) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElseThrow();
        if (orders.usableBranches(tenantId).stream().noneMatch(b -> b.id().equals(branchId))) {
            throw bad("PURCHASE_BRANCH_INVALID", "Choose one of the branches you work at.", "branchId");
        }
        var old = store.inbox(tenantId);
        String token = old.map(PurchaseInboxStore.Inbox::token).orElse(null);
        if (token == null || newAddress) {
            byte[] random = new byte[16];
            RANDOM.nextBytes(random);
            token = HexFormat.of().formatHex(random);
        }
        store.saveInbox(tenantId, token, branchId, userId, clock.instant());
        audit.record(AuditEvent.of(old.isPresent() ? AuditAction.UPDATE : AuditAction.CREATE,
                AuditEntity.PURCHASE_INBOX, tenantId,
                newAddress && old.isPresent() ? "Replaced the purchase inbox address" : "Set up the purchase inbox"));
        return settings(tenantId);
    }

    private InboxSettings settings(UUID tenantId) {
        var inbox = store.inbox(tenantId);
        return new InboxSettings(properties.enabled(),
                inbox.filter(i -> properties.enabled())
                        .map(i -> properties.localPrefix() + i.token() + "@" + properties.domain()).orElse(null),
                inbox.map(PurchaseInboxStore.Inbox::branchId).orElse(null),
                orders.usableBranches(tenantId).stream().map(b -> new InboxBranch(b.id(), b.name())).toList(),
                properties.maxFileBytes());
    }

    // ---------------------------------------------------------------- the bills

    @Transactional(readOnly = true)
    public InboxPage list(String status, int page, int size) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        String wanted = status == null || status.isBlank() ? null : status.trim().toUpperCase(Locale.ROOT);
        if (wanted != null && !STATUSES.contains(wanted)) {
            throw bad("PURCHASE_INBOX_STATUS_INVALID", "Choose a status from the list.", "status");
        }
        long total = store.count(tenantId, wanted);
        List<InboxBill> items = store.bills(tenantId, wanted, size, (long) page * size).stream()
                .map(b -> view(tenantId, b)).toList();
        return new InboxPage(items, page, size, total, (int) Math.ceilDiv(total, size),
                store.count(tenantId, "NEEDS_REVIEW"));
    }

    @Transactional(readOnly = true)
    public InboxBill get(UUID id) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        return view(tenantId, store.bill(tenantId, id, false).orElseThrow(PurchaseInboxService::notFound));
    }

    @Transactional(readOnly = true)
    public StoredFileContent file(UUID id) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Bill b = store.bill(tenantId, id, false).orElseThrow(PurchaseInboxService::notFound);
        return content(b).orElseThrow(PurchaseInboxService::notFound);
    }

    @Transactional
    public InboxBill dismiss(UUID id, long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Bill b = open(tenantId, id, version);
        store.update(tenantId, with(b, b.supplierId(), "DISMISSED", json.readValue(b.reasons(), TEXTS),
                List.of(), b.invoiceNo(), b.invoiceDate(), null), TenantContext.userId().orElse(null),
                clock.instant());
        audit.record(AuditEvent.of(AuditAction.CANCEL, AuditEntity.PURCHASE_INBOX, id,
                "Dismissed an emailed bill from " + b.sender()));
        return view(tenantId, store.bill(tenantId, id, false).orElseThrow());
    }

    /**
     * A person's answer for a waiting bill: who sent it and, where the file doesn't say, its number and date. The
     * sender is remembered for next time. Answers with the draft, or with why there still is none.
     */
    @Transactional
    public InboxBill review(UUID id, UUID supplierId, String invoiceNo, LocalDate invoiceDate, long version) {
        permissions.require(MANAGE);
        permissions.require(PurchaseEntryService.CREATE);
        UUID tenantId = TenantContext.requireTenantId();
        Bill b = open(tenantId, id, version);
        if (supplierId == null || suppliers.find(tenantId, supplierId).filter(s -> s.active()).isEmpty()) {
            throw bad("PURCHASE_SUPPLIER_INVALID", "Choose one of your active suppliers.", "supplierId");
        }
        if (!b.sender().isBlank() && b.sender().contains("@")) {
            store.saveSender(tenantId, b.sender(), supplierId, TenantContext.userId().orElse(null), clock.instant());
        }
        attempt(tenantId, with(b, supplierId, b.status(), List.of(), List.of(),
                invoiceNo == null || invoiceNo.isBlank() ? b.invoiceNo() : invoiceNo.trim(),
                invoiceDate == null ? b.invoiceDate() : invoiceDate, null));
        return view(tenantId, store.bill(tenantId, id, false).orElseThrow());
    }

    /**
     * Tries to turn a waiting bill into a draft, saving what was found either way. Runs in the caller's transaction,
     * as a person or as the inbox's owner; a refusal by purchase entry is left to the caller to record.
     */
    void attempt(UUID tenantId, Bill b) {
        UUID userId = TenantContext.userId().orElse(null);
        List<String> reasons = new ArrayList<>();
        List<InboxRateChange> changes = new ArrayList<>();
        List<PurchaseLineInput> lines = new ArrayList<>();
        UUID supplierId = b.supplierId() != null ? b.supplierId()
                : store.senderSupplier(tenantId, b.sender()).orElse(null);
        String invoiceNo = b.invoiceNo();
        LocalDate invoiceDate = b.invoiceDate();

        var file = content(b);
        List<List<String>> table = file.map(f -> reader.read(f.bytes())).orElse(List.of());
        if (file.isEmpty()) {
            reasons.add("There is no bill file to read.");
        } else if (table.isEmpty()) {
            reasons.add("No table of medicines could be read from the file. Ask the supplier for a CSV, or enter it by hand.");
        }
        Map<String, String> columns = supplierId == null ? Map.of() : mappings.columns(tenantId, supplierId)
                .<Map<String, String>>map(c -> json.readValue(c, COLUMNS)).orElseGet(Map::of);
        if (supplierId == null) {
            reasons.add("Choose the supplier: this sender is new.");
        } else if (columns.isEmpty()) {
            reasons.add("Set up this supplier's columns and medicines in Purchase import, then try again.");
        }
        if (!table.isEmpty() && !columns.isEmpty()) {
            Map<String, UUID> items = new LinkedHashMap<>();
            mappings.items(tenantId, supplierId).forEach(i -> items.put(i.supplierCode(), i.itemId()));
            List<Map<String, String>> mapped = BillTable.map(table, columns);
            var numbers = mapped.stream().map(l -> l.getOrDefault("invoiceNo", "")).filter(s -> !s.isBlank())
                    .distinct().toList();
            if (numbers.size() > 1) {
                reasons.add("The file holds more than one invoice. Enter each one separately.");
            }
            if (invoiceNo == null && numbers.size() == 1 && numbers.get(0).length() <= 40) {
                invoiceNo = numbers.get(0);
            }
            if (invoiceDate == null) {
                invoiceDate = mapped.stream().map(l -> BillTable.billDate(l.get("invoiceDate")))
                        .filter(Objects::nonNull).findFirst().orElse(null);
            }
            int unmatched = 0;
            Map<UUID, BigDecimal> rates = new LinkedHashMap<>();
            for (Map<String, String> l : mapped) {
                UUID item = items.get(l.getOrDefault("supplierCode", "").trim().toLowerCase(Locale.ROOT));
                if (item == null) {
                    unmatched++;
                    continue;
                }
                lines.add(new PurchaseLineInput(item, l.get("batchNo"), BillTable.expiry(l.get("expiry")),
                        l.get("qty"), l.get("freeQty"), l.get("rate"), l.get("mrp"), null, null, null, null,
                        l.get("discountPct")));
                BigDecimal rate = number(l.get("rate"));
                if (rate != null) {
                    rates.put(item, rate);
                }
            }
            if (unmatched > 0) {
                reasons.add(unmatched + " of " + mapped.size()
                        + " lines have no medicine yet. Match the supplier's codes in Purchase import.");
            }
            Map<UUID, BigDecimal> last = store.lastRates(tenantId, supplierId, rates.keySet());
            rates.forEach((item, rate) -> {
                BigDecimal before = last.get(item);
                if (before != null && before.compareTo(rate) != 0) {
                    changes.add(new InboxRateChange(item, catalog.findItem(item).map(i -> i.name()).orElse(""),
                            before.stripTrailingZeros().toPlainString(), rate.stripTrailingZeros().toPlainString()));
                }
            });
        }
        if (reasons.isEmpty() && invoiceNo == null) {
            reasons.add("Enter the supplier's invoice number.");
        }
        if (reasons.isEmpty() && invoiceDate == null) {
            reasons.add("Enter the invoice date.");
        }
        UUID draft = null;
        if (reasons.isEmpty()) {
            var inbox = store.inbox(tenantId).orElseThrow();
            draft = entries.create(new PurchaseEntry(supplierId, inbox.branchId(), invoiceNo, invoiceDate,
                    "Received by email", null, null, lines), b.id(), false).invoice().id();
        }
        store.update(tenantId, with(b, supplierId, draft == null ? "NEEDS_REVIEW" : "DRAFTED", reasons, changes,
                invoiceNo, invoiceDate, draft), userId, clock.instant());
    }

    /** Records why a draft was refused, in its own transaction after the failed one. */
    void refused(UUID tenantId, UUID billId, UUID supplierId, String invoiceNo, LocalDate invoiceDate, String why) {
        Bill b = store.bill(tenantId, billId, true).orElseThrow(PurchaseInboxService::notFound);
        store.update(tenantId, with(b, supplierId != null ? supplierId : b.supplierId(), "NEEDS_REVIEW", List.of(why),
                List.of(), invoiceNo != null ? invoiceNo : b.invoiceNo(),
                invoiceDate != null ? invoiceDate : b.invoiceDate(), null), TenantContext.userId().orElse(null),
                clock.instant());
    }

    private java.util.Optional<StoredFileContent> content(Bill b) {
        return b.attachmentId() == null ? java.util.Optional.empty()
                : attachments.open(OWNER_TYPE, b.id(), b.attachmentId());
    }

    private Bill open(UUID tenantId, UUID id, long version) {
        Bill b = store.bill(tenantId, id, true).orElseThrow(PurchaseInboxService::notFound);
        if (b.version() != version) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        if (!"NEEDS_REVIEW".equals(b.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PURCHASE_INBOX_STATUS_CONFLICT",
                    "This bill has already been dealt with.");
        }
        return b;
    }

    private Bill with(Bill b, UUID supplierId, String status, List<String> reasons, List<InboxRateChange> changes,
            String invoiceNo, LocalDate invoiceDate, UUID draft) {
        return new Bill(b.id(), b.sender(), b.subject(), b.receivedAt(), b.fileName(), b.attachmentId(), supplierId,
                status, json.writeValueAsString(reasons), json.writeValueAsString(changes), invoiceNo, invoiceDate,
                draft, b.version());
    }

    private InboxBill view(UUID tenantId, Bill b) {
        String supplier = b.supplierId() == null ? null
                : suppliers.find(tenantId, b.supplierId()).map(s -> s.name()).orElse(null);
        return new InboxBill(b.id(), b.sender(), b.subject(), b.receivedAt(), b.fileName(), b.attachmentId() != null,
                b.supplierId(), supplier, b.status(), json.readValue(b.reasons(), TEXTS),
                json.readValue(b.rateChanges(), CHANGES), b.invoiceNo(), b.invoiceDate(), b.purchaseInvoiceId(),
                b.version());
    }

    private static BigDecimal number(String text) {
        return text != null && text.matches("\\d{1,9}(\\.\\d{1,4})?") ? new BigDecimal(text) : null;
    }

    // ---------------------------------------------------------------- receiving

    /** Saves one received file (or the fact there was none); null when this delivery is already here. */
    UUID keep(UUID tenantId, InboundMail mail, int part, InboundMail.BillFile file, String problem) {
        UUID id = Uuids.v7();
        UUID userId = TenantContext.userId().orElse(null);
        if (!store.insertBill(tenantId, id, mail.key(), part, mail.sender(), mail.subject(),
                file == null ? null : file.name(), json.writeValueAsString(problem == null ? List.of() : List.of(problem)),
                userId, clock.instant())) {
            return null;
        }
        if (file != null && problem == null) {
            var attached = attachments.add(OWNER_TYPE, id, "Emailed bill", file.name(), file.bytes(),
                    Set.of(FileKind.CSV, FileKind.PDF), properties.maxFileBytes(), null);
            store.setAttachment(tenantId, id, attached.id());
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.PURCHASE_INBOX, id,
                "Received a bill by email from " + mail.sender()));
        return id;
    }

    private static MarunthagamException bad(String code, String message, String field) {
        MarunthagamException e = new MarunthagamException(HttpStatus.BAD_REQUEST, code, message);
        e.setProperty("field", field);
        return e;
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "PURCHASE_INBOX_BILL_NOT_FOUND", "This bill doesn't exist.");
    }
}
