package com.setupsworks.marunthagam.modules.purchase.service;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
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
import com.setupsworks.marunthagam.modules.purchase.domain.InboxBillStatus;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseInboxBill.Findings;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseInboxBill.RateChange;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseInboxBill;
import com.setupsworks.marunthagam.modules.purchase.dto.request.InboxReviewRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.request.InboxSettingsRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.request.PurchaseEntryLineRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.request.PurchaseEntryRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.response.InboxBillResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.InboxPageResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.InboxSettingsResponse;
import com.setupsworks.marunthagam.modules.purchase.mapper.PurchaseInboxMapper;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseInboxBillRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseInboxRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseLineRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.SupplierImportRepository;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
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

    static final String OWNER_TYPE = "PURCHASE_INBOX_BILL";

    private static final TypeReference<LinkedHashMap<String, String>> COLUMNS = new TypeReference<>() { };
    private static final SecureRandom RANDOM = new SecureRandom();

    private final PurchaseInboxRepository inboxes;
    private final PurchaseInboxBillRepository bills;
    private final PurchaseLineRepository lineRows;
    private final SupplierImportRepository mappings;
    private final PurchaseInboxMapper mapper;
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

    PurchaseInboxService(PurchaseInboxRepository inboxes, PurchaseInboxBillRepository bills,
            PurchaseLineRepository lineRows, SupplierImportRepository mappings, PurchaseInboxMapper mapper,
            PurchaseEntryService entries,
            PurchaseOrderService orders, SupplierLookup suppliers, CatalogFacade catalog, Attachments attachments,
            BillReader reader, PurchaseInboxProperties properties, PermissionChecker permissions,
            AuditRecorder audit, JsonMapper json, Clock clock) {
        this.inboxes = inboxes;
        this.bills = bills;
        this.lineRows = lineRows;
        this.mapper = mapper;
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
    public InboxSettingsResponse settings() {
        return settings(TenantContext.requireTenantId());
    }

    /** Sets up the address, or changes its branch; {@code newAddress} replaces it (the old one stops working). */
    @Transactional
    public InboxSettingsResponse save(InboxSettingsRequest request) {
        UUID branchId = request.branchId();
        boolean newAddress = Boolean.TRUE.equals(request.newAddress());
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElseThrow();
        if (orders.usableBranches(tenantId).stream().noneMatch(b -> b.id().equals(branchId))) {
            throw bad("PURCHASE_BRANCH_INVALID", "Choose one of the branches you work at.", "branchId");
        }
        var old = inboxes.findInbox(tenantId);
        String token = old.map(PurchaseInboxRepository.Inbox::getToken).orElse(null);
        if (token == null || newAddress) {
            byte[] random = new byte[16];
            RANDOM.nextBytes(random);
            token = HexFormat.of().formatHex(random);
        }
        inboxes.saveInbox(tenantId, token, branchId, userId, clock.instant());
        audit.record(AuditEvent.of(old.isPresent() ? AuditAction.UPDATE : AuditAction.CREATE,
                AuditEntity.PURCHASE_INBOX, tenantId,
                newAddress && old.isPresent() ? "Replaced the purchase inbox address" : "Set up the purchase inbox"));
        return settings(tenantId);
    }

    private InboxSettingsResponse settings(UUID tenantId) {
        var inbox = inboxes.findInbox(tenantId);
        return new InboxSettingsResponse(properties.enabled(),
                inbox.filter(i -> properties.enabled())
                        .map(i -> properties.localPrefix() + i.getToken() + "@" + properties.domain()).orElse(null),
                inbox.map(PurchaseInboxRepository.Inbox::getBranchId).orElse(null),
                orders.usableBranches(tenantId).stream().map(mapper::toBranch).toList(),
                properties.maxFileBytes());
    }

    // ---------------------------------------------------------------- the bills

    @Transactional(readOnly = true)
    public InboxPageResponse list(String status, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        InboxBillStatus wanted = status(status);
        var newest = Paging.at(page, size).withSort(Sort.by(Sort.Order.desc("receivedAt"), Sort.Order.desc("id")));
        Page<PurchaseInboxBill> found = wanted == null ? bills.findByTenantId(tenantId, newest)
                : bills.findByTenantIdAndStatus(tenantId, wanted, newest);
        long total = found.getTotalElements();
        return new InboxPageResponse(found.stream().map(b -> view(tenantId, b)).toList(), page, size, total,
                (int) Math.ceilDiv(total, size), bills.countByTenantIdAndStatus(tenantId, InboxBillStatus.NEEDS_REVIEW));
    }

    private static InboxBillStatus status(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return InboxBillStatus.valueOf(text.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw bad("PURCHASE_INBOX_STATUS_INVALID", "Choose a status from the list.", "status");
        }
    }

    @Transactional(readOnly = true)
    public InboxBillResponse get(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        return view(tenantId, bills.findByTenantIdAndId(tenantId, id).orElseThrow(PurchaseInboxService::notFound));
    }

    @Transactional(readOnly = true)
    public StoredFileContent file(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        PurchaseInboxBill b = bills.findByTenantIdAndId(tenantId, id).orElseThrow(PurchaseInboxService::notFound);
        return content(b).orElseThrow(PurchaseInboxService::notFound);
    }

    @Transactional
    public InboxBillResponse dismiss(UUID id, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        PurchaseInboxBill b = open(tenantId, id, version);
        b.dismiss(TenantContext.userId().orElse(null), clock.instant());
        bills.saveAndFlush(b);
        audit.record(AuditEvent.of(AuditAction.CANCEL, AuditEntity.PURCHASE_INBOX, id,
                "Dismissed an emailed bill from " + b.getSender()));
        return view(tenantId, b);
    }

    /**
     * A person's answer for a waiting bill: who sent it and, where the file doesn't say, its number and date. The
     * sender is remembered for next time. Answers with the draft, or with why there still is none.
     */
    @Transactional
    public InboxBillResponse review(UUID id, InboxReviewRequest request, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        permissions.require("purchase.invoice.create"); // besides the inbox permission: this makes a draft purchase
        UUID supplierId = request.supplierId();
        PurchaseInboxBill b = open(tenantId, id, version);
        if (supplierId == null || suppliers.find(tenantId, supplierId).filter(s -> s.active()).isEmpty()) {
            throw bad("PURCHASE_SUPPLIER_INVALID", "Choose one of your active suppliers.", "supplierId");
        }
        if (b.getSender().contains("@")) {
            inboxes.saveSender(tenantId, b.getSender(), supplierId, TenantContext.userId().orElseThrow(), clock.instant());
        }
        String invoiceNo = request.invoiceNo();
        attempt(tenantId, b, supplierId, invoiceNo == null || invoiceNo.isBlank() ? b.getInvoiceNo() : invoiceNo.trim(),
                request.invoiceDate() == null ? b.getInvoiceDate() : request.invoiceDate());
        return view(tenantId, b);
    }

    /** Reads a bill that has just arrived, as the inbox's owner; a refusal is left to the caller to record. */
    void attempt(UUID tenantId, UUID billId) {
        PurchaseInboxBill b = bills.findForUpdate(tenantId, billId).orElseThrow();
        attempt(tenantId, b, inboxes.findSupplierOf(tenantId, b.getSender()).orElse(null), b.getInvoiceNo(),
                b.getInvoiceDate());
    }

    /** Tries to turn a waiting bill into a draft, saving what was found either way. Runs in the caller's transaction. */
    private void attempt(UUID tenantId, PurchaseInboxBill b, UUID supplierId, String givenNo, LocalDate givenDate) {
        UUID userId = TenantContext.userId().orElse(null);
        List<String> reasons = new ArrayList<>();
        List<RateChange> changes = new ArrayList<>();
        List<PurchaseEntryLineRequest> lines = new ArrayList<>();
        String invoiceNo = givenNo;
        LocalDate invoiceDate = givenDate;

        var file = content(b);
        List<List<String>> table = file.map(f -> reader.read(f.bytes())).orElse(List.of());
        if (file.isEmpty()) {
            reasons.add("There is no bill file to read.");
        } else if (table.isEmpty()) {
            reasons.add("No table of medicines could be read from the file. Ask the supplier for a CSV, or enter it by hand.");
        }
        Map<String, String> columns = supplierId == null ? Map.of() : mappings.findColumns(tenantId, supplierId)
                .<Map<String, String>>map(c -> json.readValue(c, COLUMNS)).orElseGet(Map::of);
        if (supplierId == null) {
            reasons.add("Choose the supplier: this sender is new.");
        } else if (columns.isEmpty()) {
            reasons.add("Set up this supplier's columns and medicines in Purchase import, then try again.");
        }
        if (!table.isEmpty() && !columns.isEmpty()) {
            Map<String, UUID> items = new LinkedHashMap<>();
            mappings.findItemCodes(tenantId, supplierId).forEach(i -> items.put(i.getSupplierCode(), i.getItemId()));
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
                lines.add(new PurchaseEntryLineRequest(item, l.get("batchNo"), BillTable.expiry(l.get("expiry")),
                        l.get("qty"), l.get("freeQty"), l.get("rate"), l.get("mrp"), null, null, null, null,
                        l.get("discountPct"), null, null));
                BigDecimal rate = number(l.get("rate"));
                if (rate != null) {
                    rates.put(item, rate);
                }
            }
            if (unmatched > 0) {
                reasons.add(unmatched + " of " + mapped.size()
                        + " lines have no medicine yet. Match the supplier's codes in Purchase import.");
            }
            Map<UUID, BigDecimal> last = new HashMap<>();
            if (!rates.isEmpty()) {
                lineRows.findLastRates(tenantId, supplierId, rates.keySet())
                        .forEach(r -> last.put(r.getItemId(), r.getRate()));
            }
            rates.forEach((item, rate) -> {
                BigDecimal before = last.get(item);
                if (before != null && before.compareTo(rate) != 0) {
                    changes.add(new RateChange(item, catalog.findItem(item).map(i -> i.name()).orElse(""),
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
        if (reasons.isEmpty()) {
            var inbox = inboxes.findInbox(tenantId).orElseThrow();
            UUID draft = entries.create(new PurchaseEntryRequest(supplierId, inbox.getBranchId(), invoiceNo, invoiceDate,
                    "Received by email", null, null, lines), b.getId()).invoice().id();
            b.drafted(new Findings(supplierId, invoiceNo, invoiceDate, changes), draft, userId, clock.instant());
        } else {
            b.needsReview(new Findings(supplierId, invoiceNo, invoiceDate, changes), reasons, userId, clock.instant());
        }
        bills.saveAndFlush(b);
    }

    /** Records why a draft was refused, in its own transaction after the failed one. */
    void refused(UUID tenantId, UUID billId, String why) {
        PurchaseInboxBill b = bills.findForUpdate(tenantId, billId).orElseThrow(PurchaseInboxService::notFound);
        b.needsReview(new Findings(b.getSupplierId(), b.getInvoiceNo(), b.getInvoiceDate(), List.of()), List.of(why),
                TenantContext.userId().orElse(null), clock.instant());
    }

    private Optional<StoredFileContent> content(PurchaseInboxBill b) {
        return b.getAttachmentId() == null ? Optional.empty()
                : attachments.open(OWNER_TYPE, b.getId(), b.getAttachmentId());
    }

    private PurchaseInboxBill open(UUID tenantId, UUID id, long version) {
        PurchaseInboxBill b = bills.findForUpdate(tenantId, id).orElseThrow(PurchaseInboxService::notFound);
        if (b.getVersion() != version) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        if (b.getStatus() != InboxBillStatus.NEEDS_REVIEW) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "PURCHASE_INBOX_STATUS_CONFLICT",
                    "This bill has already been dealt with.");
        }
        return b;
    }

    private InboxBillResponse view(UUID tenantId, PurchaseInboxBill b) {
        return mapper.toBill(b, b.getSupplierId() == null ? null
                : suppliers.find(tenantId, b.getSupplierId()).map(s -> s.name()).orElse(null));
    }

    private static BigDecimal number(String text) {
        return text != null && text.matches("\\d{1,9}(\\.\\d{1,4})?") ? new BigDecimal(text) : null;
    }

    // ---------------------------------------------------------------- receiving

    /** Saves one received file (or the fact there was none); null when this delivery is already here. */
    UUID keep(UUID tenantId, InboundMail mail, int part, InboundMail.BillFile file, String problem) {
        bills.lock("purchase_inbox_bill:" + tenantId + ":" + mail.key() + ":" + part);
        if (bills.existsByTenantIdAndMailKeyAndPartNo(tenantId, mail.key(), part)) {
            return null;
        }
        UUID id = Uuids.v7();
        UUID attachment = file == null || problem != null ? null : attachments.add(OWNER_TYPE, id, "Emailed bill",
                file.name(), file.bytes(), Set.of(FileKind.CSV, FileKind.PDF), properties.maxFileBytes(), null).id();
        bills.saveAndFlush(new PurchaseInboxBill(id, tenantId, new PurchaseInboxBill.Origin(mail.key(), part,
                mail.sender(), mail.subject(), file == null ? null : file.name()), attachment,
                problem == null ? List.of() : List.of(problem), TenantContext.userId().orElse(null), clock.instant()));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.PURCHASE_INBOX, id,
                "Received a bill by email from " + mail.sender()));
        return id;
    }

    private static MarunthagamException bad(String code, String message, String field) {
        MarunthagamException e = new MarunthagamException(ErrorKind.INVALID, code, message);
        e.setProperty("field", field);
        return e;
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "PURCHASE_INBOX_BILL_NOT_FOUND", "This bill doesn't exist.");
    }
}
