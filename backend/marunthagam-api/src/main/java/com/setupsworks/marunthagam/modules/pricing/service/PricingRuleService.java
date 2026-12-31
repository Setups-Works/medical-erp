package com.setupsworks.marunthagam.modules.pricing.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.pricing.api.PriceRules;
import com.setupsworks.marunthagam.modules.pricing.domain.CompanyDiscount;
import com.setupsworks.marunthagam.modules.pricing.domain.FreeQtyRules;
import com.setupsworks.marunthagam.modules.pricing.domain.PriceList;
import com.setupsworks.marunthagam.modules.pricing.domain.PriceRule;
import com.setupsworks.marunthagam.modules.pricing.domain.PriceRuleMaths;
import com.setupsworks.marunthagam.modules.pricing.dto.request.CreateCompanyDiscountRequest;
import com.setupsworks.marunthagam.modules.pricing.dto.request.CreatePriceRuleRequest;
import com.setupsworks.marunthagam.modules.pricing.dto.request.UpdateCompanyDiscountRequest;
import com.setupsworks.marunthagam.modules.pricing.dto.request.UpdatePriceRuleRequest;
import com.setupsworks.marunthagam.modules.pricing.dto.response.CompanyDiscountPageResponse;
import com.setupsworks.marunthagam.modules.pricing.dto.response.CompanyDiscountResponse;
import com.setupsworks.marunthagam.modules.pricing.dto.response.PriceRulePageResponse;
import com.setupsworks.marunthagam.modules.pricing.dto.response.PriceRuleResponse;
import com.setupsworks.marunthagam.modules.pricing.mapper.PricingRuleMapper;
import com.setupsworks.marunthagam.modules.pricing.repository.CompanyDiscountRepository;
import com.setupsworks.marunthagam.modules.pricing.repository.PriceListRepository;
import com.setupsworks.marunthagam.modules.pricing.repository.PriceRuleRepository;
import com.setupsworks.marunthagam.modules.pricing.repository.PricingNameRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Margin-based selling price rules (PRC-03) and company-wise discounts (PRC-11), for /wholesale/pricing. The controller checks the
 * permission; changes are audited and nothing is deleted (switched off). A rule belongs to a price list and applies to all medicines, one manufacturer's
 * or one medicine (the most specific wins; an explicit list rate always wins over a rule): MRP less a percent (PTR = MRP - 20%) or cost plus a percent, never
 * above the MRP. A company discount is a percent for a manufacturer's medicines, for every customer or for the customers on one price list, between dates; two
 * active rules of one manufacturer and list may not overlap in dates. They are defaults that fill a new sales order line; nothing posted is changed. Builder's rules, confidence C.
 */
@Service
public class PricingRuleService implements PriceRules {

    private static final Pattern PCT = Pattern.compile("^\\d{1,4}(\\.\\d{1,4})?$");
    private static final Pattern DISCOUNT = Pattern.compile("^(100(\\.0{1,2})?|\\d{1,2}(\\.\\d{1,2})?)$");
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private static final String SCOPE_INDEX = "ux_price_rule_scope";
    private static final String ALL = "ALL";
    /** Stands for "no list" where a query needs a value. */
    private static final UUID NONE = new UUID(0, 0);

    private final PriceRuleRepository rules;
    private final CompanyDiscountRepository discounts;
    private final PriceListRepository lists;
    private final PricingNameRepository names;
    private final PricingRuleMapper mapper;
    private final CatalogFacade catalog;
    private final AuditRecorder audit;
    private final Clock clock;

    PricingRuleService(PriceRuleRepository rules, CompanyDiscountRepository discounts, PriceListRepository lists,
            PricingNameRepository names, PricingRuleMapper mapper, CatalogFacade catalog, AuditRecorder audit, Clock clock) {
        this.rules = rules;
        this.discounts = discounts;
        this.lists = lists;
        this.names = names;
        this.mapper = mapper;
        this.catalog = catalog;
        this.audit = audit;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ price rules

    @Transactional(readOnly = true)
    public PriceRulePageResponse rules(UUID priceListId, String status, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String wanted = status(status);
        boolean anyList = priceListId == null;
        UUID listId = anyList ? NONE : priceListId;
        long total = rules.countMatching(tenantId, anyList, listId, wanted);
        List<PriceRule> found = rules.findMatching(tenantId, anyList, listId, wanted, (long) page * size, size);
        return new PriceRulePageResponse(ruleResponses(tenantId, found), page, size, total, pages(total, size));
    }

    @Transactional
    public PriceRuleResponse addRule(CreatePriceRuleRequest request) {
        UUID tenantId = TenantContext.requireTenantId();
        if (request.priceListId() == null || !lists.existsByTenantIdAndId(tenantId, request.priceListId())) {
            throw PricingErrors.priceListNotFound().setProperty("field", "priceListId");
        }
        String scope = request.scopeType() == null ? "" : request.scopeType().trim().toUpperCase(Locale.ROOT);
        UUID scopeId = request.scopeId();
        switch (scope) {
            case ALL -> scopeId = null;
            case "MANUFACTURER" -> requireManufacturer(scopeId, "scopeId");
            case "ITEM" -> {
                if (scopeId == null || catalog.findItem(scopeId).isEmpty()) {
                    throw PricingErrors.itemNotFound().setProperty("field", "scopeId");
                }
            }
            default -> throw PricingErrors.invalid("PRICING_RULE_SCOPE_INVALID",
                    "Choose all medicines, a manufacturer or one medicine.", "scopeType");
        }
        String kind = kind(request.kind());
        BigDecimal pct = pct(kind, request.pct());
        PriceRule rule = save(new PriceRule(tenantId, request.priceListId(), scope, scopeId, kind, pct, userId(),
                clock.instant()));
        PriceRuleResponse made = ruleResponses(tenantId, List.of(rule)).getFirst();
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.PRICE_RULE, rule.getId(),
                "Added a price rule on " + made.priceListName() + ": " + made.description()));
        return made;
    }

    @Transactional
    public PriceRuleResponse updateRule(UUID id, UpdatePriceRuleRequest request, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        PriceRule rule = rules.findForUpdate(tenantId, id)
                .orElseThrow(() -> PricingErrors.notFound("PRICING_RULE_NOT_FOUND", "This rule doesn't exist."));
        String kind = kind(request.kind());
        BigDecimal pct = pct(kind, request.pct());
        if (rule.getVersion() != version) {
            throw PricingErrors.versionConflict();
        }
        rule.change(kind, pct, request.active(), userId(), clock.instant());
        PriceRuleResponse after = ruleResponses(tenantId, List.of(save(rule))).getFirst();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PRICE_RULE, id, "Changed a price rule on "
                + after.priceListName() + ": " + after.description() + (after.active() ? "" : " (switched off)")));
        return after;
    }

    /** Writes at once, so a second active rule of the same scope is answered here. */
    private PriceRule save(PriceRule rule) {
        try {
            return rules.saveAndFlush(rule);
        } catch (DataIntegrityViolationException e) {
            if (PricingErrors.brokeRule(e, SCOPE_INDEX)) {
                throw new MarunthagamException(ErrorKind.CONFLICT, "PRICING_RULE_DUPLICATE",
                        "This price list already has an active rule for that. Change it instead.");
            }
            throw e;
        }
    }

    // ------------------------------------------------------------------ company-wise discounts

    @Transactional(readOnly = true)
    public CompanyDiscountPageResponse discounts(String status, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String wanted = status(status);
        long total = discounts.countMatching(tenantId, wanted);
        List<CompanyDiscount> found = discounts.findMatching(tenantId, wanted, (long) page * size, size);
        return new CompanyDiscountPageResponse(discountResponses(tenantId, found), page, size, total, pages(total, size));
    }

    @Transactional
    public CompanyDiscountResponse addDiscount(CreateCompanyDiscountRequest request) {
        UUID tenantId = TenantContext.requireTenantId();
        requireManufacturer(request.manufacturerId(), "manufacturerId");
        if (request.priceListId() != null && !lists.existsByTenantIdAndId(tenantId, request.priceListId())) {
            throw PricingErrors.priceListNotFound().setProperty("field", "priceListId");
        }
        BigDecimal pct = discountPct(request.discountPct());
        LocalDate from = request.validFrom() == null ? LocalDate.now(clock.withZone(INDIA)) : request.validFrom();
        period(from, request.validTo());
        requireNoOverlap(tenantId, request.manufacturerId(), request.priceListId(), from, request.validTo(), null);
        CompanyDiscount discount = discounts.saveAndFlush(new CompanyDiscount(tenantId, request.manufacturerId(),
                request.priceListId(), pct, from, request.validTo(), userId(), clock.instant()));
        CompanyDiscountResponse made = discountResponses(tenantId, List.of(discount)).getFirst();
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.COMPANY_DISCOUNT, discount.getId(),
                "Added a " + made.discountPct() + "% discount on " + made.manufacturerName()
                        + (made.priceListName() == null ? "" : " for " + made.priceListName())));
        return made;
    }

    @Transactional
    public CompanyDiscountResponse updateDiscount(UUID id, UpdateCompanyDiscountRequest request, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        CompanyDiscount discount = discounts.findForUpdate(tenantId, id).orElseThrow(
                () -> PricingErrors.notFound("PRICING_COMPANY_DISCOUNT_NOT_FOUND", "This discount doesn't exist."));
        BigDecimal pct = discountPct(request.discountPct());
        LocalDate from = request.validFrom() == null ? discount.getValidFrom() : request.validFrom();
        period(from, request.validTo());
        if (request.active()) {
            requireNoOverlap(tenantId, discount.getManufacturerId(), discount.getPriceListId(), from, request.validTo(), id);
        }
        if (discount.getVersion() != version) {
            throw PricingErrors.versionConflict();
        }
        discount.change(pct, from, request.validTo(), request.active(), userId(), clock.instant());
        CompanyDiscountResponse after = discountResponses(tenantId, List.of(discounts.saveAndFlush(discount))).getFirst();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.COMPANY_DISCOUNT, id, "Changed the discount on "
                + after.manufacturerName() + " to " + after.discountPct() + "%" + (after.active() ? "" : " (switched off)")));
        return after;
    }

    /** No two active discounts of a manufacturer for the same list, or both for everyone, on one day. */
    private void requireNoOverlap(UUID tenantId, UUID manufacturerId, UUID listId, LocalDate from, LocalDate to,
            UUID exceptId) {
        boolean taken = discounts.findActive(tenantId, manufacturerId).stream()
                .anyMatch(d -> !d.getId().equals(exceptId) && Objects.equals(d.getPriceListId(), listId)
                        && FreeQtyRules.datesOverlap(from, to, d.getValidFrom(), d.getValidTo()));
        if (taken) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "PRICING_COMPANY_DISCOUNT_OVERLAP",
                    "There is already a discount for this manufacturer and rate level in those dates.");
        }
    }

    // ------------------------------------------------------------------ for callers that price a line (pricing.api.PriceRules)

    @Override
    @Transactional(readOnly = true)
    public Optional<RuleRate> ruleRate(UUID tenantId, UUID priceListId, UUID itemId, UUID manufacturerId, BigDecimal mrp,
            BigDecimal cost) {
        List<PriceRule> covering = rules.findActive(tenantId, priceListId).stream()
                .filter(r -> r.covers(itemId, manufacturerId))
                .sorted(Comparator.comparingInt((PriceRule r) -> PriceRuleMaths.specificity(r.getScopeType())).reversed())
                .toList();
        for (PriceRule r : covering) {
            Optional<BigDecimal> rate = PriceRuleMaths.rate(r.getKind(), r.getPct(), mrp, cost);
            if (rate.isPresent()) {
                return Optional.of(new RuleRate(r.getId(), r.describe(scopeNames(tenantId, List.of(r)).get(r.getScopeId())),
                        rate.get()));
            }
        }
        return Optional.empty();
    }

    /** The discount for the list first, else the one for everyone; the newest start of either. */
    @Override
    @Transactional(readOnly = true)
    public Optional<BigDecimal> companyDiscountPct(UUID tenantId, UUID priceListId, UUID manufacturerId, LocalDate on) {
        if (manufacturerId == null) {
            return Optional.empty();
        }
        List<CompanyDiscount> running = discounts.findActive(tenantId, manufacturerId).stream().filter(d -> d.runsOn(on))
                .toList();
        return running.stream().filter(d -> d.getPriceListId() != null && d.getPriceListId().equals(priceListId)).findFirst()
                .or(() -> running.stream().filter(d -> d.getPriceListId() == null).findFirst())
                .map(CompanyDiscount::getDiscountPct);
    }

    // ------------------------------------------------------------------ helpers

    private List<PriceRuleResponse> ruleResponses(UUID tenantId, List<PriceRule> found) {
        if (found.isEmpty()) {
            return List.of();
        }
        Map<UUID, String> listNames = listNames(tenantId);
        Map<UUID, String> scopeNames = scopeNames(tenantId, found);
        return found.stream().map(r -> {
            String scopeName = r.getScopeId() == null ? null : scopeNames.get(r.getScopeId());
            return mapper.toResponse(r, listNames.get(r.getPriceListId()), scopeName, r.describe(scopeName));
        }).toList();
    }

    private List<CompanyDiscountResponse> discountResponses(UUID tenantId, List<CompanyDiscount> found) {
        if (found.isEmpty()) {
            return List.of();
        }
        Map<UUID, String> listNames = listNames(tenantId);
        Map<UUID, String> makers = names.manufacturers(tenantId,
                found.stream().map(CompanyDiscount::getManufacturerId).distinct().toList());
        return found.stream().map(d -> mapper.toResponse(d, makers.get(d.getManufacturerId()),
                d.getPriceListId() == null ? null : listNames.get(d.getPriceListId()))).toList();
    }

    private Map<UUID, String> listNames(UUID tenantId) {
        return lists.findInOrder(tenantId).stream().collect(Collectors.toMap(PriceList::getId, PriceList::getName));
    }

    /** The medicines' and manufacturers' names, by id. It may be asked for null. */
    private Map<UUID, String> scopeNames(UUID tenantId, List<PriceRule> found) {
        Map<UUID, String> out = new HashMap<>(names.manufacturers(tenantId, scopes(found, "MANUFACTURER")));
        names.items(tenantId, scopes(found, "ITEM")).forEach((id, item) -> out.put(id, item.getName()));
        return out;
    }

    private static List<UUID> scopes(List<PriceRule> found, String scopeType) {
        return found.stream().filter(r -> scopeType.equals(r.getScopeType())).map(PriceRule::getScopeId).distinct().toList();
    }

    private void requireManufacturer(UUID id, String field) {
        if (id == null || catalog.manufacturerName(id).isEmpty()) {
            throw PricingErrors.notFound("PRICING_MANUFACTURER_NOT_FOUND", "This manufacturer doesn't exist.")
                    .setProperty("field", field);
        }
    }

    private static UUID userId() {
        return TenantContext.userId().orElse(null);
    }

    private static int pages(long total, int size) {
        return (int) ((total + size - 1) / size);
    }

    /** ACTIVE, INACTIVE or ALL, which is also what nothing means. */
    private static String status(String text) {
        String s = text == null || text.isBlank() ? ALL : text.trim().toUpperCase(Locale.ROOT);
        return switch (s) {
            case ALL, "ACTIVE", "INACTIVE" -> s;
            default -> throw new MarunthagamException(ErrorKind.INVALID, "PRICING_STATUS_INVALID",
                    "Status must be ACTIVE, INACTIVE or ALL.");
        };
    }

    private static String kind(String text) {
        String k = text == null ? "" : text.trim().toUpperCase(Locale.ROOT);
        if (!k.equals(PriceRuleMaths.MRP_LESS_PCT) && !k.equals(PriceRuleMaths.COST_PLUS_PCT)) {
            throw new MarunthagamException(ErrorKind.INVALID, "PRICING_RULE_KIND_INVALID", "Choose MRP less a percent, or cost plus a percent.").setProperty("field", "kind");
        }
        return k;
    }

    private static BigDecimal pct(String kind, String text) {
        BigDecimal v = text != null && PCT.matcher(text.trim()).matches() ? new BigDecimal(text.trim()) : null;
        BigDecimal max = PriceRuleMaths.MRP_LESS_PCT.equals(kind) ? new BigDecimal("99.9999") : new BigDecimal("1000");
        if (v == null || v.compareTo(max) > 0) {
            throw new MarunthagamException(ErrorKind.INVALID, "PRICING_RULE_PCT_INVALID",
                    PriceRuleMaths.MRP_LESS_PCT.equals(kind) ? "Enter the percent below the MRP, 0 up to 99.9999." : "Enter the mark-up percent, 0 up to 1000.").setProperty("field", "pct");
        }
        return v.setScale(4, RoundingMode.HALF_UP);
    }

    private static BigDecimal discountPct(String text) {
        BigDecimal v = text != null && DISCOUNT.matcher(text.trim()).matches() ? new BigDecimal(text.trim()) : null;
        if (v == null || v.signum() <= 0) {
            throw new MarunthagamException(ErrorKind.INVALID, "PRICING_DISCOUNT_INVALID", "Enter a discount above 0 up to 100, with up to 2 decimals.").setProperty("field", "discountPct");
        }
        return v.setScale(2, RoundingMode.HALF_UP);
    }

    private static void period(LocalDate from, LocalDate to) {
        if (to != null && to.isBefore(from)) {
            throw new MarunthagamException(ErrorKind.INVALID, "PRICING_DATES_INVALID", "The end date can't be before the start date.").setProperty("field", "validTo");
        }
    }
}
