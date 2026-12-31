package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.modules.sales.api.GiftVoucherPosted;
import com.setupsworks.marunthagam.modules.sales.api.ReturnCredits;
import com.setupsworks.marunthagam.modules.sales.domain.GiftVoucher;
import com.setupsworks.marunthagam.modules.sales.domain.GiftVoucher.Status;
import com.setupsworks.marunthagam.modules.sales.domain.GiftVoucherEntry.Kind;
import com.setupsworks.marunthagam.modules.sales.domain.GiftVoucherRules;
import com.setupsworks.marunthagam.modules.sales.domain.GiftVoucherRules.State;
import com.setupsworks.marunthagam.modules.sales.domain.SaleBranch;
import com.setupsworks.marunthagam.modules.sales.domain.SaleParty;
import com.setupsworks.marunthagam.modules.sales.dto.request.GiftVoucherCheckRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.GiftVoucherExtendRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.GiftVoucherRefundRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.GiftVoucherSaleRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.GiftVoucherCheckResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.GiftVoucherChoiceResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.GiftVoucherOptionsResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.GiftVoucherPageResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.GiftVoucherReminderResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.GiftVoucherResponse;
import com.setupsworks.marunthagam.modules.sales.mapper.GiftVoucherMapper;
import com.setupsworks.marunthagam.modules.sales.mapper.SalesText;
import com.setupsworks.marunthagam.modules.sales.repository.GiftVoucherRepository;
import com.setupsworks.marunthagam.modules.sales.repository.GiftVoucherRepository.Totals;
import com.setupsworks.marunthagam.modules.sales.repository.SaleBranchRepository;
import com.setupsworks.marunthagam.modules.sales.repository.SaleReferences;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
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
    private static final int REMINDERS = 5;
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final Pattern MONEY = Pattern.compile("^\\d{1,10}(\\.\\d{1,2})?$");
    /** A voucher is paid for now, with money. */
    private static final Set<String> NOT_MONEY = Set.of("CREDIT", "VOUCHER");

    private final GiftVoucherRepository vouchers;
    private final GiftVoucherMapper mapper;
    private final SaleReferences references;
    private final SaleBranchRepository saleBranches;
    private final BranchDirectory branches;
    private final BranchAccess access;
    private final CustomerLookup customers;
    private final LookupLists lookups;
    private final SettingsFacade settings;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    GiftVoucherService(GiftVoucherRepository vouchers, GiftVoucherMapper mapper, SaleReferences references, SaleBranchRepository saleBranches, BranchDirectory branches,
            BranchAccess access, CustomerLookup customers, LookupLists lookups,
            SettingsFacade settings, PermissionChecker permissions, AuditRecorder audit, ApplicationEventPublisher events, Clock clock) {
        this.vouchers = vouchers;
        this.mapper = mapper;
        this.references = references;
        this.saleBranches = saleBranches;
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
    public GiftVoucherOptionsResponse options() {
        UUID tenantId = TenantContext.requireTenantId();
        Set<UUID> mine = mine(tenantId);
        return new GiftVoucherOptionsResponse(branches.open(tenantId).stream().filter(b -> mine.contains(b.id())).map(b -> new GiftVoucherChoiceResponse(b.id().toString(), b.name())).toList(),
                tenders().entrySet().stream().map(e -> new GiftVoucherChoiceResponse(e.getKey(), e.getValue())).toList(), String.valueOf(settings.number("voucher.max_value")),
                today().plusMonths(settings.number("voucher.valid_months")));
    }

    @Transactional(readOnly = true)
    public GiftVoucherPageResponse list(String q, String state, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        Set<String> states = Arrays.stream(State.values()).map(State::name).collect(Collectors.toSet());
        if (state != null && !state.isBlank() && !"ALL".equalsIgnoreCase(state)) {
            String wanted = state.strip().toUpperCase(Locale.ROOT);
            if (!states.contains(wanted)) {
                throw bad("SALES_VOUCHER_STATE_INVALID", "state", "Choose active, used, expired, cancelled, closed or all.");
            }
            states = Set.of(wanted);
        }
        Set<UUID> mine = mine(tenantId);
        String typed = q == null ? "" : q.strip();
        String code = GiftVoucherRules.code(typed);
        LocalDate today = today();
        Page<GiftVoucher> found = vouchers.search(tenantId, mine, typed.isEmpty() ? "%" : SearchText.contains(typed),
                typed.toUpperCase(Locale.ROOT), code == null ? "" : code, states, today, Paging.at(page, size));
        Totals t = vouchers.totals(tenantId, mine, today);
        return new GiftVoucherPageResponse(found.map(v -> mapper.toResponse(v, null, v.state(today).name(), null)).getContent(), page, size,
                found.getTotalElements(), found.getTotalPages(), money(t.getUsable()), money(t.getExpired()), t.getExpiredCount());
    }

    @Transactional(readOnly = true)
    public GiftVoucherResponse get(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        return whole(find(tenantId, id));
    }

    /** The counter asks before taking a voucher; posting the bill checks again. */
    @Transactional(readOnly = true)
    public GiftVoucherCheckResponse check(GiftVoucherCheckRequest in) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID company = company(tenantId, branch(tenantId, in.branchId()));
        GiftVoucher v = byCode(tenantId, in.code(), false);
        return new GiftVoucherCheckResponse(v.getLast4(), money(v.getBalance()), v.getExpiresOn(), problem(v, today(), company));
    }

    private static String problem(GiftVoucher v, LocalDate on, UUID company) {
        return GiftVoucherRules.problem(v.state(on), v.getExpiresOn(), v.getCompanyId(), company);
    }

    /** So the counter can ask for the code. It names no code, so picking a customer is never enough to spend their money. */
    @Transactional(readOnly = true)
    public List<GiftVoucherReminderResponse> ofCustomer(UUID partyId, UUID branchId) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID company = company(tenantId, branch(tenantId, branchId));
        return vouchers.findUsable(tenantId, partyId, company, today(), Paging.at(0, REMINDERS)).stream().map(mapper::toReminder).toList();
    }

    // ------------------------------------------------------------------ writes

    /** The id comes from the screen, so a repeat after a lost answer is the same voucher and is paid for once. */
    @Transactional
    public GiftVoucherResponse sell(GiftVoucherSaleRequest in) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID id = in.id() == null ? Uuids.v7() : in.id();
        BigDecimal value = in.value() != null && MONEY.matcher(in.value().strip()).matches() ? new BigDecimal(in.value().strip()) : BigDecimal.ZERO;
        int max = settings.number("voucher.max_value");
        vouchers.lockKey("gift-voucher:" + tenantId + ":" + id);
        GiftVoucher earlier = vouchers.findByTenantIdAndId(tenantId, id).orElse(null);
        if (earlier != null) {
            if (!mine(tenantId).contains(earlier.getBranchId()) || earlier.getFaceValue().compareTo(value) != 0) {
                throw new MarunthagamException(ErrorKind.CONFLICT, "SALES_VOUCHER_ID_USED", "This voucher was already sold with other details. Close the form and start again.");
            }
            return whole(earlier);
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
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_VOUCHER_CUSTOMER_NOT_FOUND", "This customer doesn't exist or is switched off.").setProperty("field", "partyId");
        }
        UUID by = TenantContext.userId().orElse(null);
        GiftVoucher made = new GiftVoucher(id, tenantId, new GiftVoucher.Content(company(tenantId, branchId), references.of(SaleBranch.class, branchId),
                freeCode(tenantId), value, today, expires, references.of(SaleParty.class, party), recipient, null), by, clock.instant());
        UUID entry = made.open(Kind.SALE, tender, reference, null, by, clock.instant()).getId();
        vouchers.saveAndFlush(made);
        String masked = GiftVoucherRules.masked(made.getCode());
        events.publishEvent(new GiftVoucherPosted(tenantId, branchId, entry, "SALE", value, tender, today, "Gift voucher " + masked + " sold"));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.GIFT_VOUCHER, id, "Sold gift voucher " + masked + " for " + money(value))
                .after(snapshot(made, tender)));
        return whole(made);
    }

    private String freeCode(UUID tenantId) {
        String code = GiftVoucherRules.newCode(random);
        while (vouchers.existsByTenantIdAndCode(tenantId, code)) {
            code = GiftVoucherRules.newCode(random);
        }
        return code;
    }

    /**
     * A sold voucher only while nothing was spent: once used, it is never paid out in money. What is left of an exchanged return is the customer's own
     * refund, so it can be paid out at any time.
     */
    @Transactional
    public GiftVoucherResponse refund(UUID id, GiftVoucherRefundRequest in, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        GiftVoucher v = locked(tenantId, id, version);
        if (!open(v) || v.getCreditNoteId() == null && v.getBalance().compareTo(v.getFaceValue()) != 0) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "SALES_VOUCHER_NOT_REFUNDABLE", "Only a voucher nobody has used can be refunded.");
        }
        String tender = tender(in.tender());
        String reason = reason(in.reason());
        String reference = text(in.reference(), 40, "reference", "reference");
        Map<String, Object> before = snapshot(v, null);
        payOut(v, Kind.REFUND, Status.CANCELLED, tender, reference, reason, " refunded");
        return changed(v, before, "Refunded gift voucher " + GiftVoucherRules.masked(v.getCode()) + ": " + reason);
    }

    @Transactional
    public GiftVoucherResponse extend(UUID id, GiftVoucherExtendRequest in, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        GiftVoucher v = locked(tenantId, id, version);
        if (!open(v)) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "SALES_VOUCHER_NOT_OPEN", "This voucher has nothing left on it, so its last day can't change.");
        }
        if (in.expiresOn() == null || !in.expiresOn().isAfter(v.getExpiresOn()) || !in.expiresOn().isAfter(today())) {
            throw bad("SALES_VOUCHER_EXPIRY_INVALID", "expiresOn", "Choose a day after today and after the present last day.");
        }
        String reason = reason(in.reason());
        Map<String, Object> before = snapshot(v, null);
        v.extend(in.expiresOn(), TenantContext.userId().orElse(null), clock.instant());
        vouchers.flush();
        return changed(v, before, "Extended gift voucher " + GiftVoucherRules.masked(v.getCode()) + ": " + reason);
    }

    /** What is left on an expired voucher becomes income; the owner decides when, it never happens by itself. */
    @Transactional
    public GiftVoucherResponse close(UUID id, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        GiftVoucher v = locked(tenantId, id, version);
        if (v.state(today()) != State.EXPIRED) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "SALES_VOUCHER_NOT_EXPIRED", "Only an expired voucher with money left can be closed.");
        }
        Map<String, Object> before = snapshot(v, null);
        BigDecimal left = v.getBalance();
        payOut(v, Kind.EXPIRE, Status.CLOSED, null, null, null, " expired");
        return changed(v, before, "Closed expired gift voucher " + GiftVoucherRules.masked(v.getCode()) + " with " + money(left) + " left");
    }

    private static boolean open(GiftVoucher v) {
        return v.getStatus() == Status.ACTIVE && v.getBalance().signum() != 0;
    }

    /** Takes all that is left off the voucher, and tells the books. */
    private void payOut(GiftVoucher v, Kind kind, Status next, String tender, String reference, String note, String what) {
        BigDecimal left = v.getBalance();
        LocalDate today = today();
        UUID entry = v.move(new GiftVoucher.Movement(kind, v.getBranchId(), left, BigDecimal.ZERO, today, tender, reference, null, note), next,
                TenantContext.userId().orElse(null), clock.instant()).getId();
        vouchers.flush();
        events.publishEvent(new GiftVoucherPosted(v.getTenantId(), v.getBranchId(), entry, kind.name(), left, tender, today,
                "Gift voucher " + GiftVoucherRules.masked(v.getCode()) + what));
    }

    /** The credit note's own voucher in the books carries the money side, so nothing is posted here. */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Credit hold(UUID tenantId, NewCredit in) {
        UUID by = TenantContext.userId().orElse(null);
        GiftVoucher made = new GiftVoucher(Uuids.v7(), tenantId, new GiftVoucher.Content(company(tenantId, in.branchId()),
                references.of(SaleBranch.class, in.branchId()), freeCode(tenantId), in.value(), in.on(),
                in.on().plusMonths(settings.number("voucher.valid_months")), references.of(SaleParty.class, in.partyId()), null,
                in.creditNoteId()), by, clock.instant());
        made.open(Kind.RETURN, null, null, "Credit note " + in.creditNoteNo(), by, clock.instant());
        vouchers.saveAndFlush(made);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.GIFT_VOUCHER, made.getId(), "Kept " + money(in.value()) + " of credit note " + in.creditNoteNo() + " for the next bill")
                .after(snapshot(made, null)));
        return credit(made);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Credit> ofCreditNote(UUID tenantId, UUID creditNoteId) {
        return vouchers.findByTenantIdAndCreditNoteId(tenantId, creditNoteId).map(GiftVoucherService::credit);
    }

    private static Credit credit(GiftVoucher v) {
        return new Credit(v.getId(), GiftVoucherRules.shown(v.getCode()), v.getLast4(), v.getFaceValue(), v.getBalance(), v.getExpiresOn());
    }

    /** One payment of a bill, inside the bill's transaction. The bill's audit entry names the payment. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void redeem(UUID tenantId, UUID branchId, String code, BigDecimal amount, UUID invoiceId, LocalDate on, String field) {
        GiftVoucher v;
        try {
            v = byCode(tenantId, code, true);
        } catch (MarunthagamException e) {
            throw unusable(e.getMessage(), field);
        }
        String problem = problem(v, on, company(tenantId, branchId));
        if (problem == null && amount.compareTo(v.getBalance()) > 0) {
            problem = "This voucher has only ₹" + money(v.getBalance()) + " left.";
        }
        if (problem != null) {
            throw unusable(problem, field);
        }
        v.move(new GiftVoucher.Movement(Kind.REDEEM, branchId, amount, v.getBalance().subtract(amount), on, null, null, invoiceId, null),
                Status.ACTIVE, TenantContext.userId().orElse(null), clock.instant());
        vouchers.flush();
    }

    // ------------------------------------------------------------------ helpers

    private static MarunthagamException unusable(String why, String field) {
        return new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_VOUCHER_NOT_USABLE", why).setProperty("field", field);
    }

    private GiftVoucher byCode(UUID tenantId, String typed, boolean forUpdate) {
        return Optional.ofNullable(GiftVoucherRules.code(typed))
                .flatMap(code -> forUpdate ? vouchers.findByCodeForUpdate(tenantId, code) : vouchers.findByTenantIdAndCode(tenantId, code))
                .orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_VOUCHER_NOT_FOUND", "There is no gift voucher with this code.").setProperty("field", "code"));
    }

    private GiftVoucher find(UUID tenantId, UUID id) {
        return visible(tenantId, vouchers.findByTenantIdAndId(tenantId, id));
    }

    private GiftVoucher visible(UUID tenantId, Optional<GiftVoucher> found) {
        return found.filter(v -> mine(tenantId).contains(v.getBranchId()))
                .orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_VOUCHER_NOT_FOUND", "This gift voucher doesn't exist."));
    }

    private GiftVoucher locked(UUID tenantId, UUID id, long version) {
        GiftVoucher v = visible(tenantId, vouchers.findForUpdate(tenantId, id));
        if (v.getVersion() != version) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
        }
        return v;
    }

    private GiftVoucherResponse changed(GiftVoucher now, Map<String, Object> before, String what) {
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.GIFT_VOUCHER, now.getId(), what).before(before).after(snapshot(now, null)));
        return whole(now);
    }

    private static Map<String, Object> snapshot(GiftVoucher v, String tender) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("voucher", GiftVoucherRules.masked(v.getCode()));
        m.put("value", money(v.getFaceValue()));
        m.put("balance", money(v.getBalance()));
        m.put("expiresOn", v.getExpiresOn().toString());
        m.put("status", v.getStatus().name());
        if (tender != null) {
            m.put("paidBy", tender);
        }
        return m;
    }

    /** The code only for who may sell vouchers. */
    private GiftVoucherResponse whole(GiftVoucher v) {
        return mapper.toResponse(v, permissions.has(MANAGE) ? GiftVoucherRules.shown(v.getCode()) : null, v.state(today()).name(),
                vouchers.findEntries(v.getTenantId(), v.getId()));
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
        return saleBranches.findByTenantIdAndId(tenantId, branchId).orElseThrow().getCompanyId();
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
        return new MarunthagamException(ErrorKind.INVALID, code, message).setProperty("field", field);
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(INDIA));
    }

    private static String money(BigDecimal v) {
        return SalesText.amount(v);
    }
}
