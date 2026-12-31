package com.setupsworks.marunthagam.modules.subscription.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.subscription.api.PlanSelection;
import com.setupsworks.marunthagam.modules.subscription.repository.PlanStore;
import com.setupsworks.marunthagam.modules.subscription.repository.PlanStore.PlanRow;
import com.setupsworks.marunthagam.modules.subscription.repository.SubscriptionStore;
import com.setupsworks.marunthagam.modules.subscription.repository.SubscriptionStore.Row;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A business choosing its own plan (PLT-14): it sees the plans on sale and starts a trial on one, or moves to another
 * plan while it is still on a trial. The plan table and the subscription write are platform data, so the work runs in
 * the system scope (like license activation) with every statement keyed by the tenant of the verified token, never by
 * anything in the request.
 *
 * <p>Rules this task set itself (researched, decided by the AI; confidence C, in RESEARCHED_ANSWERS.md):
 * <ul>
 * <li>Only a plan on sale today (switched on and inside its dates), whose edition is the business's own edition or
 * BOTH (ONBOARDING.md step 12: the edition chosen in step 3 must match the plan).</li>
 * <li>A business with no plan starts a trial of {@code meno.subscription.trial.days} days. While on a trial it may
 * switch plan; the trial dates stay, so switching never extends the trial. A business on a paid plan (a license key
 * or Marunthagam staff set it) can't change it here: 409 SUBSCRIPTION_ALREADY_ACTIVE.</li>
 * <li>A plan with a limit below what the business already uses (active users, branches) is refused, so the business is
 * never put over a limit it can't fix.</li>
 * <li>Choosing the plan already held is answered with the current state and changes nothing.</li>
 * <li>Expiry, grace and restricted mode (LIC-06) are not enforced yet: {@code ended} is shown, nothing is blocked.</li>
 * </ul>
 */
@Service
public class PlanSelectionService implements PlanSelection {

    public static final String VIEW = "subscription.plan.view";
    public static final String MANAGE = "subscription.plan.manage";

    private final PlanStore plans;
    private final SubscriptionStore subscriptions;
    private final NamedParameterJdbcTemplate jdbc;
    private final SubscriptionProperties properties;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;
    private final TransactionTemplate tx;

    PlanSelectionService(PlanStore plans, SubscriptionStore subscriptions, NamedParameterJdbcTemplate jdbc,
            SubscriptionProperties properties, PermissionChecker permissions, AuditRecorder audit, Clock clock,
            PlatformTransactionManager transactionManager) {
        this.plans = plans;
        this.subscriptions = subscriptions;
        this.jdbc = jdbc;
        this.properties = properties;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
    }

    @Override
    public Catalogue catalogue(String tenantEdition) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return TenantContext.callAsSystem(() -> tx.execute(s -> view(tenantId, tenantEdition)));
    }

    @Override
    public Catalogue startTrial(UUID planId, Long version, String tenantEdition) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (planId == null) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SUBSCRIPTION_PLAN_REQUIRED", "Choose a plan.")
                    .setProperty("field", "planId");
        }
        return TenantContext.callAsSystem(() -> tx.execute(s -> start(tenantId, userId, planId, version, tenantEdition)));
    }

    // ------------------------------------------------------------------ one transaction each

    private Catalogue start(UUID tenantId, UUID userId, UUID planId, Long version, String edition) {
        // One writer per business: two taps on "Start trial" at once are made to run one after the other.
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(:k, 0))",
                new MapSqlParameterSource("k", "plan-selection:" + tenantId), rs -> null);
        PlanRow plan = plans.find(planId).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "SUBSCRIPTION_PLAN_NOT_FOUND", "This plan doesn't exist."));
        LocalDate today = LocalDate.now(clock);
        Row existing = subscriptions.find(tenantId).orElse(null);
        if (existing != null && existing.planId().equals(planId)) {
            return view(tenantId, edition);
        }
        if (existing != null && !existing.trial()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SUBSCRIPTION_ALREADY_ACTIVE",
                    "Your business already has a plan. Contact Marunthagam to change it.");
        }
        if (!properties.enabled() && existing == null) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SUBSCRIPTION_TRIAL_DISABLED",
                    "Free trials are not on offer right now. Enter a license key or contact Marunthagam.");
        }
        if (!onSale(plan, today)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SUBSCRIPTION_PLAN_NOT_ON_SALE",
                    "This plan isn't on sale today. Choose another plan.");
        }
        if (!editionFits(plan, edition)) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SUBSCRIPTION_EDITION_MISMATCH",
                    "This plan is for " + label(plan.edition()) + " businesses. Your business is set up as "
                            + label(edition) + ".").setProperty("field", "planId");
        }
        Usage usage = usage();
        String over = overLimit(plan, usage);
        if (over != null) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SUBSCRIPTION_USAGE_OVER_LIMIT", over)
                    .setProperty("field", "planId");
        }
        if (existing != null && version == null) {
            throw new MarunthagamException(HttpStatus.PRECONDITION_REQUIRED, "COMMON_PRECONDITION_REQUIRED",
                    "Reload the page and try again.");
        }
        if (existing != null && version != existing.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        LocalDate starts = existing == null ? today : existing.startsOn();
        LocalDate ends = existing == null ? today.plusDays(properties.days()) : existing.endsOn();
        Row next = new Row(existing == null ? Uuids.v7() : existing.id(), tenantId, plan.id(), plan.code(),
                plan.name(), plan.edition(), plan.maxUsers(), plan.maxBranches(), plan.maxDevices(),
                plan.maxInvoicesPerMonth(), plan.features(), plan.graceDays(), true, starts, ends,
                existing == null ? -1 : existing.version());
        if (existing == null) {
            subscriptions.insert(next, userId, clock.instant());
        } else if (!subscriptions.update(next, userId, clock.instant())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("planCode", plan.code());
        after.put("trial", true);
        after.put("startsOn", starts.toString());
        after.put("endsOn", ends.toString());
        AuditEvent event = AuditEvent.of(existing == null ? AuditAction.CREATE : AuditAction.UPDATE,
                AuditEntity.SUBSCRIPTION, next.id(),
                existing == null ? "Started a trial on plan " + plan.code()
                        : "Moved the trial from plan " + existing.planCode() + " to " + plan.code());
        audit.record(existing == null ? event.after(after)
                : event.before(Map.of("planCode", existing.planCode())).after(after));
        return view(tenantId, edition);
    }

    private Catalogue view(UUID tenantId, String edition) {
        LocalDate today = LocalDate.now(clock);
        Row r = subscriptions.find(tenantId).orElse(null);
        Usage usage = usage();
        Current current = r == null ? null : new Current(r.planId(), r.planCode(), r.planName(), r.edition(),
                r.maxUsers(), r.maxBranches(), r.maxDevices(), r.maxInvoicesPerMonth(), r.features(), r.trial(),
                r.startsOn(), r.endsOn(), Math.max(0, ChronoUnit.DAYS.between(today, r.endsOn())),
                today.isAfter(r.endsOn()), r.version());
        boolean paid = r != null && !r.trial();
        List<PlanChoice> choices = new ArrayList<>();
        for (PlanRow p : plans.all()) {
            boolean isCurrent = r != null && r.planId().equals(p.id());
            if (!onSale(p, today) && !isCurrent) {
                continue;
            }
            String reason = null;
            if (isCurrent) {
                reason = "This is your plan.";
            } else if (paid) {
                reason = "Your business already has a plan. Contact Marunthagam to change it.";
            } else if (!properties.enabled() && r == null) {
                reason = "Free trials are not on offer right now.";
            } else if (!editionFits(p, edition)) {
                reason = "For " + label(p.edition()) + " businesses only.";
            } else {
                reason = overLimit(p, usage);
            }
            choices.add(new PlanChoice(p.id(), p.code(), p.name(), p.edition(), p.maxUsers(), p.maxBranches(),
                    p.maxDevices(), p.maxInvoicesPerMonth(), p.features(), p.durationMonths(), money(p.listPrice()),
                    p.currency(), isCurrent, reason == null, reason));
        }
        return new Catalogue(current, usage, meters(r, usage), new TrialPolicy(properties.enabled(), properties.days()), edition,
                permissions.has(MANAGE), choices);
    }

    private Usage usage() {
        return jdbc.query("select users, branches, devices, invoices_this_month from subscription_usage()",
                (rs, i) -> new Usage(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4))).stream().findFirst()
                .orElse(new Usage(0, 0, 0, 0));
    }

    /**
     * The usage bars. Users and branches are stopped at the limit by {@code EntitlementService}; devices and invoices a
     * month only warn: a counter must never refuse a sale, and a bill made offline reaches the server later (builder's
     * rule, confidence C, RESEARCHED_ANSWERS.md).
     */
    private List<Meter> meters(Row r, Usage u) {
        Integer users = r == null ? null : r.maxUsers();
        Integer branches = r == null ? null : r.maxBranches();
        Integer devices = r == null ? null : r.maxDevices();
        Integer invoices = r == null ? null : r.maxInvoicesPerMonth();
        return List.of(meter("USERS", u.users(), users, true), meter("BRANCHES", u.branches(), branches, true),
                meter("DEVICES", u.devices(), devices, false), meter("INVOICES", u.invoicesThisMonth(), invoices, false));
    }

    private Meter meter(String key, long used, Integer limit, boolean enforced) {
        String level = "OK";
        if (limit != null) {
            if (used >= limit) {
                level = "REACHED";
            } else if (used * 100 >= (long) limit * properties.warnPercent()) {
                level = "WARN";
            }
        }
        return new Meter(key, used, limit, level, enforced);
    }

    private static String overLimit(PlanRow p, Usage u) {
        if (p.maxUsers() != null && u.users() > p.maxUsers()) {
            return "Your business has " + u.users() + " active users; this plan allows " + p.maxUsers() + ".";
        }
        if (p.maxBranches() != null && u.branches() > p.maxBranches()) {
            return "Your business has " + u.branches() + " branches; this plan allows " + p.maxBranches() + ".";
        }
        return null;
    }

    private static boolean editionFits(PlanRow p, String edition) {
        return "BOTH".equals(p.edition()) || p.edition().equals(edition);
    }

    private static boolean onSale(PlanRow p, LocalDate today) {
        return p.active() && !today.isBefore(p.validFrom()) && (p.validTo() == null || !today.isAfter(p.validTo()));
    }

    private static String label(String edition) {
        return switch (edition) {
            case "RETAIL" -> "Retail";
            case "WHOLESALE" -> "Wholesale";
            default -> "Retail and Wholesale";
        };
    }

    private static String money(BigDecimal v) {
        return v.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
    }
}
