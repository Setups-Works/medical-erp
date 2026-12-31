package com.setupsworks.marunthagam.modules.pricing.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.common.persistence.Uuids;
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
import com.setupsworks.marunthagam.modules.pricing.domain.SavedOffer;
import com.setupsworks.marunthagam.modules.pricing.domain.SavedOfferTarget;
import com.setupsworks.marunthagam.modules.pricing.dto.request.OfferRequest;
import com.setupsworks.marunthagam.modules.pricing.dto.response.OfferOptionsResponse;
import com.setupsworks.marunthagam.modules.pricing.dto.response.OfferOptionsResponse.Choice;
import com.setupsworks.marunthagam.modules.pricing.dto.response.OfferPageResponse;
import com.setupsworks.marunthagam.modules.pricing.dto.response.OfferResponse;
import com.setupsworks.marunthagam.modules.pricing.dto.response.OfferUsageResponse;
import com.setupsworks.marunthagam.modules.pricing.mapper.OfferMapper;
import com.setupsworks.marunthagam.modules.pricing.mapper.TwoDecimals;
import com.setupsworks.marunthagam.modules.pricing.repository.OfferUseRepository;
import com.setupsworks.marunthagam.modules.pricing.repository.OfferUseRepository.UsageLine;
import com.setupsworks.marunthagam.modules.pricing.repository.OfferUseRepository.Uses;
import com.setupsworks.marunthagam.modules.pricing.repository.PricingNameRepository;
import com.setupsworks.marunthagam.modules.pricing.repository.PricingNameRepository.Label;
import com.setupsworks.marunthagam.modules.pricing.repository.SavedOfferRepository;
import com.setupsworks.marunthagam.modules.pricing.repository.SavedOfferTargetRepository;
import com.setupsworks.marunthagam.modules.pricing.service.OfferReader.Saved;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Offers and coupons (CRM-05, PRC-15) for /crm/offers: list, add, change, switch off, usage. Never deleted. A change counts from the next bill; posted
 * bills keep what they gave. A person who doesn't work at every branch can only keep offers of their own branches.
 * The controller checks the permission.
 */
@Service
public class OfferService {

    private static final String MANAGE = "pricing.offer.manage";
    private static final String CODE_INDEX = "ux_offer_coupon";
    private static final String KEY = "offer_pkey";
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final Pattern MONEY = Pattern.compile("^\\d{1,9}(\\.\\d{1,2})?$");
    private static final Pattern CODE = Pattern.compile("^[A-Z0-9-]{3,20}$");
    private static final int MAX_TARGETS = 200;

    private final SavedOfferRepository offers;
    private final SavedOfferTargetRepository targets;
    private final OfferUseRepository uses;
    private final PricingNameRepository names;
    private final OfferReader reader;
    private final OfferMapper mapper;
    private final CatalogFacade catalog;
    private final CustomerSegments segments;
    private final BranchDirectory branches;
    private final BranchAccess access;
    private final SettingsFacade settings;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    OfferService(SavedOfferRepository offers, SavedOfferTargetRepository targets, OfferUseRepository uses,
            PricingNameRepository names, OfferReader reader, OfferMapper mapper, CatalogFacade catalog,
            CustomerSegments segments, BranchDirectory branches, BranchAccess access, SettingsFacade settings,
            PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.offers = offers;
        this.targets = targets;
        this.uses = uses;
        this.names = names;
        this.reader = reader;
        this.mapper = mapper;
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
    public OfferPageResponse list(String q, String state, Boolean coupon, boolean flash, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String wanted = state == null || state.isBlank() || state.equalsIgnoreCase("ALL") ? "ALL"
                : choice(State.class, state, "PRICING_OFFER_STATE_INVALID", "state", "Choose a state from the list.").name();
        String pattern = q == null || q.isBlank() ? "%" : SearchText.contains(q.strip());
        String code = coupon == null ? "ANY" : coupon ? "WITH" : "WITHOUT";
        LocalDateTime now = now();
        long total = offers.countMatching(tenantId, pattern, wanted, code, flash, now.toLocalDate(), now);
        List<SavedOffer> found = offers.findMatching(tenantId, pattern, wanted, code, flash, now.toLocalDate(), now,
                (long) page * size, size);
        return new OfferPageResponse(responses(tenantId, reader.withTargets(tenantId, found)), page, size, total,
                (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public OfferResponse get(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        return response(tenantId, offers.findByTenantIdAndId(tenantId, id).orElseThrow(OfferService::notFound));
    }

    @Transactional(readOnly = true)
    public OfferOptionsResponse options() {
        UUID tenantId = TenantContext.requireTenantId();
        Set<UUID> mine = mine(tenantId);
        List<BranchDirectory.BranchSummary> all = branches.branches(tenantId);
        return new OfferOptionsResponse(all.stream().filter(b -> mine.contains(b.id())).map(b -> new Choice(b.id(), b.name())).toList(), mine.size() == all.size(),
                segments.all(tenantId).stream().filter(CustomerSegments.SegmentRef::active).map(s -> new Choice(s.id(), s.name())).toList(),
                names.activeCategories(tenantId).stream().map(c -> new Choice(c.getId(), c.getName())).toList(), settings.flag("pricing.offers_on_prescription_items"));
    }

    /** What offers gave between two days at the branches this person works at. */
    @Transactional(readOnly = true)
    public OfferUsageResponse usage(LocalDate from, LocalDate to) {
        LocalDate end = to == null ? today() : to;
        LocalDate start = from == null ? end.withDayOfMonth(1) : from;
        if (start.isAfter(end)) {
            throw bad("PRICING_DATES_INVALID", "from", "The start date must be on or before the end date.");
        }
        UUID tenantId = TenantContext.requireTenantId();
        Set<UUID> mine = mine(tenantId);
        List<UsageLine> lines = mine.isEmpty() ? List.of() : uses.usage(tenantId, mine, start, end);
        return new OfferUsageResponse(start, end, lines.stream().map(mapper::toLine).toList(),
                TwoDecimals.text(lines.stream().map(UsageLine::getDiscount).reduce(BigDecimal.ZERO, BigDecimal::add)));
    }

    // ------------------------------------------------------------------ writes

    /** The id comes from the screen, so a repeat after a lost answer is the same offer. */
    @Transactional
    public OfferResponse add(OfferRequest in) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID id = in.id() == null ? Uuids.v7() : in.id();
        SavedOffer earlier = offers.findByTenantIdAndId(tenantId, id).orElse(null);
        if (earlier != null) {
            return response(tenantId, earlier);
        }
        Offer o = check(tenantId, id, in, null);
        OfferResponse made = response(tenantId, save(tenantId, new SavedOffer(tenantId, o, userId(), clock.instant()), o));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.OFFER, id, "Added the offer " + o.name()).after(made));
        return made;
    }

    @Transactional
    public OfferResponse change(UUID id, OfferRequest in, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        SavedOffer saved = offers.findForUpdate(tenantId, id).orElseThrow(OfferService::notFound);
        Saved before = reader.withTargets(tenantId, saved);
        requireBranch(tenantId, before.offer().branchId());
        Offer o = check(tenantId, id, in, before.offer());
        if (saved.getVersion() != version) {
            throw PricingErrors.versionConflict();
        }
        OfferResponse old = responses(tenantId, List.of(before)).getFirst();
        saved.change(o, userId(), clock.instant());
        OfferResponse now = response(tenantId, save(tenantId, saved, o));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.OFFER, id, (o.active() ? "Changed the offer " : "Switched off the offer ") + o.name()).before(old).after(now));
        return now;
    }

    /** The offer and, as a whole, what it is for. Writes at once, so a code that is taken is answered here. */
    private SavedOffer save(UUID tenantId, SavedOffer offer, Offer values) {
        SavedOffer saved;
        try {
            saved = offers.saveAndFlush(offer);
        } catch (DataIntegrityViolationException e) {
            if (PricingErrors.brokeRule(e, CODE_INDEX)) {
                throw new MarunthagamException(ErrorKind.CONFLICT, "PRICING_OFFER_CODE_TAKEN", "Another active offer already has this code.").setProperty("field", "couponCode");
            }
            if (PricingErrors.brokeRule(e, KEY)) {
                throw new MarunthagamException(ErrorKind.CONFLICT, "PRICING_OFFER_ID_USED", "This offer couldn't be saved. Close the form and try again.");
            }
            throw e;
        }
        targets.deleteOfOffer(tenantId, saved.getId());
        targets.saveAllAndFlush(values.targets().stream().map(t -> new SavedOfferTarget(tenantId, saved.getId(), t)).toList());
        return saved;
    }

    // ------------------------------------------------------------------ rules

    private Offer check(UUID tenantId, UUID id, OfferRequest in, Offer before) {
        String name = in.name() == null ? "" : in.name().strip();
        if (name.isEmpty() || name.length() > 100 || name.chars().anyMatch(Character::isISOControl)) {
            throw bad("PRICING_OFFER_NAME_INVALID", "name", "Enter a name, up to 100 characters.");
        }
        Kind kind = choice(Kind.class, in.kind(), "PRICING_OFFER_KIND_INVALID", "kind", "Choose the kind of offer.");
        if (before != null && before.kind() != kind) {
            throw bad("PRICING_OFFER_KIND_FIXED", "kind", "The kind of an offer can't change. Switch this one off and add another.");
        }
        if (before == null || !Objects.equals(before.branchId(), in.branchId())) {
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
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "PRICING_OFFER_SEGMENT_NOT_FOUND", "This customer segment doesn't exist or is switched off.").setProperty("field", "segmentId");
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
                whole(in.maxUses(), 1, 1_000_000, "maxUses"), whole(in.maxUsesPerCustomer(), 1, 1000, "maxUsesPerCustomer"), in.active(), targets(tenantId, kind, in.targets(), before));
    }

    private List<Target> targets(UUID tenantId, Kind kind, List<OfferRequest.Target> wanted, Offer before) {
        List<OfferRequest.Target> in = kind == Kind.BILL || wanted == null ? List.of() : wanted;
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
                : before.targets().stream().map(OfferService::idOf).collect(Collectors.toSet());
        List<Target> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Set<UUID> categories = in.stream().anyMatch(t -> "CATEGORY".equals(t.type()))
                ? names.activeCategories(tenantId).stream().map(Label::getId).collect(Collectors.toSet()) : Set.of();
        for (int i = 0; i < in.size(); i++) {
            OfferRequest.Target t = in.get(i);
            String at = "targets[" + i + "]";
            boolean reward = kind == Kind.BUY_GET && Boolean.TRUE.equals(t.reward());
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
                throw new MarunthagamException(ErrorKind.NOT_FOUND, "PRICING_OFFER_TARGET_NOT_FOUND", "This medicine, category or manufacturer doesn't exist or is switched off.").setProperty("field", at);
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
            throw new MarunthagamException(ErrorKind.FORBIDDEN, "PRICING_OFFER_BRANCH_DENIED", branchId == null ? "Only someone who works at every branch can keep an offer for all branches. Choose a branch."
                    : "Choose one of the branches you work at.").setProperty("field", "branchId");
        }
    }

    private Set<UUID> mine(UUID tenantId) {
        return access.usable(tenantId, TenantContext.userId().orElseThrow(), branches.branches(tenantId).stream().map(BranchDirectory.BranchSummary::id).toList());
    }

    private static MarunthagamException notFound() {
        return PricingErrors.notFound("PRICING_OFFER_NOT_FOUND", "This offer doesn't exist.");
    }

    private static UUID userId() {
        return TenantContext.userId().orElse(null);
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
        return PricingErrors.invalid(code, message, field);
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock.withZone(INDIA));
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(INDIA));
    }

    // ------------------------------------------------------------------ views

    private OfferResponse response(UUID tenantId, SavedOffer offer) {
        return responses(tenantId, List.of(reader.withTargets(tenantId, offer))).getFirst();
    }

    private List<OfferResponse> responses(UUID tenantId, List<Saved> found) {
        if (found.isEmpty()) {
            return List.of();
        }
        Map<UUID, String> named = targetNames(tenantId, found);
        Map<UUID, Uses> used = uses.countUses(tenantId, found.stream().map(s -> s.offer().id()).toList()).stream()
                .collect(Collectors.toMap(Uses::getOfferId, u -> u));
        Map<UUID, String> branchNames = branches.branches(tenantId).stream().collect(Collectors.toMap(BranchDirectory.BranchSummary::id, BranchDirectory.BranchSummary::name));
        Map<UUID, String> segmentNames = segments.all(tenantId).stream().collect(Collectors.toMap(CustomerSegments.SegmentRef::id, CustomerSegments.SegmentRef::name));
        Set<UUID> mine = mine(tenantId);
        boolean manage = permissions.has(MANAGE);
        LocalDateTime now = now();
        return found.stream().map(s -> {
            Offer o = s.offer();
            List<OfferResponse.Target> what = o.targets().stream()
                    .map(t -> mapper.toTarget(t, typeOf(t), idOf(t), named.get(idOf(t)))).toList();
            Uses u = used.get(o.id());
            return mapper.toResponse(o, what, o.branchId() == null ? null : branchNames.get(o.branchId()),
                    o.segmentId() == null ? null : segmentNames.get(o.segmentId()), OfferRules.state(o, now).name(),
                    u == null ? 0 : u.getBills(), TwoDecimals.text(u == null ? BigDecimal.ZERO : u.getDiscount()), summary(o, what),
                    manage && (o.branchId() == null ? mine.size() == branchNames.size() : mine.contains(o.branchId())), s.version());
        }).toList();
    }

    private Map<UUID, String> targetNames(UUID tenantId, List<Saved> found) {
        List<Target> all = found.stream().flatMap(s -> s.offer().targets().stream()).toList();
        Map<UUID, String> out = new HashMap<>();
        names.items(tenantId, ids(all, Target::itemId)).forEach((id, item) -> out.put(id, item.getName()));
        out.putAll(names.categories(tenantId, ids(all, Target::categoryId)));
        out.putAll(names.manufacturers(tenantId, ids(all, Target::manufacturerId)));
        return out;
    }

    private static List<UUID> ids(List<Target> targets, Function<Target, UUID> id) {
        return targets.stream().map(id).filter(Objects::nonNull).distinct().toList();
    }

    private static UUID idOf(Target t) {
        return t.itemId() != null ? t.itemId() : t.categoryId() != null ? t.categoryId() : t.manufacturerId();
    }

    private static String typeOf(Target t) {
        return t.itemId() != null ? "ITEM" : t.categoryId() != null ? "CATEGORY" : "MANUFACTURER";
    }

    /** "Buy 2, get 1 free on Vitamins", "10% off the bill from ₹500". */
    private static String summary(Offer o, List<OfferResponse.Target> targets) {
        String off = o.benefit() == Benefit.AMOUNT ? "₹" + plain(o.value()) + " off" : plain(o.value()) + "% off";
        String on = words(targets.stream().filter(t -> !t.reward()).toList(), "any medicine");
        String text = switch (o.kind()) {
            case BILL -> off + " the bill";
            case ITEM -> off + (o.benefit() == Benefit.AMOUNT ? " each pack of " : " ") + on + (o.minQty() == null ? "" : ", from " + o.minQty() + " packs");
            case BUY_GET -> "Buy " + o.buyQty() + " of " + on + ", get " + o.getQty() + (targets.stream().anyMatch(OfferResponse.Target::reward)
                    ? " of " + words(targets.stream().filter(OfferResponse.Target::reward).toList(), "") : " more") + (o.value().compareTo(BigDecimal.valueOf(100)) == 0 ? " free" : " at " + off);
            case COMBO -> off + " " + targets.stream().map(t -> t.qty() + " " + t.name()).collect(Collectors.joining(" + "));
            case FLASH -> targets.stream().limit(2).map(t -> t.name() + " at ₹" + t.price()).collect(Collectors.joining(", ")) + (targets.size() > 2 ? " and " + (targets.size() - 2) + " more" : "");
        };
        return text + (o.nearExpiryDays() == null ? "" : ", expiring within " + o.nearExpiryDays() + " days") + (o.minBill() == null ? "" : ", bills from ₹" + plain(o.minBill()))
                + (o.maxDiscount() == null ? "" : ", at most ₹" + plain(o.maxDiscount()));
    }

    private static String words(List<OfferResponse.Target> targets, String none) {
        return targets.isEmpty() ? none : targets.stream().limit(2).map(OfferResponse.Target::name).collect(Collectors.joining(", ")) + (targets.size() > 2 ? " and " + (targets.size() - 2) + " more" : "");
    }

    private static String plain(BigDecimal v) {
        return v.stripTrailingZeros().toPlainString();
    }
}
