package com.setupsworks.marunthagam.modules.subscription.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.platform.api.PlatformChangeLog;
import com.setupsworks.marunthagam.modules.subscription.repository.PlanStore;
import com.setupsworks.marunthagam.modules.subscription.repository.PlanStore.PlanRow;
import com.setupsworks.marunthagam.modules.subscription.repository.SubscriptionStore;
import com.setupsworks.marunthagam.modules.subscription.repository.SubscriptionStore.Row;
import com.setupsworks.marunthagam.security.PlatformAccess;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The plan a business is on (PLT-14), set by Marunthagam staff. The plan's edition, limits, features and grace days are
 * copied onto the subscription, so changing the plan later never changes a sale already made. No expiry lifecycle
 * runs yet: grace, restricted mode and renewal (LIC-06, LIC-10) wait for confirmed rules. Every change goes to
 * {@code platform_change}; edits are optimistic (If-Match = version).
 */
@Service
public class SubscriptionAdminService {

    public static final String MANAGE = "platform.customer.manage";
    public static final String VIEW = "platform.customer.view";

    public record Subscription(UUID id, UUID planId, String planCode, String planName, String edition, Integer maxUsers,
            Integer maxBranches, Integer maxDevices, Integer maxInvoicesPerMonth, List<String> features, int graceDays,
            boolean trial, LocalDate startsOn, LocalDate endsOn, long version) {
    }

    public record Usage(long users, long branches) {
    }

    /** A plan staff may choose today (switched on and inside its sale dates). */
    public record PlanOption(UUID id, String code, String name, String edition) {
    }

    /**
     * {@code subscription} is null while the business has no plan (then nothing is limited); {@code planOptions} are
     * the plans on sale today, so the console needs no access to the whole catalogue.
     */
    public record BusinessSubscription(Subscription subscription, Usage usage, List<PlanOption> planOptions) {
    }

    public record Assign(UUID planId, LocalDate startsOn, LocalDate endsOn, boolean trial) {
    }

    private final SubscriptionStore store;
    private final PlanStore plans;
    private final PlatformAccess access;
    private final PlatformChangeLog changes;
    private final Clock clock;

    SubscriptionAdminService(SubscriptionStore store, PlanStore plans, PlatformAccess access,
            PlatformChangeLog changes, Clock clock) {
        this.store = store;
        this.plans = plans;
        this.access = access;
        this.changes = changes;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public BusinessSubscription get(UUID tenantId) {
        access.require(VIEW);
        requireTenant(tenantId);
        return view(tenantId);
    }

    /** Puts the business on a plan, or moves it to another; {@code version} is the current one (ignored the first time). */
    @Transactional
    public BusinessSubscription assign(UUID tenantId, Assign in, Long version) {
        access.require(MANAGE);
        String name = requireTenant(tenantId);
        if (in.planId() == null) {
            throw bad("SUBSCRIPTION_PLAN_REQUIRED", "Choose a plan.");
        }
        PlanRow plan = plans.find(in.planId()).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "SUBSCRIPTION_PLAN_NOT_FOUND", "This plan doesn't exist."));
        LocalDate today = LocalDate.now(clock);
        LocalDate starts = in.startsOn() == null ? today : in.startsOn();
        if (!onSale(plan, today)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SUBSCRIPTION_PLAN_NOT_ON_SALE",
                    "This plan isn't on sale today. Choose another plan.");
        }
        if (in.trial() && in.endsOn() == null) {
            throw bad("SUBSCRIPTION_DATES_INVALID", "Enter the date the trial ends.");
        }
        LocalDate ends = in.endsOn() == null ? starts.plusMonths(plan.durationMonths()) : in.endsOn();
        if (ends.isBefore(starts)) {
            throw bad("SUBSCRIPTION_DATES_INVALID", "The end date can't be before the start date.");
        }
        Row existing = store.find(tenantId).orElse(null);
        Row next = new Row(existing == null ? Uuids.v7() : existing.id(), tenantId, plan.id(), plan.code(),
                plan.name(), plan.edition(), plan.maxUsers(), plan.maxBranches(), plan.maxDevices(),
                plan.maxInvoicesPerMonth(), plan.features(), plan.graceDays(), in.trial(), starts, ends,
                version == null ? -1 : version);
        if (existing == null) {
            store.insert(next, access.requireUserId(), clock.instant());
        } else if (!store.update(next, access.requireUserId(), clock.instant())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        changes.record(existing == null ? "SUBSCRIPTION_SET" : "SUBSCRIPTION_CHANGE", tenantId.toString(),
                (existing == null ? "Put " : "Moved ") + name + (existing == null ? "" : " from " + existing.planCode())
                        + " on plan " + plan.code() + (in.trial() ? " (trial)" : "") + ", " + starts + " to " + ends);
        return view(tenantId);
    }

    private BusinessSubscription view(UUID tenantId) {
        Row r = store.find(tenantId).orElse(null);
        SubscriptionStore.Usage u = store.usage(tenantId);
        return new BusinessSubscription(r == null ? null : new Subscription(r.id(), r.planId(), r.planCode(),
                r.planName(), r.edition(), r.maxUsers(), r.maxBranches(), r.maxDevices(), r.maxInvoicesPerMonth(),
                r.features(), r.graceDays(), r.trial(), r.startsOn(), r.endsOn(), r.version()),
                new Usage(u.users(), u.branches()), plans.all().stream().filter(p -> onSale(p, LocalDate.now(clock)))
                        .map(p -> new PlanOption(p.id(), p.code(), p.name(), p.edition())).toList());
    }

    private static boolean onSale(PlanRow p, LocalDate today) {
        return p.active() && !today.isBefore(p.validFrom()) && (p.validTo() == null || !today.isAfter(p.validTo()));
    }

    private String requireTenant(UUID tenantId) {
        return store.tenantName(tenantId).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PLATFORM_TENANT_NOT_FOUND", "This business doesn't exist."));
    }

    private static MarunthagamException bad(String code, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message);
    }
}
