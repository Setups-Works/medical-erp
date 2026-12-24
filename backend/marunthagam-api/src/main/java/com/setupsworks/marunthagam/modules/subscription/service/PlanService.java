package com.setupsworks.marunthagam.modules.subscription.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.platform.api.PlatformChangeLog;
import com.setupsworks.marunthagam.modules.subscription.repository.PlanStore;
import com.setupsworks.marunthagam.modules.subscription.repository.PlanStore.PlanRow;
import com.setupsworks.marunthagam.security.PlatformAccess;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The plan catalogue (LIC-01): Marunthagam staff keep plans as data. A plan is never deleted, only switched off, and its code
 * never changes. Every change goes to {@code platform_change}; edits are optimistic (If-Match = version).
 */
@Service
public class PlanService {

    public static final String MANAGE = "platform.plan.manage";

    private static final Pattern CODE = Pattern.compile("^[A-Z][A-Z0-9_]{2,39}$");
    private static final Pattern FEATURE = Pattern.compile("^[A-Z][A-Z0-9_]{1,49}$");
    private static final Pattern PRICE = Pattern.compile("^\\d{1,10}(\\.\\d{1,2})?$");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");
    private static final Pattern CURRENCY = Pattern.compile("^[A-Z]{3}$");
    private static final List<String> EDITIONS = List.of("RETAIL", "WHOLESALE", "BOTH");

    private final PlanStore store;
    private final PlatformAccess access;
    private final PlatformChangeLog changes;
    private final Clock clock;

    PlanService(PlanStore store, PlatformAccess access, PlatformChangeLog changes, Clock clock) {
        this.store = store;
        this.access = access;
        this.changes = changes;
        this.clock = clock;
    }

    public record Plan(UUID id, String code, String name, String edition, Integer maxUsers, Integer maxBranches,
            Integer maxDevices, Integer maxInvoicesPerMonth, List<String> features, int durationMonths, int graceDays,
            String listPrice, String currency, boolean active, LocalDate validFrom, LocalDate validTo, long version) {
    }

    public record Plans(List<Plan> items) {
    }

    public record PlanInput(String code, String name, String edition, Integer maxUsers, Integer maxBranches,
            Integer maxDevices, Integer maxInvoicesPerMonth, List<String> features, Integer durationMonths,
            Integer graceDays, String listPrice, String currency, boolean active, LocalDate validFrom,
            LocalDate validTo) {
    }

    @Transactional(readOnly = true)
    public Plans list() {
        access.require(MANAGE);
        return new Plans(store.all().stream().map(PlanService::view).toList());
    }

    @Transactional
    public Plan create(PlanInput in) {
        access.require(MANAGE);
        String code = text(in.code());
        if (!CODE.matcher(code).matches()) {
            throw bad("SUBSCRIPTION_PLAN_CODE_INVALID",
                    "Use 3 to 40 capital letters, digits or underscores, starting with a letter.");
        }
        PlanRow plan = checked(Uuids.v7(), code, in, 0);
        if (!store.insert(plan, access.requireUserId(), clock.instant())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SUBSCRIPTION_PLAN_EXISTS",
                    "A plan with this code already exists.");
        }
        changes.record("PLAN_CREATE", code, "Added plan " + code + " at " + plan.currency() + " " + money(plan));
        return view(require(plan.id()));
    }

    @Transactional
    public Plan update(UUID id, PlanInput in, long version) {
        access.require(MANAGE);
        PlanRow before = require(id);
        PlanRow next = checked(id, before.code(), in, version);
        if (!store.update(next, access.requireUserId(), clock.instant())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        changes.record("PLAN_UPDATE", before.code(), "Changed plan " + before.code() + ": price " + money(before)
                + " to " + money(next) + ", " + (next.active() ? "on" : "off"));
        return view(require(id));
    }

    private PlanRow require(UUID id) {
        return store.find(id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "SUBSCRIPTION_PLAN_NOT_FOUND",
                "This plan doesn't exist."));
    }

    private static PlanRow checked(UUID id, String code, PlanInput in, long version) {
        String name = text(in.name()).replaceAll("\\s+", " ");
        if (name.isEmpty() || name.length() > 100 || CONTROL.matcher(name).find()) {
            throw bad("SUBSCRIPTION_PLAN_NAME_INVALID", "Enter a name of up to 100 characters.");
        }
        if (in.edition() == null || !EDITIONS.contains(in.edition())) {
            throw bad("SUBSCRIPTION_PLAN_EDITION_INVALID", "Choose Retail, Wholesale or both.");
        }
        limit(in.maxUsers(), 1_000_000, "users");
        limit(in.maxBranches(), 1_000_000, "branches");
        limit(in.maxDevices(), 1_000_000, "devices");
        limit(in.maxInvoicesPerMonth(), 10_000_000, "invoices a month");
        List<String> features = in.features() == null ? List.of()
                : in.features().stream().map(PlanService::text).filter(f -> !f.isEmpty()).distinct().sorted().toList();
        if (features.size() > 30 || !features.stream().allMatch(f -> FEATURE.matcher(f).matches())) {
            throw bad("SUBSCRIPTION_PLAN_FEATURES_INVALID",
                    "Use up to 30 feature codes of capital letters, digits or underscores.");
        }
        if (in.durationMonths() == null || in.durationMonths() < 1 || in.durationMonths() > 120) {
            throw bad("SUBSCRIPTION_PLAN_DURATION_INVALID", "Enter a duration from 1 to 120 months.");
        }
        if (in.graceDays() == null || in.graceDays() < 0 || in.graceDays() > 365) {
            throw bad("SUBSCRIPTION_PLAN_GRACE_INVALID", "Enter grace days from 0 to 365.");
        }
        String price = text(in.listPrice());
        if (!PRICE.matcher(price).matches()) {
            throw bad("SUBSCRIPTION_PLAN_PRICE_INVALID", "Enter a price with up to 2 decimals.");
        }
        String currency = text(in.currency()).isEmpty() ? "INR" : text(in.currency());
        if (!CURRENCY.matcher(currency).matches()) {
            throw bad("SUBSCRIPTION_PLAN_CURRENCY_INVALID", "Use a 3-letter currency code.");
        }
        if (in.validFrom() == null) {
            throw bad("SUBSCRIPTION_PLAN_DATES_INVALID", "Enter the date the plan starts.");
        }
        if (in.validTo() != null && in.validTo().isBefore(in.validFrom())) {
            throw bad("SUBSCRIPTION_PLAN_DATES_INVALID", "The end date can't be before the start date.");
        }
        return new PlanRow(id, code, name, in.edition(), in.maxUsers(), in.maxBranches(), in.maxDevices(),
                in.maxInvoicesPerMonth(), features, in.durationMonths(), in.graceDays(), new BigDecimal(price),
                currency, in.active(), in.validFrom(), in.validTo(), version);
    }

    private static void limit(Integer value, int max, String what) {
        if (value != null && (value < 1 || value > max)) {
            throw bad("SUBSCRIPTION_PLAN_LIMIT_INVALID",
                    "Enter a limit of 1 or more for " + what + ", or leave it empty for no limit.");
        }
    }

    private static String text(String s) {
        return s == null ? "" : s.trim();
    }

    private static String money(PlanRow p) {
        return p.listPrice().setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static Plan view(PlanRow p) {
        return new Plan(p.id(), p.code(), p.name(), p.edition(), p.maxUsers(), p.maxBranches(), p.maxDevices(),
                p.maxInvoicesPerMonth(), p.features(), p.durationMonths(), p.graceDays(), money(p), p.currency(),
                p.active(), p.validFrom(), p.validTo(), p.version());
    }

    private static MarunthagamException bad(String code, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message);
    }
}
