package com.setupsworks.marunthagam.modules.pricing.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.pricing.api.PriceRules;
import com.setupsworks.marunthagam.modules.pricing.domain.PriceRuleMaths;
import com.setupsworks.marunthagam.modules.pricing.repository.PricingRuleStore;
import com.setupsworks.marunthagam.modules.pricing.repository.PricingRuleStore.Discount;
import com.setupsworks.marunthagam.modules.pricing.repository.PricingRuleStore.Rule;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Margin-based selling price rules (PRC-03) and company-wise discounts (PRC-11), for /wholesale/pricing. Reading needs {@code pricing.rule.view}, changing
 * {@code pricing.rule.manage}; both are audited and never deleted (switched off). A rule belongs to a price list and applies to all medicines, one manufacturer's
 * or one medicine (the most specific wins; an explicit list rate always wins over a rule): MRP less a percent (PTR = MRP - 20%) or cost plus a percent, never
 * above the MRP. A company discount is a percent for a manufacturer's medicines, for every customer or for the customers on one price list, between dates; two
 * active rules of one manufacturer and list may not overlap in dates. They are defaults that fill a new sales order line; nothing posted is changed. Builder's rules, confidence C.
 */
@Service
public class PricingRuleService implements PriceRules {

    public static final String VIEW = "pricing.rule.view";
    public static final String MANAGE = "pricing.rule.manage";
    private static final Pattern PCT = Pattern.compile("^\\d{1,4}(\\.\\d{1,4})?$");
    private static final Pattern DISCOUNT = Pattern.compile("^(100(\\.0{1,2})?|\\d{1,2}(\\.\\d{1,2})?)$");
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    @Schema(name = "PriceRule")
    public record RuleView(UUID id, UUID priceListId, String priceListName, String scopeType, UUID scopeId, String scopeName, String kind, String description, String pct, boolean active, long version) {
    }

    @Schema(name = "PriceRulePage")
    public record RulePage(List<RuleView> items, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "CompanyDiscount")
    public record DiscountView(UUID id, UUID manufacturerId, String manufacturerName, UUID priceListId, String priceListName, String discountPct, LocalDate validFrom, LocalDate validTo, boolean active, long version) {
    }

    @Schema(name = "CompanyDiscountPage")
    public record DiscountPage(List<DiscountView> items, int page, int size, long totalItems, int totalPages) {
    }

    public record NewRule(UUID priceListId, String scopeType, UUID scopeId, String kind, String pct) {
    }

    public record NewDiscount(UUID manufacturerId, UUID priceListId, String discountPct, LocalDate validFrom, LocalDate validTo) {
    }

    private final PricingRuleStore store;
    private final CatalogFacade catalog;
    private final AuditRecorder audit;
    private final PermissionChecker permissions;
    private final Clock clock;

    PricingRuleService(PricingRuleStore store, CatalogFacade catalog, AuditRecorder audit, PermissionChecker permissions, Clock clock) {
        this.store = store;
        this.catalog = catalog;
        this.audit = audit;
        this.permissions = permissions;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ price rules

    @Transactional(readOnly = true)
    public RulePage rules(UUID priceListId, String status, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Boolean active = active(status);
        long total = store.countRules(tenantId, priceListId, active);
        long offset = (long) page * size;
        List<RuleView> rows = offset >= total ? List.of() : store.rules(tenantId, priceListId, active, (int) offset, size).stream().map(PricingRuleService::view).toList();
        return new RulePage(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional
    public RuleView addRule(NewRule cmd) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (cmd.priceListId() == null || !store.listExists(tenantId, cmd.priceListId())) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "PRICING_PRICE_LIST_NOT_FOUND", "This price list doesn't exist.").setProperty("field", "priceListId");
        }
        String scope = cmd.scopeType() == null ? "" : cmd.scopeType().trim().toUpperCase(Locale.ROOT);
        UUID scopeId = cmd.scopeId();
        switch (scope) {
            case "ALL" -> scopeId = null;
            case "MANUFACTURER" -> {
                if (scopeId == null || catalog.manufacturerName(scopeId).isEmpty()) {
                    throw new MarunthagamException(HttpStatus.NOT_FOUND, "PRICING_MANUFACTURER_NOT_FOUND", "This manufacturer doesn't exist.").setProperty("field", "scopeId");
                }
            }
            case "ITEM" -> {
                if (scopeId == null || catalog.findItem(scopeId).isEmpty()) {
                    throw new MarunthagamException(HttpStatus.NOT_FOUND, "PRICING_ITEM_NOT_FOUND", "This medicine doesn't exist.").setProperty("field", "scopeId");
                }
            }
            default -> throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PRICING_RULE_SCOPE_INVALID", "Choose all medicines, a manufacturer or one medicine.").setProperty("field", "scopeType");
        }
        String kind = kind(cmd.kind());
        BigDecimal pct = pct(kind, cmd.pct());
        UUID id = Uuids.v7();
        try {
            store.insertRule(tenantId, id, cmd.priceListId(), scope, scopeId, kind, pct, TenantContext.userId().orElse(null), clock.instant());
        } catch (DuplicateKeyException e) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PRICING_RULE_DUPLICATE", "This price list already has an active rule for that. Change it instead.");
        }
        RuleView made = view(store.findRule(tenantId, id).orElseThrow());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.PRICE_RULE, id, "Added a price rule on " + made.priceListName() + ": " + made.description()));
        return made;
    }

    @Transactional
    public RuleView updateRule(UUID id, String kindText, String pctText, boolean active, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Rule before = store.findRule(tenantId, id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "PRICING_RULE_NOT_FOUND", "This rule doesn't exist."));
        String kind = kind(kindText);
        BigDecimal pct = pct(kind, pctText);
        long version = Versions.fromIfMatch(ifMatch);
        try {
            if (!store.updateRule(tenantId, id, kind, pct, active, version, TenantContext.userId().orElse(null), clock.instant())) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
            }
        } catch (DuplicateKeyException e) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PRICING_RULE_DUPLICATE", "This price list already has an active rule for that. Change it instead.");
        }
        RuleView after = view(store.findRule(tenantId, id).orElseThrow());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PRICE_RULE, id, "Changed a price rule on " + before.priceListName() + ": " + after.description() + (active ? "" : " (switched off)")));
        return after;
    }

    // ------------------------------------------------------------------ company-wise discounts

    @Transactional(readOnly = true)
    public DiscountPage discounts(String status, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Boolean active = active(status);
        long total = store.countDiscounts(tenantId, active);
        long offset = (long) page * size;
        List<DiscountView> rows = offset >= total ? List.of() : store.discounts(tenantId, active, (int) offset, size).stream().map(PricingRuleService::view).toList();
        return new DiscountPage(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional
    public DiscountView addDiscount(NewDiscount cmd) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (cmd.manufacturerId() == null || catalog.manufacturerName(cmd.manufacturerId()).isEmpty()) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "PRICING_MANUFACTURER_NOT_FOUND", "This manufacturer doesn't exist.").setProperty("field", "manufacturerId");
        }
        if (cmd.priceListId() != null && !store.listExists(tenantId, cmd.priceListId())) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "PRICING_PRICE_LIST_NOT_FOUND", "This price list doesn't exist.").setProperty("field", "priceListId");
        }
        BigDecimal pct = discountPct(cmd.discountPct());
        LocalDate from = cmd.validFrom() == null ? LocalDate.now(clock.withZone(INDIA)) : cmd.validFrom();
        period(from, cmd.validTo());
        if (store.overlaps(tenantId, cmd.manufacturerId(), cmd.priceListId(), from, cmd.validTo(), null)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PRICING_COMPANY_DISCOUNT_OVERLAP", "There is already a discount for this manufacturer and rate level in those dates.");
        }
        UUID id = Uuids.v7();
        store.insertDiscount(tenantId, id, cmd.manufacturerId(), cmd.priceListId(), pct, from, cmd.validTo(), TenantContext.userId().orElse(null), clock.instant());
        DiscountView made = view(store.findDiscount(tenantId, id).orElseThrow());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.COMPANY_DISCOUNT, id, "Added a " + made.discountPct() + "% discount on " + made.manufacturerName() + (made.priceListName() == null ? "" : " for " + made.priceListName())));
        return made;
    }

    @Transactional
    public DiscountView updateDiscount(UUID id, String discountPct, LocalDate validFrom, LocalDate validTo, boolean active, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Discount before = store.findDiscount(tenantId, id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "PRICING_COMPANY_DISCOUNT_NOT_FOUND", "This discount doesn't exist."));
        BigDecimal pct = discountPct(discountPct);
        LocalDate from = validFrom == null ? before.validFrom() : validFrom;
        period(from, validTo);
        if (active && store.overlaps(tenantId, before.manufacturerId(), before.priceListId(), from, validTo, id)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PRICING_COMPANY_DISCOUNT_OVERLAP", "There is already a discount for this manufacturer and rate level in those dates.");
        }
        if (!store.updateDiscount(tenantId, id, pct, from, validTo, active, Versions.fromIfMatch(ifMatch), TenantContext.userId().orElse(null), clock.instant())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
        }
        DiscountView after = view(store.findDiscount(tenantId, id).orElseThrow());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.COMPANY_DISCOUNT, id, "Changed the discount on " + after.manufacturerName() + " to " + after.discountPct() + "%" + (active ? "" : " (switched off)")));
        return after;
    }

    // ------------------------------------------------------------------ for callers that price a line (pricing.api.PriceRules)

    @Override
    @Transactional(readOnly = true)
    public Optional<RuleRate> ruleRate(UUID tenantId, UUID priceListId, UUID itemId, UUID manufacturerId, BigDecimal mrp, BigDecimal cost) {
        return store.activeRules(tenantId, priceListId).stream()
                .filter(r -> "ALL".equals(r.scopeType()) || ("ITEM".equals(r.scopeType()) && r.scopeId().equals(itemId)) || ("MANUFACTURER".equals(r.scopeType()) && r.scopeId().equals(manufacturerId)))
                .sorted(Comparator.comparingInt((Rule r) -> PriceRuleMaths.specificity(r.scopeType())).reversed())
                .map(r -> PriceRuleMaths.rate(r.kind(), r.pct(), mrp, cost).map(rate -> new RuleRate(r.id(), describe(r), rate)))
                .flatMap(Optional::stream).findFirst();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<BigDecimal> companyDiscountPct(UUID tenantId, UUID priceListId, UUID manufacturerId, LocalDate on) {
        return manufacturerId == null ? Optional.empty() : store.lookupDiscount(tenantId, manufacturerId, priceListId, on);
    }

    // ------------------------------------------------------------------ helpers

    private static RuleView view(Rule r) {
        return new RuleView(r.id(), r.priceListId(), r.priceListName(), r.scopeType(), r.scopeId(), r.scopeName(), r.kind(), describe(r), plain(r.pct()), r.active(), r.version());
    }

    private static DiscountView view(Discount d) {
        return new DiscountView(d.id(), d.manufacturerId(), d.manufacturerName(), d.priceListId(), d.priceListName(), d.pct().setScale(2, RoundingMode.HALF_UP).toPlainString(), d.validFrom(), d.validTo(), d.active(), d.version());
    }

    /** "MRP less 20%" or "Cost plus 12%", for the screen and the audit trail. */
    private static String describe(Rule r) {
        return (PriceRuleMaths.MRP_LESS_PCT.equals(r.kind()) ? "MRP less " : "Cost plus ") + plain(r.pct()) + "%" + (r.scopeName() == null ? "" : " for " + r.scopeName());
    }

    private static String plain(BigDecimal v) {
        return v.stripTrailingZeros().toPlainString();
    }

    private static Boolean active(String status) {
        if (status == null || status.isBlank() || status.equalsIgnoreCase("ALL")) {
            return null;
        }
        return switch (status.trim().toUpperCase(Locale.ROOT)) {
            case "ACTIVE" -> true;
            case "INACTIVE" -> false;
            default -> throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PRICING_STATUS_INVALID", "Status must be ACTIVE, INACTIVE or ALL.");
        };
    }

    private static String kind(String text) {
        String k = text == null ? "" : text.trim().toUpperCase(Locale.ROOT);
        if (!k.equals(PriceRuleMaths.MRP_LESS_PCT) && !k.equals(PriceRuleMaths.COST_PLUS_PCT)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PRICING_RULE_KIND_INVALID", "Choose MRP less a percent, or cost plus a percent.").setProperty("field", "kind");
        }
        return k;
    }

    private static BigDecimal pct(String kind, String text) {
        BigDecimal v = text != null && PCT.matcher(text.trim()).matches() ? new BigDecimal(text.trim()) : null;
        BigDecimal max = PriceRuleMaths.MRP_LESS_PCT.equals(kind) ? new BigDecimal("99.9999") : new BigDecimal("1000");
        if (v == null || v.compareTo(max) > 0) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PRICING_RULE_PCT_INVALID",
                    PriceRuleMaths.MRP_LESS_PCT.equals(kind) ? "Enter the percent below the MRP, 0 up to 99.9999." : "Enter the mark-up percent, 0 up to 1000.").setProperty("field", "pct");
        }
        return v.setScale(4, RoundingMode.HALF_UP);
    }

    private static BigDecimal discountPct(String text) {
        BigDecimal v = text != null && DISCOUNT.matcher(text.trim()).matches() ? new BigDecimal(text.trim()) : null;
        if (v == null || v.signum() <= 0) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PRICING_DISCOUNT_INVALID", "Enter a discount above 0 up to 100, with up to 2 decimals.").setProperty("field", "discountPct");
        }
        return v.setScale(2, RoundingMode.HALF_UP);
    }

    private static void period(LocalDate from, LocalDate to) {
        if (to != null && to.isBefore(from)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PRICING_DATES_INVALID", "The end date can't be before the start date.").setProperty("field", "validTo");
        }
    }
}
