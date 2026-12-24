package com.setupsworks.marunthagam.modules.platform.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.platform.repository.AnalyticsStore;
import com.setupsworks.marunthagam.modules.platform.repository.AnalyticsStore.Tenant;
import com.setupsworks.marunthagam.modules.platform.repository.BusinessStore;
import com.setupsworks.marunthagam.security.PlatformAccess;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Super-admin analytics (DSH-09): businesses by plan, estimated recurring revenue, usage, and health. Read only; needs
 * platform.customer.view. Rules (builder's, confidence C, RESEARCHED_ANSWERS.md): revenue is an ESTIMATE from plan list
 * prices (list price / duration in months, per currency) for businesses on a paid plan that has not ended, because
 * payments and licence sale invoices (LIC-08) are not built; a trial earns nothing. Thresholds are
 * {@link AnalyticsProperties}.
 */
@Service
public class PlatformAnalyticsService {

    static final String VIEW = "platform.customer.view";

    @Schema(name = "PlatformPlanShare")
    public record PlanShare(String code, String name, long businesses, long trials) {
    }

    @Schema(name = "PlatformRevenue")
    public record Revenue(String currency, String monthly, String yearly, long payingBusinesses) {
    }

    @Schema(name = "PlatformTopBusiness")
    public record TopBusiness(UUID id, String name, String code, long invoicesMonth, long invoicesToday) {
    }

    @Schema(name = "PlatformUsage")
    public record Usage(long invoicesToday, long invoicesMonth, long devices, long nearLimit,
            List<TopBusiness> top) {
    }

    /** Each count is a number of businesses unless named otherwise. */
    @Schema(name = "PlatformHealth")
    public record Health(long suspended, long expired, long expiringSoon, long trialsEnding, long stuckInSetUp,
            long noPlan, long openSecurityAlerts, long openIncidents, long overdueFindings) {
    }

    @Schema(name = "PlatformAnalytics")
    public record Analytics(LocalDate date, long businesses, long trials, long paid, List<PlanShare> plans,
            long noPlan, List<Revenue> revenue, Usage usage, Health health) {
    }

    private final AnalyticsStore store;
    private final BusinessStore businesses;
    private final AnalyticsProperties props;
    private final PlatformAccess access;
    private final Clock clock;

    PlatformAnalyticsService(AnalyticsStore store, BusinessStore businesses, AnalyticsProperties props,
            PlatformAccess access, Clock clock) {
        this.store = store;
        this.businesses = businesses;
        this.props = props;
        this.access = access;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Analytics analytics() {
        access.require(VIEW);
        LocalDate today = LocalDate.now(clock);
        List<Tenant> all = store.tenants();
        long required = businesses.requiredSteps();
        return compute(all, store.health(), required, today, props);
    }

    static Analytics compute(List<Tenant> all, AnalyticsStore.Health h, long requiredSteps, LocalDate today,
            AnalyticsProperties props) {
        Map<String, long[]> plans = new LinkedHashMap<>();
        Map<String, String> names = new LinkedHashMap<>();
        Map<String, BigDecimal[]> revenue = new LinkedHashMap<>();
        Map<String, long[]> payers = new LinkedHashMap<>();
        long trials = 0, paid = 0, noPlan = 0, expired = 0, expiring = 0, trialsEnding = 0, stuck = 0, suspended = 0;
        long today_ = 0, month = 0, devices = 0, near = 0;
        for (Tenant t : all) {
            today_ += t.invoicesToday();
            month += t.invoicesMonth();
            devices += t.devices();
            if ("SUSPENDED".equals(t.status())) {
                suspended++;
            }
            if (t.createdAt().atZone(java.time.ZoneOffset.UTC).toLocalDate().plusDays(props.stuckDays()).isBefore(today)
                    && t.stepsDone() < requiredSteps) {
                stuck++;
            }
            if (t.planCode() == null) {
                noPlan++;
                continue;
            }
            long[] share = plans.computeIfAbsent(t.planCode(), k -> new long[2]);
            names.putIfAbsent(t.planCode(), t.planName());
            share[0]++;
            boolean ended = t.endsOn() != null && t.endsOn().isBefore(today);
            if (t.trial()) {
                trials++;
                share[1]++;
                if (ended) {
                    expired++;
                } else if (!t.endsOn().isAfter(today.plusDays(props.trialEndingDays()))) {
                    trialsEnding++;
                }
            } else {
                paid++;
                if (ended) {
                    expired++;
                } else {
                    if (!t.endsOn().isAfter(today.plusDays(props.expiringDays()))) {
                        expiring++;
                    }
                    BigDecimal monthly = t.durationMonths() > 0 && t.listPrice() != null
                            ? t.listPrice().divide(BigDecimal.valueOf(t.durationMonths()), 4, RoundingMode.HALF_UP)
                            : BigDecimal.ZERO;
                    BigDecimal[] sum = revenue.computeIfAbsent(t.currency(), k -> new BigDecimal[] { BigDecimal.ZERO });
                    sum[0] = sum[0].add(monthly);
                    payers.computeIfAbsent(t.currency(), k -> new long[1])[0]++;
                }
            }
            if (nearLimit(t, props.nearLimitPercent())) {
                near++;
            }
        }
        List<PlanShare> shares = new ArrayList<>();
        plans.forEach((code, v) -> shares.add(new PlanShare(code, names.get(code), v[0], v[1])));
        shares.sort(Comparator.comparingLong(PlanShare::businesses).reversed().thenComparing(PlanShare::code));
        List<Revenue> rev = new ArrayList<>();
        revenue.forEach((cur, v) -> rev.add(new Revenue(cur, v[0].setScale(2, RoundingMode.HALF_UP).toPlainString(),
                v[0].multiply(BigDecimal.valueOf(12)).setScale(2, RoundingMode.HALF_UP).toPlainString(), payers.get(cur)[0])));
        List<TopBusiness> top = all.stream().filter(t -> t.invoicesMonth() > 0)
                .sorted(Comparator.comparingLong(Tenant::invoicesMonth).reversed().thenComparing(Tenant::name))
                .limit(props.topBusinesses())
                .map(t -> new TopBusiness(t.id(), t.name(), t.code(), t.invoicesMonth(), t.invoicesToday())).toList();
        return new Analytics(today, all.size(), trials, paid, shares, noPlan, rev,
                new Usage(today_, month, devices, near, top),
                new Health(suspended, expired, expiring, trialsEnding, stuck, noPlan, h.openAlerts(),
                        h.openIncidents(), h.openFindings()));
    }

    /** At or past the share of any limit the plan sets (invoices this month, devices, users, branches). */
    static boolean nearLimit(Tenant t, int percent) {
        return over(t.invoicesMonth(), t.maxInvoices(), percent) || over(t.devices(), t.maxDevices(), percent)
                || over(t.users(), t.maxUsers(), percent) || over(t.branches(), t.maxBranches(), percent);
    }

    private static boolean over(long used, Integer limit, int percent) {
        return limit != null && limit > 0 && used * 100 >= (long) limit * percent;
    }
}
