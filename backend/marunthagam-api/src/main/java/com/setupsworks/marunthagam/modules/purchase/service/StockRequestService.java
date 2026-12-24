package com.setupsworks.marunthagam.modules.purchase.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.inventory.api.ReorderFacts;
import com.setupsworks.marunthagam.modules.notification.api.TenantSms;
import com.setupsworks.marunthagam.modules.notification.api.WhatsAppSender;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.modules.party.api.PartyContact;
import com.setupsworks.marunthagam.modules.purchase.repository.StockRequestStore;
import com.setupsworks.marunthagam.modules.purchase.repository.StockRequestStore.Row;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Notify when available (CRM-11, /crm/stock-requests). The counter records that a customer asked for a medicine that is out of stock; the request feeds the branch's short book (one open entry
 * per medicine); when stock on hand reaches the quantity asked for the customer is told, by WhatsApp when they agreed to it and the business has a provider, else by SMS when that is set up,
 * and the request becomes NOTIFIED (it says which way the message went, or that none could). Nothing is held for the customer (a reservation is INV-17). The counter marks it FULFILLED when
 * the customer collects, or CANCELLED with a reason. Builder's rules (confidence C, RESEARCHED_ANSWERS.md), configuration under {@code meno.crm.stock-request}: a request is refused while the
 * medicine is in stock (turn off with {@code require-out-of-stock=false}), the WhatsApp template name, page sizes. Needs crm.stockrequest.view; recording, checking, collecting and cancelling need .manage.
 */
@Service
public class StockRequestService {

    @ConfigurationProperties("meno.crm.stock-request")
    public record Properties(@DefaultValue("true") boolean requireOutOfStock, @DefaultValue("meno_stock_available") String whatsappTemplate, @DefaultValue("25") int pageSize, @DefaultValue("100") int maxPageSize) {
    }

    @Schema(name = "StockRequest")
    public record View(UUID id, UUID branchId, String branchName, UUID customerId, String customerName, UUID itemId, String itemName, String qty, String note, String status, boolean shortBookFed, java.time.Instant notifiedAt,
            String notifyChannel, String notifyStatus, java.time.Instant closedAt, String closeReason, java.time.Instant createdAt, long version) {
    }

    @Schema(name = "StockRequestPage")
    public record Page(List<View> items, int page, int size, long totalItems, int totalPages, long open, long notified) {
    }

    @Schema(name = "StockRequestCreated")
    public record Created(View request, boolean replayed) {
    }

    @Schema(name = "StockRequestBranch")
    public record BranchOption(UUID id, String name) {
    }

    @Schema(name = "StockRequestOptions")
    public record Options(List<BranchOption> branches) {
    }

    @Schema(name = "StockRequestCheck")
    public record Check(int notified, int sent, int notSent) {
    }

    @Schema(name = "NewStockRequest")
    public record NewRequest(UUID id, UUID branchId, UUID customerId, UUID itemId, String qty, String note) {
    }

    /** The registered template purpose (notification module list sms_purpose) and the DLT variable length (meno.sms.dlt.variable-max default). */
    private static final String SMS_PURPOSE = "STOCK_AVAILABLE";
    private static final int SMS_VARIABLE_MAX = 30;
    private static final String VIEW = "crm.stockrequest.view";
    private static final String MANAGE = "crm.stockrequest.manage";
    private static final Pattern QTY = Pattern.compile("^\\d{1,7}(\\.\\d{1,3})?$");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    private final StockRequestStore store;
    private final ReorderFacts stock;
    private final CustomerLookup customers;
    private final PartyContact contacts;
    private final BranchDirectory branches;
    private final BranchAccess access;
    private final WhatsAppSender whatsapp;
    private final TenantSms sms;
    private final Properties properties;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final TransactionTemplate tx;
    private final Clock clock;

    StockRequestService(StockRequestStore store, ReorderFacts stock, CustomerLookup customers, PartyContact contacts, BranchDirectory branches, BranchAccess access, WhatsAppSender whatsapp, TenantSms sms, Properties properties,
            PermissionChecker permissions, AuditRecorder audit, PlatformTransactionManager txm, Clock clock) {
        this.store = store;
        this.stock = stock;
        this.customers = customers;
        this.contacts = contacts;
        this.branches = branches;
        this.access = access;
        this.whatsapp = whatsapp;
        this.sms = sms;
        this.properties = properties;
        this.permissions = permissions;
        this.audit = audit;
        this.tx = new TransactionTemplate(txm);
        this.clock = clock;
    }

    /** The branches the viewer works at, for the branch choice. */
    @Transactional(readOnly = true)
    public Options options() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Set<UUID> usable = usable(tenantId);
        return new Options(branches.branches(tenantId).stream().filter(b -> usable.contains(b.id())).map(b -> new BranchOption(b.id(), b.name())).toList());
    }

    @Transactional(readOnly = true)
    public Page list(String status, UUID branchId, String q, Integer page, Integer size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String st = status == null || status.isBlank() ? null : status.trim().toUpperCase(Locale.ROOT);
        if (st != null && !Set.of("OPEN", "NOTIFIED", "FULFILLED", "CANCELLED").contains(st)) {
            throw bad(HttpStatus.BAD_REQUEST, "STOCK_REQUEST_FILTER_INVALID", "Choose a status from the list.", "status");
        }
        Set<UUID> usable = usable(tenantId);
        int sz = size == null || size < 1 ? properties.pageSize() : Math.min(size, properties.maxPageSize());
        int pg = page == null || page < 0 ? 0 : page;
        if (usable.isEmpty()) {
            return new Page(List.of(), pg, sz, 0, 0, 0, 0);
        }
        String like = q == null || q.isBlank() ? null : "%" + q.strip().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        long total = store.count(tenantId, usable, st, branchId, like);
        List<View> items = store.list(tenantId, usable, st, branchId, like, sz, pg * sz).stream().map(StockRequestService::view).toList();
        var counts = store.counts(tenantId, usable);
        return new Page(items, pg, sz, total, (int) ((total + sz - 1) / sz), counts.getOrDefault("OPEN", 0L), counts.getOrDefault("NOTIFIED", 0L));
    }

    /** The id is made by the client (a retry returns the first answer); a second request for the same customer, medicine and branch is refused. */
    @Transactional
    public Created create(NewRequest in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (in == null || in.id() == null) {
            throw bad(HttpStatus.BAD_REQUEST, "STOCK_REQUEST_ID_REQUIRED", "The request needs an id made by the screen.", "id");
        }
        var earlier = store.find(tenantId, in.id(), false);
        if (earlier.isPresent()) {
            return new Created(view(earlier.get()), true);
        }
        if (in.branchId() == null || !usable(tenantId).contains(in.branchId())) {
            throw bad(HttpStatus.BAD_REQUEST, "STOCK_REQUEST_BRANCH_INVALID", "Choose a branch you work at.", "branchId");
        }
        var customer = in.customerId() == null ? null : customers.find(tenantId, in.customerId()).orElse(null);
        if (customer == null || !customer.active() || customer.merged()) {
            throw bad(HttpStatus.BAD_REQUEST, "STOCK_REQUEST_CUSTOMER_INVALID", "Choose an active customer.", "customerId");
        }
        String itemName = in.itemId() == null ? null : store.itemName(tenantId, in.itemId()).orElse(null);
        if (itemName == null) {
            throw bad(HttpStatus.BAD_REQUEST, "STOCK_REQUEST_ITEM_INVALID", "Choose an active medicine.", "itemId");
        }
        if (in.qty() == null || !QTY.matcher(in.qty().strip()).matches() || new BigDecimal(in.qty().strip()).signum() <= 0) {
            throw bad(HttpStatus.BAD_REQUEST, "STOCK_REQUEST_QTY_INVALID", "Enter the quantity wanted: above zero, up to 3 decimals.", "qty");
        }
        BigDecimal qty = new BigDecimal(in.qty().strip());
        String note = in.note() == null || in.note().isBlank() ? null : in.note().strip().replaceAll("\\s+", " ");
        if (note != null && (note.length() > 200 || CONTROL.matcher(note).find())) {
            throw bad(HttpStatus.BAD_REQUEST, "STOCK_REQUEST_NOTE_INVALID", "Keep the note to 200 characters.", "note");
        }
        if (properties.requireOutOfStock() && onHand(tenantId, in.branchId(), in.itemId()).compareTo(qty) >= 0) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "STOCK_REQUEST_IN_STOCK", itemName + " is in stock at this branch. Sell it now.");
        }
        var now = clock.instant();
        boolean fed = store.feedShortBook(tenantId, in.branchId(), in.itemId(), qty, "Asked for by a customer", userId, now);
        if (!store.insert(tenantId, in.id(), in.branchId(), in.customerId(), in.itemId(), itemName, qty, note, fed, userId, now)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "STOCK_REQUEST_DUPLICATE", customer.name() + " is already waiting for " + itemName + " at this branch.");
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.STOCK_REQUEST, in.id(), "Recorded a customer's request for " + itemName + " (" + qty.stripTrailingZeros().toPlainString() + ")")
                .after(Map.of("item", itemName, "qty", qty.toPlainString(), "shortBookFed", fed)));
        return new Created(view(store.find(tenantId, in.id(), false).orElseThrow()), false);
    }

    @Transactional
    public View fulfil(UUID id, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Row r = lockOwn(tenantId, id, ifMatch);
        if (!r.status().equals("OPEN") && !r.status().equals("NOTIFIED")) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "STOCK_REQUEST_CLOSED", "This request is already closed.");
        }
        store.fulfil(tenantId, id, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.STOCK_REQUEST, id, "Marked the request for " + r.itemName() + " as collected").before(Map.of("status", r.status())).after(Map.of("status", "FULFILLED")));
        return view(store.find(tenantId, id, false).orElseThrow());
    }

    @Transactional
    public View cancel(UUID id, String reasonText, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Row r = lockOwn(tenantId, id, ifMatch);
        if (!r.status().equals("OPEN") && !r.status().equals("NOTIFIED")) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "STOCK_REQUEST_CLOSED", "This request is already closed.");
        }
        String reason = reasonText == null ? "" : reasonText.strip().replaceAll("\\s+", " ");
        if (reason.length() < 3 || reason.length() > 200 || CONTROL.matcher(reason).find()) {
            throw bad(HttpStatus.BAD_REQUEST, "STOCK_REQUEST_REASON_INVALID", "Say why, in 3 to 200 characters.", "reason");
        }
        store.cancel(tenantId, id, reason, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.STOCK_REQUEST, id, "Cancelled the request for " + r.itemName() + ": " + reason).before(Map.of("status", r.status())).after(Map.of("status", "CANCELLED")));
        return view(store.find(tenantId, id, false).orElseThrow());
    }

    /** The "Check now" button. */
    public Check checkNow() {
        permissions.require(MANAGE);
        return checkTenant();
    }

    /**
     * Looks at every waiting request of the current business: when the branch has the quantity asked for, claims the request (OPEN to NOTIFIED, once even if two runs overlap) and sends the
     * message after the claim has committed, so a failed send never undoes the request and is never repeated. Used by the scheduled job and the button.
     */
    public Check checkTenant() {
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = LocalDate.now(clock.withZone(ZONE));
        List<Row> open = tx.execute(s -> store.open(tenantId));
        Map<UUID, Map<UUID, ReorderFacts.ItemStock>> byBranch = new HashMap<>();
        int notified = 0;
        int sent = 0;
        int notSent = 0;
        for (Row r : open == null ? List.<Row>of() : open) {
            var levels = byBranch.computeIfAbsent(r.branchId(), b -> tx.execute(s -> stock.stockAndLevels(tenantId, b, today)));
            var item = levels.get(r.itemId());
            if (item == null || item.onHand() == null || item.onHand().compareTo(r.qty()) < 0) {
                continue;
            }
            Boolean claimed = tx.execute(s -> {
                boolean ok = store.markNotified(tenantId, r.id(), clock.instant());
                if (ok) {
                    audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.STOCK_REQUEST, r.id(), r.itemName() + " is back in stock for a waiting customer").before(Map.of("status", "OPEN")).after(Map.of("status", "NOTIFIED")));
                }
                return ok;
            });
            if (!Boolean.TRUE.equals(claimed)) {
                continue;
            }
            notified++;
            String[] result = deliver(tenantId, r);
            tx.executeWithoutResult(s -> store.recordDelivery(tenantId, r.id(), result[0], result[1]));
            if (result[1].equals("SENT")) {
                sent++;
            } else {
                notSent++;
            }
        }
        return new Check(notified, sent, notSent);
    }

    /** {channel, status}: WhatsApp when the customer agreed and the business has it, else SMS when it is set up, else nothing (the counter calls the customer). */
    private String[] deliver(UUID tenantId, Row r) {
        var contact = contacts.find(tenantId, r.customerId()).orElse(null);
        if (contact == null || contact.phone() == null || contact.phone().isBlank()) {
            return new String[] { "NONE", "NOT_SENT" };
        }
        String to = "+91" + contact.phone();
        String text = r.itemName() + " that you asked for is now available at " + r.branchName() + ". Please visit us.";
        try {
            if (contact.whatsappOptIn() && whatsapp.enabled()) {
                whatsapp.send(new WhatsAppSender.OutgoingWhatsApp(to, properties.whatsappTemplate(), List.of(contact.name(), r.itemName(), r.branchName()), text, r.branchId()));
                return new String[] { "WHATSAPP", "SENT" };
            }
            // SMS goes only through the business's registered DLT template for this purpose (NTF-04); two values: the medicine and the branch, each cut to the DLT variable length.
            if (sms.ready(SMS_PURPOSE)) {
                var result = sms.send(SMS_PURPOSE, to, List.of(fit(r.itemName()), fit(r.branchName())));
                return new String[] { "SMS", result.sent() ? "SENT" : "FAILED" };
            }
        } catch (RuntimeException e) {
            return new String[] { contact.whatsappOptIn() && whatsapp.enabled() ? "WHATSAPP" : "SMS", "FAILED" };
        }
        return new String[] { "NONE", "NOT_SENT" };
    }

    private static String fit(String s) {
        return s.length() <= SMS_VARIABLE_MAX ? s : s.substring(0, SMS_VARIABLE_MAX).strip();
    }

    private BigDecimal onHand(UUID tenantId, UUID branchId, UUID itemId) {
        var item = stock.stockAndLevels(tenantId, branchId, LocalDate.now(clock.withZone(ZONE))).get(itemId);
        return item == null || item.onHand() == null ? BigDecimal.ZERO : item.onHand();
    }

    private Row lockOwn(UUID tenantId, UUID id, String ifMatch) {
        Row r = store.find(tenantId, id, true).orElseThrow(StockRequestService::notFound);
        if (!usable(tenantId).contains(r.branchId())) {
            throw notFound();
        }
        if (Versions.fromIfMatch(ifMatch) != r.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
        }
        return r;
    }

    private Set<UUID> usable(UUID tenantId) {
        Set<UUID> all = new HashSet<>();
        branches.branches(tenantId).forEach(b -> all.add(b.id()));
        return access.usable(tenantId, TenantContext.userId().orElse(null), all);
    }

    private static View view(Row r) {
        return new View(r.id(), r.branchId(), r.branchName(), r.customerId(), r.customerName(), r.itemId(), r.itemName(), r.qty().stripTrailingZeros().toPlainString(), r.note(), r.status(), r.shortBookFed(), r.notifiedAt(),
                r.notifyChannel(), r.notifyStatus(), r.closedAt(), r.closeReason(), r.createdAt(), r.version());
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "STOCK_REQUEST_NOT_FOUND", "This request doesn't exist.");
    }

    private static MarunthagamException bad(HttpStatus status, String code, String message, String field) {
        return new MarunthagamException(status, code, message).setProperty("field", field);
    }
}
