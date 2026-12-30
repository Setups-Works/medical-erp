package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.modules.sales.api.GiftVoucherPosted;
import com.setupsworks.marunthagam.modules.sales.api.ReturnCredits;
import com.setupsworks.marunthagam.modules.sales.domain.GiftVoucherRules;
import com.setupsworks.marunthagam.modules.sales.domain.GiftVoucherRules.State;
import com.setupsworks.marunthagam.modules.sales.repository.GiftVoucherStore;
import com.setupsworks.marunthagam.modules.sales.repository.GiftVoucherStore.Entry;
import com.setupsworks.marunthagam.modules.sales.repository.GiftVoucherStore.Row;
import com.setupsworks.marunthagam.modules.sales.repository.PosBillStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gift vouchers (CRM-09): sold for money, spent on bills of the same company in one or more parts, refunded only while unused, extended, and
 * closed once expired. The balance only moves with an entry. The code is as good as cash, so only sales.voucher.manage sees it; everyone else, the
 * audit trail and the bill show its last four letters. Vouchers are never given away here: a free discount is an offer with a coupon code.
 */
@Service
public class GiftVoucherService implements ReturnCredits {

    public static final String VIEW = "sales.voucher.view";
    public static final String MANAGE = "sales.voucher.manage";
    private static final String BILL = "sales.bill.create";
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final Pattern MONEY = Pattern.compile("^\\d{1,10}(\\.\\d{1,2})?$");
    /** A voucher is paid for now, with money. */
    private static final Set<String> NOT_MONEY = Set.of("CREDIT", "VOUCHER");

    @Schema(name = "GiftVoucherChoice")
    public record Choice(String code, String label) {
    }

    @Schema(name = "GiftVoucherOptions")
    public record Options(List<Choice> branches, List<Choice> tenders, String maxValue, LocalDate expiresOn) {
    }

    @Schema(name = "GiftVoucherEntry", description = "kind SALE, RETURN (the value of an exchanged return), REDEEM (paid a bill), REFUND or EXPIRE (moved to income).")
    public record EntryView(UUID id, String kind, String amount, String balanceAfter, LocalDate on, String tender, String reference, UUID invoiceId, String docNo, String note) {
    }

    @Schema(name = "GiftVoucher", description = "state ACTIVE, USED, EXPIRED, CANCELLED (refunded) or CLOSED (expired balance moved to income). code only for sales.voucher.manage on the single voucher.")
    public record View(UUID id, String last4, String code, UUID branchId, String branchName, String value, String balance, LocalDate soldOn, LocalDate expiresOn, UUID partyId, String partyName,
            String recipient, String state, long version, boolean fromReturn, List<EntryView> entries) {
    }

    @Schema(name = "GiftVoucherPage", description = "outstanding: what customers can still spend; expiredBalance: what is left on expired vouchers that aren't closed.")
    public record Page(List<View> items, int page, int size, long totalItems, int totalPages, String outstanding, String expiredBalance, long expiredCount) {
    }

    @Schema(name = "GiftVoucherCheck", description = "problem says why it can't pay a bill at this branch.")
    public record Check(String last4, String balance, LocalDate expiresOn, String problem) {
    }

    @Schema(name = "GiftVoucherReminder", description = "Never the code: the customer shows it.")
    public record Reminder(String last4, String balance, LocalDate expiresOn) {
    }

    public record Sale(UUID id, UUID branchId, String value, String tender, String reference, UUID partyId, String recipient, LocalDate expiresOn) {
    }

    private final GiftVoucherStore store;
    private final PosBillStore bills;
    private final com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory branches;
    private final com.setupsworks.marunthagam.modules.identity.api.BranchAccess access;
    private final CustomerLookup customers;
    private final com.setupsworks.marunthagam.modules.tenancy.api.LookupLists lookups;
    private final com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade settings;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    GiftVoucherService(GiftVoucherStore store, PosBillStore bills, com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory branches,
            com.setupsworks.marunthagam.modules.identity.api.BranchAccess access, CustomerLookup customers, com.setupsworks.marunthagam.modules.tenancy.api.LookupLists lookups,
            com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade settings, PermissionChecker permissions, AuditRecorder audit, ApplicationEventPublisher events, Clock clock) {
        this.store = store;
        this.bills = bills;
        this.branches = branches;
        this.access = access;
        this.customers = customers;
        this.lookups = lookups;
        this.settings = settings;
        this.permissions = permissions;
        this.audit = audit;
        this.events = events;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public Options options() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Set<UUID> mine = mine(tenantId);
        return new Options(branches.branches(tenantId).stream().filter(b -> mine.contains(b.id())).map(b -> new Choice(b.id().toString(), b.name())).toList(),
                tenders().entrySet().stream().map(e -> new Choice(e.getKey(), e.getValue())).toList(), String.valueOf(settings.number("voucher.max_value")),
                today().plusMonths(settings.number("voucher.valid_months")));
    }

    @Transactional(readOnly = true)
    public Page list(String q, String state, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String wanted = null;
        if (state != null && !state.isBlank() && !"ALL".equalsIgnoreCase(state)) {
            try {
                wanted = State.valueOf(state.strip().toUpperCase(java.util.Locale.ROOT)).name();
            } catch (IllegalArgumentException e) {
                throw bad("SALES_VOUCHER_STATE_INVALID", "state", "Choose active, used, expired, cancelled, closed or all.");
            }
        }
        Set<UUID> mine = mine(tenantId);
        GiftVoucherStore.Filter f = new GiftVoucherStore.Filter(mine, q, GiftVoucherRules.code(q), wanted, today());
        long total = store.count(tenantId, f);
        long offset = (long) page * size;
        GiftVoucherStore.Totals t = store.totals(tenantId, mine, today());
        return new Page(offset >= total ? List.of() : store.page(tenantId, f, offset, size).stream().map(v -> view(v, false, null)).toList(), page, size, total, (int) ((total + size - 1) / size),
                money(t.usable()), money(t.expired()), t.expiredCount());
    }

    @Transactional(readOnly = true)
    public View get(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return whole(tenantId, find(tenantId, id, false));
    }

    /** The counter asks before taking a voucher; posting the bill checks again. */
    @Transactional(readOnly = true)
    public Check check(String typed, UUID branchId) {
        permissions.require(BILL);
        UUID tenantId = TenantContext.requireTenantId();
        UUID company = company(tenantId, branch(tenantId, branchId));
        Row v = byCode(tenantId, typed, false);
        State state = GiftVoucherRules.state(v.status(), v.balance(), v.expiresOn(), today());
        return new Check(v.code().substring(8), money(v.balance()), v.expiresOn(), GiftVoucherRules.problem(state, v.expiresOn(), v.companyId(), company));
    }

    /** So the counter can ask for the code. It names no code, so picking a customer is never enough to spend their money. */
    @Transactional(readOnly = true)
    public List<Reminder> ofCustomer(UUID partyId, UUID branchId) {
        permissions.require(BILL);
        UUID tenantId = TenantContext.requireTenantId();
        UUID company = company(tenantId, branch(tenantId, branchId));
        return store.usableOf(tenantId, partyId, company, today(), 5).stream().map(v -> new Reminder(v.code().substring(8), money(v.balance()), v.expiresOn())).toList();
    }

    // ------------------------------------------------------------------ writes

    /** The id comes from the screen, so a repeat after a lost answer is the same voucher and is paid for once. */
    @Transactional
    public View sell(Sale in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID id = in.id() == null ? Uuids.v7() : in.id();
        BigDecimal value = in.value() != null && MONEY.matcher(in.value().strip()).matches() ? new BigDecimal(in.value().strip()) : BigDecimal.ZERO;
        int max = settings.number("voucher.max_value");
        Row earlier = store.find(tenantId, id, false).orElse(null);
        if (earlier != null) {
            if (!mine(tenantId).contains(earlier.branchId()) || earlier.faceValue().compareTo(value) != 0) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_VOUCHER_ID_USED", "This voucher was already sold with other details. Close the form and start again.");
            }
            return whole(tenantId, earlier);
        }
        if (value.signum() <= 0 || value.compareTo(BigDecimal.valueOf(max)) > 0) {
            throw bad("SALES_VOUCHER_VALUE_INVALID", "value", "Enter an amount above 0, up to " + max + ", with up to 2 decimals.");
        }
        UUID branchId = branch(tenantId, in.branchId());
        String tender = tender(in.tender());
        String reference = text(in.reference(), 40, "reference", "reference");
        String recipient = text(in.recipient(), 100, "recipient", "name");
        LocalDate today = today();
        LocalDate expires = in.expiresOn() == null ? today.plusMonths(settings.number("voucher.valid_months")) : in.expiresOn();
        if (!expires.isAfter(today)) {
            throw bad("SALES_VOUCHER_EXPIRY_INVALID", "expiresOn", "Choose a last day after today.");
        }
        UUID party = in.partyId();
        if (party != null && customers.find(tenantId, party).filter(CustomerLookup.CustomerRef::active).isEmpty()) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_VOUCHER_CUSTOMER_NOT_FOUND", "This customer doesn't exist or is switched off.").setProperty("field", "partyId");
        }
        UUID by = TenantContext.userId().orElse(null);
        UUID company = company(tenantId, branchId);
        Row made;
        do {
            made = new Row(id, company, branchId, null, GiftVoucherRules.newCode(random), value, value, today, expires, party, null, recipient, "ACTIVE", 0, null);
        } while (!store.insert(tenantId, made, by, clock.instant()));
        UUID entry = store.move(tenantId, branchId, id, new Entry(null, "SALE", value, value, today, tender, reference, null, null, null), "ACTIVE", by, clock.instant());
        String label = "Gift voucher " + GiftVoucherRules.masked(made.code());
        events.publishEvent(new GiftVoucherPosted(tenantId, branchId, entry, "SALE", value, tender, today, label + " sold"));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.GIFT_VOUCHER, id, "Sold gift voucher " + GiftVoucherRules.masked(made.code()) + " for " + money(value))
                .after(snapshot(made, tender)));
        return whole(tenantId, find(tenantId, id, false));
    }

    /**
     * A sold voucher only while nothing was spent: once used, it is never paid out in money. What is left of an exchanged return is the customer's own
     * refund, so it can be paid out at any time.
     */
    @Transactional
    public View refund(UUID id, String tenderText, String referenceText, String reasonText, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Row v = locked(tenantId, id, ifMatch);
        if (!"ACTIVE".equals(v.status()) || v.balance().signum() == 0 || v.creditNoteId() == null && v.balance().compareTo(v.faceValue()) != 0) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_VOUCHER_NOT_REFUNDABLE", "Only a voucher nobody has used can be refunded.");
        }
        String tender = tender(tenderText);
        String reason = reason(reasonText);
        LocalDate today = today();
        UUID entry = store.move(tenantId, v.branchId(), id, new Entry(null, "REFUND", v.balance(), BigDecimal.ZERO, today, tender, text(referenceText, 40, "reference", "reference"), null, null, reason),
                "CANCELLED", TenantContext.userId().orElse(null), clock.instant());
        events.publishEvent(new GiftVoucherPosted(tenantId, v.branchId(), entry, "REFUND", v.balance(), tender, today, "Gift voucher " + GiftVoucherRules.masked(v.code()) + " refunded"));
        return changed(tenantId, v, "Refunded gift voucher " + GiftVoucherRules.masked(v.code()) + ": " + reason);
    }

    @Transactional
    public View extend(UUID id, LocalDate expiresOn, String reasonText, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Row v = locked(tenantId, id, ifMatch);
        if (!"ACTIVE".equals(v.status()) || v.balance().signum() == 0) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_VOUCHER_NOT_OPEN", "This voucher has nothing left on it, so its last day can't change.");
        }
        if (expiresOn == null || !expiresOn.isAfter(v.expiresOn()) || !expiresOn.isAfter(today())) {
            throw bad("SALES_VOUCHER_EXPIRY_INVALID", "expiresOn", "Choose a day after today and after the present last day.");
        }
        String reason = reason(reasonText);
        store.extend(tenantId, id, expiresOn, TenantContext.userId().orElse(null), clock.instant());
        return changed(tenantId, v, "Extended gift voucher " + GiftVoucherRules.masked(v.code()) + ": " + reason);
    }

    /** What is left on an expired voucher becomes income; the owner decides when, it never happens by itself. */
    @Transactional
    public View close(UUID id, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Row v = locked(tenantId, id, ifMatch);
        LocalDate today = today();
        if (GiftVoucherRules.state(v.status(), v.balance(), v.expiresOn(), today) != State.EXPIRED) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_VOUCHER_NOT_EXPIRED", "Only an expired voucher with money left can be closed.");
        }
        UUID entry = store.move(tenantId, v.branchId(), id, new Entry(null, "EXPIRE", v.balance(), BigDecimal.ZERO, today, null, null, null, null, null), "CLOSED",
                TenantContext.userId().orElse(null), clock.instant());
        events.publishEvent(new GiftVoucherPosted(tenantId, v.branchId(), entry, "EXPIRE", v.balance(), null, today, "Gift voucher " + GiftVoucherRules.masked(v.code()) + " expired"));
        return changed(tenantId, v, "Closed expired gift voucher " + GiftVoucherRules.masked(v.code()) + " with " + money(v.balance()) + " left");
    }

    /** The credit note's own voucher in the books carries the money side, so nothing is posted here. */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Credit hold(UUID tenantId, NewCredit in) {
        UUID by = TenantContext.userId().orElse(null);
        UUID id = Uuids.v7();
        UUID company = company(tenantId, in.branchId());
        LocalDate expires = in.on().plusMonths(settings.number("voucher.valid_months"));
        Row made;
        do {
            made = new Row(id, company, in.branchId(), null, GiftVoucherRules.newCode(random), in.value(), in.value(), in.on(), expires, in.partyId(), null, null, "ACTIVE", 0, in.creditNoteId());
        } while (!store.insert(tenantId, made, by, clock.instant()));
        store.move(tenantId, in.branchId(), id, new Entry(null, "RETURN", in.value(), in.value(), in.on(), null, null, null, null, "Credit note " + in.creditNoteNo()), "ACTIVE", by, clock.instant());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.GIFT_VOUCHER, id, "Kept " + money(in.value()) + " of credit note " + in.creditNoteNo() + " for the next bill")
                .after(snapshot(made, null)));
        return credit(made);
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.Optional<Credit> ofCreditNote(UUID tenantId, UUID creditNoteId) {
        return store.byCreditNote(tenantId, creditNoteId).map(GiftVoucherService::credit);
    }

    private static Credit credit(Row v) {
        return new Credit(v.id(), GiftVoucherRules.shown(v.code()), v.code().substring(8), v.faceValue(), v.balance(), v.expiresOn());
    }

    /** One payment of a bill, inside the bill's transaction. The bill's audit entry names the payment. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void redeem(UUID tenantId, UUID branchId, String code, BigDecimal amount, UUID invoiceId, LocalDate on, String field) {
        Row v;
        try {
            v = byCode(tenantId, code, true);
        } catch (MarunthagamException e) {
            throw unusable(e.getMessage(), field);
        }
        String problem = GiftVoucherRules.problem(GiftVoucherRules.state(v.status(), v.balance(), v.expiresOn(), on), v.expiresOn(), v.companyId(), company(tenantId, branchId));
        if (problem == null && amount.compareTo(v.balance()) > 0) {
            problem = "This voucher has only ₹" + money(v.balance()) + " left.";
        }
        if (problem != null) {
            throw unusable(problem, field);
        }
        store.move(tenantId, branchId, v.id(), new Entry(null, "REDEEM", amount, v.balance().subtract(amount), on, null, null, invoiceId, null, null), "ACTIVE", TenantContext.userId().orElse(null),
                clock.instant());
    }

    // ------------------------------------------------------------------ helpers

    private static MarunthagamException unusable(String why, String field) {
        return new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_VOUCHER_NOT_USABLE", why).setProperty("field", field);
    }

    private Row byCode(UUID tenantId, String typed, boolean forUpdate) {
        String code = GiftVoucherRules.code(typed);
        return (code == null ? java.util.Optional.<Row>empty() : store.byCode(tenantId, code, forUpdate))
                .orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_VOUCHER_NOT_FOUND", "There is no gift voucher with this code.").setProperty("field", "code"));
    }

    private Row find(UUID tenantId, UUID id, boolean forUpdate) {
        return store.find(tenantId, id, forUpdate).filter(v -> mine(tenantId).contains(v.branchId()))
                .orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_VOUCHER_NOT_FOUND", "This gift voucher doesn't exist."));
    }

    private Row locked(UUID tenantId, UUID id, String ifMatch) {
        long version = Versions.fromIfMatch(ifMatch);
        Row v = find(tenantId, id, true);
        if (v.version() != version) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
        }
        return v;
    }

    private View changed(UUID tenantId, Row before, String what) {
        Row now = find(tenantId, before.id(), false);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.GIFT_VOUCHER, before.id(), what).before(snapshot(before, null)).after(snapshot(now, null)));
        return whole(tenantId, now);
    }

    private static Map<String, Object> snapshot(Row v, String tender) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("voucher", GiftVoucherRules.masked(v.code()));
        m.put("value", money(v.faceValue()));
        m.put("balance", money(v.balance()));
        m.put("expiresOn", v.expiresOn().toString());
        m.put("status", v.status());
        if (tender != null) {
            m.put("paidBy", tender);
        }
        return m;
    }

    private View whole(UUID tenantId, Row v) {
        return view(v, permissions.has(MANAGE), store.entries(tenantId, v.id()).stream()
                .map(e -> new EntryView(e.id(), e.kind(), money(e.amount()), money(e.balanceAfter()), e.on(), e.tender(), e.reference(), e.invoiceId(), e.docNo(), e.note())).toList());
    }

    private View view(Row v, boolean withCode, List<EntryView> entries) {
        return new View(v.id(), v.code().substring(8), withCode ? GiftVoucherRules.shown(v.code()) : null, v.branchId(), v.branchName(), money(v.faceValue()), money(v.balance()), v.soldOn(), v.expiresOn(),
                v.partyId(), v.partyName(), v.recipient(), GiftVoucherRules.state(v.status(), v.balance(), v.expiresOn(), today()).name(), v.version(), v.creditNoteId() != null, entries);
    }

    private Map<String, String> tenders() {
        return lookups.options("pos_tender").stream().filter(o -> !NOT_MONEY.contains(o.code()))
                .collect(Collectors.toMap(o -> o.code(), o -> o.label(), (a, b) -> a, LinkedHashMap::new));
    }

    private String tender(String code) {
        if (code == null || !tenders().containsKey(code)) {
            throw bad("SALES_VOUCHER_TENDER_INVALID", "tender", "Choose a payment mode from the list.");
        }
        return code;
    }

    private UUID branch(UUID tenantId, UUID wanted) {
        Set<UUID> mine = mine(tenantId);
        UUID branch = wanted == null && mine.size() == 1 ? mine.iterator().next() : wanted;
        if (branch == null || !mine.contains(branch)) {
            throw bad("SALES_VOUCHER_BRANCH_INVALID", "branchId", "Choose one of the branches you work at.");
        }
        return branch;
    }

    private UUID company(UUID tenantId, UUID branchId) {
        return bills.companyOf(tenantId, branchId).orElseThrow();
    }

    private Set<UUID> mine(UUID tenantId) {
        return access.usable(tenantId, TenantContext.userId().orElseThrow(), branches.branches(tenantId).stream().map(b -> b.id()).toList());
    }

    private static String reason(String text) {
        String r = text(text, 200, "reason", "reason");
        if (r == null || r.length() < 3) {
            throw bad("SALES_VOUCHER_TEXT_INVALID", "reason", "Write a reason of 3 to 200 characters, on one line.");
        }
        return r;
    }

    private static String text(String value, int max, String field, String what) {
        String v = value == null ? "" : value.strip();
        if (v.length() > max || v.chars().anyMatch(Character::isISOControl)) {
            throw bad("SALES_VOUCHER_TEXT_INVALID", field, "Keep the " + what + " to " + max + " characters, on one line.");
        }
        return v.isEmpty() ? null : v;
    }

    private static MarunthagamException bad(String code, String field, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message).setProperty("field", field);
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(INDIA));
    }

    private static String money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
