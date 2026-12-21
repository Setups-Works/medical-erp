package com.setupsworks.meno.modules.subscription.api;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * The business choosing its own plan (PLT-14, /onboarding/plan). The caller (tenancy, which knows the edition the
 * business set up) passes the edition in; everything else comes from the token. Plan changes by MENO staff and by a
 * license key go through other paths; this one only starts or switches a trial.
 */
public interface PlanSelection {

    /** What the plan page shows: the current plan, the usage against it, the trial rule and the plans on offer. */
    Catalogue catalogue(String tenantEdition);

    /**
     * Starts a trial on {@code planId}, or moves a business that is still on a trial to another plan (the trial dates
     * stay). {@code version} is the subscription version the page read; null when the business has none yet.
     */
    Catalogue startTrial(UUID planId, Long version, String tenantEdition);

    @Schema(name = "SubscriptionCatalogue")
    record Catalogue(Current current, Usage usage, TrialPolicy trial, String edition, boolean canManage,
            List<PlanChoice> plans) {
    }

    /** The plan the business is on now. {@code daysLeft} is 0 once it has ended. */
    @Schema(name = "SubscriptionCurrent")
    record Current(UUID planId, String planCode, String planName, String edition, Integer maxUsers,
            Integer maxBranches, Integer maxDevices, Integer maxInvoicesPerMonth, List<String> features,
            boolean trial, LocalDate startsOn, LocalDate endsOn, long daysLeft, boolean ended, long version) {
    }

    @Schema(name = "SubscriptionUsage")
    record Usage(long users, long branches) {
    }

    @Schema(name = "SubscriptionTrialPolicy")
    record TrialPolicy(boolean enabled, int days) {
    }

    /**
     * One plan on sale. {@code selectable} is false with a {@code reason} when the business can't take it now (wrong
     * edition, more users or branches than it allows, or the business is already on a paid plan).
     */
    @Schema(name = "SubscriptionPlanChoice")
    record PlanChoice(UUID id, String code, String name, String edition, Integer maxUsers, Integer maxBranches,
            Integer maxDevices, Integer maxInvoicesPerMonth, List<String> features, int durationMonths,
            String listPrice, String currency, boolean current, boolean selectable, String reason) {
    }
}
