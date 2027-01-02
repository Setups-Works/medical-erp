package com.setupsworks.marunthagam.modules.purchase.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.SearchText;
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
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseItem;
import com.setupsworks.marunthagam.modules.purchase.domain.StockRequest;
import com.setupsworks.marunthagam.modules.purchase.domain.StockRequestStatus;
import com.setupsworks.marunthagam.modules.purchase.dto.request.StockRequestCancelRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.request.StockRequestCreateRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.response.StockRequestCheckResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.StockRequestCreatedResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.StockRequestOptionsResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.StockRequestPageResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.StockRequestResponse;
import com.setupsworks.marunthagam.modules.purchase.mapper.StockRequestMapper;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseItemRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.StockRequestFilter;
import com.setupsworks.marunthagam.modules.purchase.repository.StockRequestRepository.RequestRow;
import com.setupsworks.marunthagam.modules.purchase.repository.StockRequestRepository.StatusCount;
import com.setupsworks.marunthagam.modules.purchase.repository.StockRequestRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.PlatformTransactionManager;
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

    /** The registered template purpose (notification module list sms_purpose) and the DLT variable length (meno.sms.dlt.variable-max default). */
    private static final String SMS_PURPOSE = "STOCK_AVAILABLE";
    private static final int SMS_VARIABLE_MAX = 30;
    private static final Pattern QTY = Pattern.compile("^\\d{1,7}(\\.\\d{1,3})?$");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    private final StockRequestRepository requests;
    private final PurchaseItemRepository items;
    private final ShortBookWriter shortBook;
    private final StockRequestMapper mapper;
    private final ReorderFacts stock;
    private final CustomerLookup customers;
    private final PartyContact contacts;
    private final BranchDirectory branches;
    private final BranchAccess access;
    private final WhatsAppSender whatsapp;
    private final TenantSms sms;
    private final Properties properties;
    private final AuditRecorder audit;
    private final TransactionTemplate tx;
    private final Clock clock;

    StockRequestService(StockRequestRepository requests, PurchaseItemRepository items, ShortBookWriter shortBook,
            StockRequestMapper mapper, ReorderFacts stock, CustomerLookup customers, PartyContact contacts, BranchDirectory branches, BranchAccess access, WhatsAppSender whatsapp, TenantSms sms, Properties properties,
            AuditRecorder audit, PlatformTransactionManager txm, Clock clock) {
        this.requests = requests;
        this.items = items;
        this.shortBook = shortBook;
        this.mapper = mapper;
        this.stock = stock;
        this.customers = customers;
        this.contacts = contacts;
        this.branches = branches;
        this.access = access;
        this.whatsapp = whatsapp;
        this.sms = sms;
        this.properties = properties;
        this.audit = audit;
        this.tx = new TransactionTemplate(txm);
        this.clock = clock;
    }

    /** The branches the viewer works at, for the branch choice. */
    @Transactional(readOnly = true)
    public StockRequestOptionsResponse options() {
        UUID tenantId = TenantContext.requireTenantId();
        Set<UUID> usable = usable(tenantId);
        return new StockRequestOptionsResponse(branches.branches(tenantId).stream().filter(b -> usable.contains(b.id())).map(mapper::toBranch).toList());
    }

    @Transactional(readOnly = true)
    public StockRequestPageResponse list(String status, UUID branchId, String q, Integer page, Integer size) {
        UUID tenantId = TenantContext.requireTenantId();
        String st = status == null || status.isBlank() ? null : status.trim().toUpperCase(Locale.ROOT);
        if (st != null && !Set.of("OPEN", "NOTIFIED", "FULFILLED", "CANCELLED").contains(st)) {
            throw bad(ErrorKind.INVALID, "STOCK_REQUEST_FILTER_INVALID", "Choose a status from the list.", "status");
        }
        Set<UUID> usable = usable(tenantId);
        int sz = size == null || size < 1 ? properties.pageSize() : Math.min(size, properties.maxPageSize());
        int pg = page == null || page < 0 ? 0 : page;
        if (usable.isEmpty()) {
            return new StockRequestPageResponse(List.of(), pg, sz, 0, 0, 0, 0);
        }
        StockRequestFilter filter = new StockRequestFilter(tenantId, usable, st, branchId,
                q == null || q.isBlank() ? null : SearchText.contains(q.strip()));
        long total = requests.countRows(filter);
        long offset = (long) pg * sz;
        List<StockRequestResponse> found = offset >= total ? List.of()
                : requests.findRows(filter, offset, sz).stream().map(mapper::toResponse).toList();
        Map<StockRequestStatus, Long> counts = requests.countByStatus(tenantId, usable).stream()
                .collect(Collectors.toMap(StatusCount::getStatus, StatusCount::getRequests));
        return new StockRequestPageResponse(found, pg, sz, total, (int) ((total + sz - 1) / sz),
                counts.getOrDefault(StockRequestStatus.OPEN, 0L), counts.getOrDefault(StockRequestStatus.NOTIFIED, 0L));
    }

    /** The id is made by the client (a retry returns the first answer); a second request for the same customer, medicine and branch is refused. */
    @Transactional
    public StockRequestCreatedResponse create(StockRequestCreateRequest in) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (in == null || in.id() == null) {
            throw bad(ErrorKind.INVALID, "STOCK_REQUEST_ID_REQUIRED", "The request needs an id made by the screen.", "id");
        }
        requests.lock("stock_request:" + tenantId + ":" + in.id());
        var earlier = requests.findRow(tenantId, in.id());
        if (earlier.isPresent()) {
            return new StockRequestCreatedResponse(mapper.toResponse(earlier.get()), true);
        }
        if (in.branchId() == null || !usable(tenantId).contains(in.branchId())) {
            throw bad(ErrorKind.INVALID, "STOCK_REQUEST_BRANCH_INVALID", "Choose a branch you work at.", "branchId");
        }
        var customer = in.customerId() == null ? null : customers.find(tenantId, in.customerId()).orElse(null);
        if (customer == null || !customer.active() || customer.merged()) {
            throw bad(ErrorKind.INVALID, "STOCK_REQUEST_CUSTOMER_INVALID", "Choose an active customer.", "customerId");
        }
        PurchaseItem item = in.itemId() == null ? null : items.findActive(tenantId, in.itemId()).orElse(null);
        if (item == null) {
            throw bad(ErrorKind.INVALID, "STOCK_REQUEST_ITEM_INVALID", "Choose an active medicine.", "itemId");
        }
        if (in.qty() == null || !QTY.matcher(in.qty().strip()).matches() || new BigDecimal(in.qty().strip()).signum() <= 0) {
            throw bad(ErrorKind.INVALID, "STOCK_REQUEST_QTY_INVALID", "Enter the quantity wanted: above zero, up to 3 decimals.", "qty");
        }
        String itemName = item.getName();
        BigDecimal qty = new BigDecimal(in.qty().strip());
        String note = in.note() == null || in.note().isBlank() ? null : in.note().strip().replaceAll("\\s+", " ");
        if (note != null && (note.length() > 200 || CONTROL.matcher(note).find())) {
            throw bad(ErrorKind.INVALID, "STOCK_REQUEST_NOTE_INVALID", "Keep the note to 200 characters.", "note");
        }
        if (properties.requireOutOfStock() && onHand(tenantId, in.branchId(), in.itemId()).compareTo(qty) >= 0) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "STOCK_REQUEST_IN_STOCK", itemName + " is in stock at this branch. Sell it now.");
        }
        requests.lock("stock_request:" + tenantId + ":" + in.branchId() + ":" + in.customerId() + ":" + in.itemId());
        if (requests.existsByTenantIdAndBranchIdAndCustomerIdAndItemIdAndStatus(tenantId, in.branchId(),
                in.customerId(), in.itemId(), StockRequestStatus.OPEN)) {
            throw PurchaseErrors.conflict("STOCK_REQUEST_DUPLICATE",
                    customer.name() + " is already waiting for " + itemName + " at this branch.");
        }
        boolean fed = shortBook.add(tenantId, in.branchId(), item, qty, "Asked for by a customer", userId).isPresent();
        requests.saveAndFlush(new StockRequest(in.id(), tenantId, new StockRequest.Content(in.branchId(),
                in.customerId(), item, qty, note), fed, userId, clock.instant()));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.STOCK_REQUEST, in.id(), "Recorded a customer's request for " + itemName + " (" + qty.stripTrailingZeros().toPlainString() + ")")
                .after(Map.of("item", itemName, "qty", qty.toPlainString(), "shortBookFed", fed)));
        return new StockRequestCreatedResponse(row(tenantId, in.id()), false);
    }

    @Transactional
    public StockRequestResponse fulfil(UUID id, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        StockRequest r = lockOwn(tenantId, id, version);
        String before = r.getStatus().name();
        r.collected(TenantContext.userId().orElse(null), clock.instant());
        requests.flush();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.STOCK_REQUEST, id,
                "Marked the request for " + r.getItemName() + " as collected")
                .before(Map.of("status", before)).after(Map.of("status", "FULFILLED")));
        return row(tenantId, id);
    }

    @Transactional
    public StockRequestResponse cancel(UUID id, StockRequestCancelRequest request, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        StockRequest r = lockOwn(tenantId, id, version);
        String reason = request.reason() == null ? "" : request.reason().strip().replaceAll("\\s+", " ");
        if (reason.length() < 3 || reason.length() > 200 || CONTROL.matcher(reason).find()) {
            throw PurchaseErrors.invalid("STOCK_REQUEST_REASON_INVALID", "Say why, in 3 to 200 characters.", "reason");
        }
        String before = r.getStatus().name();
        r.cancel(reason, TenantContext.userId().orElse(null), clock.instant());
        requests.flush();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.STOCK_REQUEST, id,
                "Cancelled the request for " + r.getItemName() + ": " + reason)
                .before(Map.of("status", before)).after(Map.of("status", "CANCELLED")));
        return row(tenantId, id);
    }

    /**
     * Looks at every waiting request of the current business: when the branch has the quantity asked for, claims the request (OPEN to NOTIFIED, once even if two runs overlap) and sends the
     * message after the claim has committed, so a failed send never undoes the request and is never repeated. Used by the scheduled job and the button.
     */
    public StockRequestCheckResponse checkTenant() {
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = LocalDate.now(clock.withZone(ZONE));
        List<RequestRow> open = tx.execute(s -> requests.findWaiting(tenantId));
        Map<UUID, Map<UUID, ReorderFacts.ItemStock>> byBranch = new HashMap<>();
        int notified = 0;
        int sent = 0;
        int notSent = 0;
        for (RequestRow r : open) {
            var levels = byBranch.computeIfAbsent(r.getBranchId(), b -> tx.execute(s -> stock.stockAndLevels(tenantId, b, today)));
            var item = levels.get(r.getItemId());
            if (item == null || item.onHand() == null || item.onHand().compareTo(r.getQty()) < 0) {
                continue;
            }
            if (!Boolean.TRUE.equals(tx.execute(s -> claim(tenantId, r.getId())))) {
                continue;
            }
            notified++;
            String[] result = deliver(tenantId, r);
            tx.executeWithoutResult(s -> requests.recordDelivery(tenantId, r.getId(), result[0], result[1]));
            if (result[1].equals("SENT")) {
                sent++;
            } else {
                notSent++;
            }
        }
        return new StockRequestCheckResponse(notified, sent, notSent);
    }

    /** OPEN to NOTIFIED; false when it is no longer open (another run got it first). */
    private boolean claim(UUID tenantId, UUID id) {
        StockRequest r = requests.findForUpdate(tenantId, id)
                .filter(x -> x.getStatus() == StockRequestStatus.OPEN).orElse(null);
        if (r == null) {
            return false;
        }
        r.arrived(clock.instant());
        requests.flush();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.STOCK_REQUEST, id,
                r.getItemName() + " is back in stock for a waiting customer")
                .before(Map.of("status", "OPEN")).after(Map.of("status", "NOTIFIED")));
        return true;
    }

    /** {channel, status}: WhatsApp when the customer agreed and the business has it, else SMS when it is set up, else nothing (the counter calls the customer). */
    private String[] deliver(UUID tenantId, RequestRow r) {
        var contact = contacts.find(tenantId, r.getCustomerId()).orElse(null);
        if (contact == null || contact.phone() == null || contact.phone().isBlank()) {
            return new String[] { "NONE", "NOT_SENT" };
        }
        String to = "+91" + contact.phone();
        String text = r.getItemName() + " that you asked for is now available at " + r.getBranchName() + ". Please visit us.";
        try {
            if (contact.whatsappOptIn() && whatsapp.enabled()) {
                whatsapp.send(new WhatsAppSender.OutgoingWhatsApp(to, properties.whatsappTemplate(), List.of(contact.name(), r.getItemName(), r.getBranchName()), text, r.getBranchId()));
                return new String[] { "WHATSAPP", "SENT" };
            }
            // SMS goes only through the business's registered DLT template for this purpose (NTF-04); two values: the medicine and the branch, each cut to the DLT variable length.
            if (sms.ready(SMS_PURPOSE)) {
                var result = sms.send(SMS_PURPOSE, to, List.of(fit(r.getItemName()), fit(r.getBranchName())));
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

    /** A request of a branch the person works at, not closed yet, at the version the screen last read. */
    private StockRequest lockOwn(UUID tenantId, UUID id, long version) {
        StockRequest r = requests.findForUpdate(tenantId, id)
                .filter(x -> usable(tenantId).contains(x.getBranchId()))
                .orElseThrow(() -> PurchaseErrors.notFound("STOCK_REQUEST_NOT_FOUND", "This request doesn't exist."));
        if (version != r.getVersion()) {
            throw PurchaseErrors.changedMeanwhile();
        }
        if (r.getStatus().isClosed()) {
            throw PurchaseErrors.conflict("STOCK_REQUEST_CLOSED", "This request is already closed.");
        }
        return r;
    }

    private StockRequestResponse row(UUID tenantId, UUID id) {
        return requests.findRow(tenantId, id).map(mapper::toResponse).orElseThrow();
    }

    private Set<UUID> usable(UUID tenantId) {
        Set<UUID> all = new HashSet<>();
        branches.branches(tenantId).forEach(b -> all.add(b.id()));
        return access.usable(tenantId, TenantContext.userId().orElse(null), all);
    }

    private static MarunthagamException bad(ErrorKind kind, String code, String message, String field) {
        return new MarunthagamException(kind, code, message).setProperty("field", field);
    }
}
