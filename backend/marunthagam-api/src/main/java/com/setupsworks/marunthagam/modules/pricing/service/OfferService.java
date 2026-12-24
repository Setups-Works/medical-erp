package com.setupsworks.marunthagam.modules.pricing.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.pricing.api.CustomerSegments;
import com.setupsworks.marunthagam.modules.pricing.domain.OfferRules;
import com.setupsworks.marunthagam.modules.pricing.domain.OfferRules.Benefit;
import com.setupsworks.marunthagam.modules.pricing.domain.OfferRules.Kind;
import com.setupsworks.marunthagam.modules.pricing.domain.OfferRules.Offer;
import com.setupsworks.marunthagam.modules.pricing.domain.OfferRules.State;
import com.setupsworks.marunthagam.modules.pricing.domain.OfferRules.Target;
import com.setupsworks.marunthagam.modules.pricing.repository.OfferStore;
import com.setupsworks.marunthagam.modules.pricing.repository.OfferStore.Saved;
import com.setupsworks.marunthagam.modules.pricing.repository.OfferStore.Uses;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Offers and coupons (CRM-05, PRC-15) for /crm/offers: list, add, change, switch off, usage. Never deleted. A change counts from the next bill; posted
 * bills keep what they gave. A person who doesn't work at every branch can only keep offers of their own branches.
 */
@Service
public class OfferService {

    public static final String VIEW = "pricing.offer.view";
    public static final String MANAGE = "pricing.offer.manage";
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final Pattern MONEY = Pattern.compile("^\\d{1,9}(\\.\\d{1,2})?$");
    private static final Pattern CODE = Pattern.compile("^[A-Z0-9-]{3,20}$");
    private static final int MAX_TARGETS = 200;

    @Schema(name = "OfferTarget", description = "type ITEM, CATEGORY or MANUFACTURER. qty: packs of it in one combo. reward: what a buy-and-get offer gives. price: a pack, in a flash sale.")
    public record TargetView(String type, UUID id, String name, Integer qty, boolean reward, String price) {
    }

    @Schema(name = "Offer", description = "weekdays: 1 Monday to 7 Sunday. summary: the offer in words.")
    public record View(UUID id, String name, String kind, UUID branchId, String branchName, int priority, boolean combinable, String benefit, String value, String maxDiscount,
            String minBill, Integer minQty, Integer buyQty, Integer getQty, Integer nearExpiryDays, LocalDate validFrom, LocalDate validTo, List<Integer> weekdays, String fromTime,
            String toTime, UUID segmentId, String segmentName, Integer spendDays, String spendMin, String couponCode, Integer maxUses, Integer maxUsesPerCustomer,
            List<TargetView> targets, boolean active, String state, long uses, String discountGiven, String summary, boolean canEdit, long version) {
    }

    @Schema(name = "OfferPage")
    public record Page(List<View> items, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "OfferChoice")
    public record Choice(UUID id, String name) {
    }

    /** {@code everyBranch}: this person may make an offer for all branches at once. */
    @Schema(name = "OfferOptions")
    public record Options(List<Choice> branches, boolean everyBranch, List<Choice> segments, List<Choice> categories, boolean prescriptionItems) {
    }

    @Schema(name = "OfferUsage")
    public record UsageView(UUID offerId, String name, String couponCode, long bills, long customers, String discount, String billTotal, LocalDate lastUsed) {
    }

    @Schema(name = "OfferUsageReport")
    public record Usage(LocalDate from, LocalDate to, List<UsageView> items, String totalDiscount) {
    }

    public record NewTarget(String type, UUID id, Integer qty, boolean reward, String price) {
    }

    public record Save(UUID id, String name, String kind, UUID branchId, Integer priority, boolean combinable, String benefit, String value, String maxDiscount, String minBill,
            Integer minQty, Integer buyQty, Integer getQty, Integer nearExpiryDays, LocalDate validFrom, LocalDate validTo, List<Integer> weekdays, String fromTime, String toTime,
            UUID segmentId, Integer spendDays, String spendMin, String couponCode, Integer maxUses, Integer maxUsesPerCustomer, List<NewTarget> targets, boolean active) {
    }

    private final OfferStore store;
    private final CatalogFacade catalog;
    private final CustomerSegments segments;
    private final BranchDirectory branches;
    private final BranchAccess access;
    private final com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade settings;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    OfferService(OfferStore store, CatalogFacade catalog, CustomerSegments segments, BranchDirectory branches, BranchAccess access,
            com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade settings, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.catalog = catalog;
        this.segments = segments;
        this.branches = branches;
        this.access = access;
        this.settings = settings;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public Page list(String q, String state, Boolean coupon, boolean flash, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String wanted = state == null || state.isBlank() || state.equalsIgnoreCase("ALL") ? null : choice(State.class, state, "PRICING_OFFER_STATE_INVALID", "state", "Choose a state from the list.").name();
        OfferStore.Filter f = new OfferStore.Filter(q, wanted, coupon, flash, now());
        long total = store.count(tenantId, f);
        long offset = (long) page * size;
        return new Page(offset >= total ? List.of() : views(tenantId, store.page(tenantId, f, offset, size)), page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public View get(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return views(tenantId, List.of(find(tenantId, id))).getFirst();
    }

    @Transactional(readOnly = true)
    public Options options() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Set<UUID> mine = mine(tenantId);
        List<BranchDirectory.BranchSummary> all = branches.branches(tenantId);
        return new Options(all.stream().filter(b -> mine.contains(b.id())).map(b -> new Choice(b.id(), b.name())).toList(), mine.size() == all.size(),
                segments.all(tenantId).stream().filter(CustomerSegments.SegmentRef::active).map(s -> new Choice(s.id(), s.name())).toList(),
                store.categories(tenantId).stream().map(c -> new Choice(c.id(), c.name())).toList(), settings.flag("pricing.offers_on_prescription_items"));
    }

    /** What offers gave between two days at the branches this person works at. */
    @Transactional(readOnly = true)
    public Usage usage(LocalDate from, LocalDate to) {
        permissions.require(VIEW);
        LocalDate end = to == null ? today() : to;
        LocalDate start = from == null ? end.withDayOfMonth(1) : from;
        if (start.isAfter(end)) {
            throw bad("PRICING_DATES_INVALID", "from", "The start date must be on or before the end date.");
        }
        UUID tenantId = TenantContext.requireTenantId();
        List<OfferStore.UsageRow> rows = store.usage(tenantId, mine(tenantId), start, end);
        return new Usage(start, end, rows.stream().map(r -> new UsageView(r.offerId(), r.name(), r.couponCode(), r.bills(), r.customers(), money(r.discount()), money(r.billTotal()), r.lastUsed())).toList(),
                money(rows.stream().map(OfferStore.UsageRow::discount).reduce(BigDecimal.ZERO, BigDecimal::add)));
    }

    // ------------------------------------------------------------------ writes

    /** The id comes from the screen, so a repeat after a lost answer is the same offer. */
    @Transactional
    public View add(Save in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID id = in.id() == null ? Uuids.v7() : in.id();
        Saved earlier = store.find(tenantId, id).orElse(null);
        if (earlier != null) {
            return views(tenantId, List.of(earlier)).getFirst();
        }
        Offer o = check(tenantId, id, in, null);
        try {
            store.insert(tenantId, o, TenantContext.userId().orElse(null), clock.instant());
        } catch (DuplicateKeyException e) {
            throw duplicate(e);
        }
        View made = get(id);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.OFFER, id, "Added the offer " + o.name()).after(made));
        return made;
    }

    @Transactional
    public View change(UUID id, Save in, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Saved before = find(tenantId, id);
        requireBranch(tenantId, before.offer().branchId());
        Offer o = check(tenantId, id, in, before.offer());
        View old = views(tenantId, List.of(before)).getFirst();
        long version = Versions.fromIfMatch(ifMatch);
        try {
            if (!store.update(tenantId, o, version, TenantContext.userId().orElse(null), clock.instant())) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
            }
        } catch (DuplicateKeyException e) {
            throw duplicate(e);
        }
        View now = get(id);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.OFFER, id, (o.active() ? "Changed the offer " : "Switched off the offer ") + o.name()).before(old).after(now));
        return now;
    }

    // ------------------------------------------------------------------ rules

    private Offer check(UUID tenantId, UUID id, Save in, Offer before) {
        String name = in.name() == null ? "" : in.name().strip();
        if (name.isEmpty() || name.length() > 100 || name.chars().anyMatch(Character::isISOControl)) {
            throw bad("PRICING_OFFER_NAME_INVALID", "name", "Enter a name, up to 100 characters.");
        }
        Kind kind = choice(Kind.class, in.kind(), "PRICING_OFFER_KIND_INVALID", "kind", "Choose the kind of offer.");
        if (before != null && before.kind() != kind) {
            throw bad("PRICING_OFFER_KIND_FIXED", "kind", "The kind of an offer can't change. Switch this one off and add another.");
        }
        if (before == null || !java.util.Objects.equals(before.branchId(), in.branchId())) {
            requireBranch(tenantId, in.branchId());
        }
        boolean flash = kind == Kind.FLASH;
        Benefit benefit = flash ? Benefit.PRICE : kind == Kind.BUY_GET ? Benefit.PERCENT : choice(Benefit.class, in.benefit(), "PRICING_OFFER_BENEFIT_INVALID", "benefit", "Choose a percentage or an amount.");
        BigDecimal value = flash ? BigDecimal.ZERO : amount(in.value(), "value", true);
        if (benefit == Benefit.PERCENT && value.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw bad("PRICING_OFFER_VALUE_INVALID", "value", "Enter a percentage above 0, up to 100.");
        }
        Integer minQty = kind == Kind.ITEM ? whole(in.minQty(), 1, 9999, "minQty") : null;
        boolean buyGet = kind == Kind.BUY_GET;
        Integer buy = buyGet ? required(whole(in.buyQty(), 1, 999, "buyQty"), "buyQty") : null;
        Integer get = buyGet ? required(whole(in.getQty(), 1, 999, "getQty"), "getQty") : null;
        Integer near = kind == Kind.ITEM || buyGet ? whole(in.nearExpiryDays(), 1, 730, "nearExpiryDays") : null;
        LocalDate from = in.validFrom() == null ? today() : in.validFrom();
        if (in.validTo() != null && in.validTo().isBefore(from)) {
            throw bad("PRICING_DATES_INVALID", "validTo", "The end date can't be before the start date.");
        }
        LocalTime start = time(in.fromTime(), "fromTime");
        LocalTime end = time(in.toTime(), "toTime");
        if (flash && (start == null || end == null || in.validTo() == null || !from.atTime(start).isBefore(in.validTo().atTime(end)))) {
            throw bad("PRICING_OFFER_HOURS_INVALID", "toTime", "Enter when the flash sale starts and ends, the end after the start.");
        }
        if (!flash && ((start == null) != (end == null) || start != null && !start.isBefore(end))) {
            throw bad("PRICING_OFFER_HOURS_INVALID", "toTime", "Enter both times, the end after the start.");
        }
        UUID segment = flash ? null : in.segmentId();
        if (segment != null && (before == null || !segment.equals(before.segmentId())) && segments.all(tenantId).stream().noneMatch(s -> s.active() && s.id().equals(segment))) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "PRICING_OFFER_SEGMENT_NOT_FOUND", "This customer segment doesn't exist or is switched off.").setProperty("field", "segmentId");
        }
        Integer spendDays = flash ? null : whole(in.spendDays(), 1, 3650, "spendDays");
        BigDecimal spendMin = flash ? null : amount(in.spendMin(), "spendMin", false);
        if ((spendDays == null) != (spendMin == null)) {
            throw bad("PRICING_OFFER_SPEND_INVALID", spendDays == null ? "spendDays" : "spendMin", "Enter both the amount and the number of days.");
        }
        String code = flash || in.couponCode() == null || in.couponCode().isBlank() ? null : in.couponCode().strip().toUpperCase(Locale.ROOT);
        if (code != null && !CODE.matcher(code).matches()) {
            throw bad("PRICING_OFFER_CODE_INVALID", "couponCode", "Use 3 to 20 letters, digits or hyphens.");
        }
        return new Offer(id, name, kind, in.branchId(), required(whole(in.priority(), 1, 999, "priority"), "priority"), in.combinable(), benefit, value,
                flash ? null : amount(in.maxDiscount(), "maxDiscount", false), flash ? null : amount(in.minBill(), "minBill", false), minQty, buy, get, near, from, in.validTo(), flash ? 127 : weekdays(in.weekdays()), start, end, segment, spendDays, spendMin, code,
                whole(in.maxUses(), 1, 1_000_000, "maxUses"), whole(in.maxUsesPerCustomer(), 1, 1000, "maxUsesPerCustomer"), in.active(), targets(kind, in.targets(), before));
    }

    private List<Target> targets(Kind kind, List<NewTarget> wanted, Offer before) {
        List<NewTarget> in = kind == Kind.BILL || wanted == null ? List.of() : wanted;
        if (in.size() > MAX_TARGETS) {
            throw bad("PRICING_OFFER_TARGETS_INVALID", "targets", "Choose at most " + MAX_TARGETS + ".");
        }
        if (kind == Kind.COMBO && in.size() < 2) {
            throw bad("PRICING_OFFER_TARGETS_INVALID", "targets", "Choose at least two medicines for a combo.");
        }
        if (kind == Kind.FLASH && in.isEmpty()) {
            throw bad("PRICING_OFFER_TARGETS_INVALID", "targets", "Choose at least one medicine for the flash sale.");
        }
        Set<UUID> known = before == null ? Set.of()
                : before.targets().stream().map(t -> t.itemId() != null ? t.itemId() : t.categoryId() != null ? t.categoryId() : t.manufacturerId()).collect(Collectors.toSet());
        List<Target> out = new ArrayList<>();
        Set<String> seen = new java.util.HashSet<>();
        Set<UUID> categories = in.stream().anyMatch(t -> "CATEGORY".equals(t.type()))
                ? store.categories(TenantContext.requireTenantId()).stream().map(OfferStore.Category::id).collect(Collectors.toSet()) : Set.of();
        for (int i = 0; i < in.size(); i++) {
            NewTarget t = in.get(i);
            String at = "targets[" + i + "]";
            boolean reward = kind == Kind.BUY_GET && t.reward();
            if (!seen.add(t.id() + "/" + reward)) {
                throw bad("PRICING_OFFER_TARGETS_INVALID", at, "This is in the list twice.");
            }
            if ((kind == Kind.COMBO || kind == Kind.FLASH) && !"ITEM".equals(t.type())) {
                throw bad("PRICING_OFFER_TARGETS_INVALID", at, kind == Kind.COMBO ? "A combo is made of medicines." : "A flash sale is made of medicines.");
            }
            Integer qty = kind == Kind.COMBO ? required(whole(t.qty(), 1, 999, at + ".qty"), at + ".qty") : null;
            BigDecimal price = kind == Kind.FLASH ? amount(t.price(), at + ".price", true) : null;
            boolean exists = t.id() != null && t.type() != null && (known.contains(t.id()) || switch (t.type()) {
                case "ITEM" -> catalog.findItem(t.id()).filter(CatalogFacade.ItemRef::active).isPresent();
                case "CATEGORY" -> categories.contains(t.id());
                case "MANUFACTURER" -> catalog.manufacturerName(t.id()).isPresent();
                default -> false;
            });
            if (!exists) {
                throw new MarunthagamException(HttpStatus.NOT_FOUND, "PRICING_OFFER_TARGET_NOT_FOUND", "This medicine, category or manufacturer doesn't exist or is switched off.").setProperty("field", at);
            }
            out.add(switch (t.type()) {
                case "ITEM" -> new Target(t.id(), null, null, qty, reward, price);
                case "CATEGORY" -> new Target(null, t.id(), null, null, reward);
                default -> new Target(null, null, t.id(), null, reward);
            });
        }
        return out;
    }

    /** Null = every branch, which only someone who works at every branch may choose. */
    private void requireBranch(UUID tenantId, UUID branchId) {
        Set<UUID> mine = mine(tenantId);
        if (branchId == null ? mine.size() != branches.branches(tenantId).size() : !mine.contains(branchId)) {
            throw new MarunthagamException(HttpStatus.FORBIDDEN, "PRICING_OFFER_BRANCH_DENIED", branchId == null ? "Only someone who works at every branch can keep an offer for all branches. Choose a branch."
                    : "Choose one of the branches you work at.").setProperty("field", "branchId");
        }
    }

    private Set<UUID> mine(UUID tenantId) {
        return access.usable(tenantId, TenantContext.userId().orElseThrow(), branches.branches(tenantId).stream().map(BranchDirectory.BranchSummary::id).toList());
    }

    private Saved find(UUID tenantId, UUID id) {
        return store.find(tenantId, id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "PRICING_OFFER_NOT_FOUND", "This offer doesn't exist."));
    }

    private static MarunthagamException duplicate(DuplicateKeyException e) {
        if (e.getMessage() != null && e.getMessage().contains("ux_offer_coupon")) {
            return new MarunthagamException(HttpStatus.CONFLICT, "PRICING_OFFER_CODE_TAKEN", "Another active offer already has this code.").setProperty("field", "couponCode");
        }
        return new MarunthagamException(HttpStatus.CONFLICT, "PRICING_OFFER_ID_USED", "This offer couldn't be saved. Close the form and try again.");
    }

    // ------------------------------------------------------------------ input

    private static <T extends Enum<T>> T choice(Class<T> type, String text, String code, String field, String message) {
        try {
            return Enum.valueOf(type, text == null ? "" : text.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw bad(code, field, message);
        }
    }

    private static BigDecimal amount(String text, String field, boolean needed) {
        if (!needed && (text == null || text.isBlank())) {
            return null;
        }
        BigDecimal v = text != null && MONEY.matcher(text.strip()).matches() ? new BigDecimal(text.strip()) : BigDecimal.ZERO;
        if (v.signum() <= 0) {
            throw bad("PRICING_OFFER_VALUE_INVALID", field, "Enter a number above 0, with up to 2 decimals.");
        }
        return v;
    }

    private static Integer whole(Integer v, int min, int max, String field) {
        if (v != null && (v < min || v > max)) {
            throw bad("PRICING_OFFER_NUMBER_INVALID", field, "Enter a whole number from " + min + " to " + max + ".");
        }
        return v;
    }

    private static Integer required(Integer v, String field) {
        if (v == null) {
            throw bad("PRICING_OFFER_NUMBER_INVALID", field, "Enter a whole number.");
        }
        return v;
    }

    private static LocalTime time(String text, String field) {
        try {
            return text == null || text.isBlank() ? null : LocalTime.parse(text.strip());
        } catch (DateTimeParseException e) {
            throw bad("PRICING_OFFER_HOURS_INVALID", field, "Enter a time like 14:30.");
        }
    }

    private static int weekdays(List<Integer> days) {
        if (days == null) {
            return 127;
        }
        if (days.isEmpty() || days.stream().anyMatch(d -> d == null || d < 1 || d > 7)) {
            throw bad("PRICING_OFFER_WEEKDAYS_INVALID", "weekdays", "Choose at least one day of the week.");
        }
        return days.stream().mapToInt(d -> 1 << (d - 1)).reduce(0, (a, b) -> a | b);
    }

    private static MarunthagamException bad(String code, String field, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message).setProperty("field", field);
    }

    private java.time.LocalDateTime now() {
        return java.time.LocalDateTime.now(clock.withZone(INDIA));
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(INDIA));
    }

    // ------------------------------------------------------------------ views

    private List<View> views(UUID tenantId, List<Saved> found) {
        List<UUID> ids = found.stream().map(s -> s.offer().id()).toList();
        Map<UUID, String> names = store.targetNames(tenantId, ids);
        Map<UUID, Uses> uses = store.uses(tenantId, ids, null);
        Map<UUID, String> branchNames = branches.branches(tenantId).stream().collect(Collectors.toMap(BranchDirectory.BranchSummary::id, BranchDirectory.BranchSummary::name));
        Map<UUID, String> segmentNames = segments.all(tenantId).stream().collect(Collectors.toMap(CustomerSegments.SegmentRef::id, CustomerSegments.SegmentRef::name));
        Set<UUID> mine = mine(tenantId);
        boolean manage = permissions.has(MANAGE);
        java.time.LocalDateTime now = now();
        Function<Target, TargetView> target = t -> {
            UUID id = t.itemId() != null ? t.itemId() : t.categoryId() != null ? t.categoryId() : t.manufacturerId();
            return new TargetView(t.itemId() != null ? "ITEM" : t.categoryId() != null ? "CATEGORY" : "MANUFACTURER", id, names.get(id), t.qty(), t.reward(), money(t.price()));
        };
        return found.stream().map(s -> {
            Offer o = s.offer();
            List<TargetView> targets = o.targets().stream().map(target).toList();
            Uses u = uses.getOrDefault(o.id(), new Uses(0, BigDecimal.ZERO));
            return new View(o.id(), o.name(), o.kind().name(), o.branchId(), o.branchId() == null ? null : branchNames.get(o.branchId()), o.priority(), o.combinable(), o.benefit().name(),
                    plain(o.value()), money(o.maxDiscount()), money(o.minBill()), o.minQty(), o.buyQty(), o.getQty(), o.nearExpiryDays(), o.validFrom(), o.validTo(),
                    IntStream.rangeClosed(1, 7).filter(d -> (o.weekdays() >> (d - 1) & 1) == 1).boxed().toList(), o.fromTime() == null ? null : o.fromTime().toString(),
                    o.toTime() == null ? null : o.toTime().toString(), o.segmentId(), o.segmentId() == null ? null : segmentNames.get(o.segmentId()), o.spendDays(), money(o.spendMin()), o.couponCode(),
                    o.maxUses(), o.maxUsesPerCustomer(), targets, o.active(), OfferRules.state(o, now).name(), u.bills(), money(u.discount()),
                    summary(o, targets), manage && (o.branchId() == null ? mine.size() == branchNames.size() : mine.contains(o.branchId())), s.version());
        }).toList();
    }

    /** "Buy 2, get 1 free on Vitamins", "10% off the bill from ₹500". */
    private static String summary(Offer o, List<TargetView> targets) {
        String off = o.benefit() == Benefit.AMOUNT ? "₹" + plain(o.value()) + " off" : plain(o.value()) + "% off";
        String on = words(targets.stream().filter(t -> !t.reward()).toList(), "any medicine");
        String text = switch (o.kind()) {
            case BILL -> off + " the bill";
            case ITEM -> off + (o.benefit() == Benefit.AMOUNT ? " each pack of " : " ") + on + (o.minQty() == null ? "" : ", from " + o.minQty() + " packs");
            case BUY_GET -> "Buy " + o.buyQty() + " of " + on + ", get " + o.getQty() + (targets.stream().anyMatch(TargetView::reward)
                    ? " of " + words(targets.stream().filter(TargetView::reward).toList(), "") : " more") + (o.value().compareTo(BigDecimal.valueOf(100)) == 0 ? " free" : " at " + off);
            case COMBO -> off + " " + targets.stream().map(t -> t.qty() + " " + t.name()).collect(Collectors.joining(" + "));
            case FLASH -> targets.stream().limit(2).map(t -> t.name() + " at ₹" + t.price()).collect(Collectors.joining(", ")) + (targets.size() > 2 ? " and " + (targets.size() - 2) + " more" : "");
        };
        return text + (o.nearExpiryDays() == null ? "" : ", expiring within " + o.nearExpiryDays() + " days") + (o.minBill() == null ? "" : ", bills from ₹" + plain(o.minBill()))
                + (o.maxDiscount() == null ? "" : ", at most ₹" + plain(o.maxDiscount()));
    }

    private static String words(List<TargetView> targets, String none) {
        return targets.isEmpty() ? none : targets.stream().limit(2).map(TargetView::name).collect(Collectors.joining(", ")) + (targets.size() > 2 ? " and " + (targets.size() - 2) + " more" : "");
    }

    private static String plain(BigDecimal v) {
        return v.stripTrailingZeros().toPlainString();
    }

    private static String money(BigDecimal v) {
        return v == null ? null : v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
