package com.setupsworks.marunthagam.modules.assistant.service;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.integrations.api.LlmClient;
import com.setupsworks.marunthagam.modules.subscription.api.EntitlementGuard;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * AIA-08 / AIA-10: the owner reads the notice, accepts it and switches the assistant on; chooses whether party names may be sent and
 * how many questions a person may ask a day (never more than the plan allows), and sees what was used. Every change is audited. A new
 * version of the notice turns the assistant off until it is accepted again.
 */
@Service
@EnableConfigurationProperties(AssistantProperties.class)
public class AssistantSettingsService {

    public static final String MANAGE = "assistant.settings.manage";

    /** What the assistant needs to know about the business's choice. */
    record Policy(boolean enabled, boolean sendPartyNames, int dailyQuota) {
    }

    @Schema(name = "AssistantUserUsage")
    public record UserUsage(String name, long questions, long tokensIn, long tokensOut) {
    }

    @Schema(name = "AssistantUsage")
    public record Usage(long questionsToday, long questionsThisMonth, long tokensIn, long tokensOut, List<UserUsage> byUser) {
    }

    @Schema(name = "AssistantSettings")
    public record View(boolean enabled, String noticeVersion, String notice, boolean noticeAccepted, Instant consentAt, String consentBy, boolean sendPartyNames,
            Integer dailyQuota, int planQuota, int effectiveQuota, int perMinute, boolean providerReady, String model, Long version, Usage usage) {
    }

    @Schema(name = "AssistantSettingsRequest")
    public record Change(boolean enabled, String acceptNoticeVersion, boolean sendPartyNames, Integer dailyQuota) {
    }

    private record Row(boolean enabled, String consentVersion, UUID consentBy, Instant consentAt, boolean sendPartyNames, Integer dailyQuota, long version) {
    }

    private final JdbcTemplate jdbc;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final EntitlementGuard entitlements;
    private final LlmClient llm;
    private final AssistantProperties properties;
    private final Clock clock;

    AssistantSettingsService(JdbcTemplate jdbc, PermissionChecker permissions, AuditRecorder audit, EntitlementGuard entitlements, LlmClient llm,
            AssistantProperties properties, Clock clock) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.audit = audit;
        this.entitlements = entitlements;
        this.llm = llm;
        this.properties = properties;
        this.clock = clock;
    }

    private String[] notice() {
        return jdbc.query("select version, body from ai_notice order by added_at desc, version desc limit 1", (rs, i) -> new String[] { rs.getString(1), rs.getString(2) }).getFirst();
    }

    private Row row(UUID tenantId) {
        return jdbc.query("select enabled, consent_version, consent_by, consent_at, send_party_names, daily_quota, version from ai_setting where tenant_id = ?",
                (rs, i) -> new Row(rs.getBoolean(1), rs.getString(2), rs.getObject(3, UUID.class), rs.getTimestamp(4) == null ? null : rs.getTimestamp(4).toInstant(), rs.getBoolean(5),
                        rs.getObject(6) == null ? null : rs.getInt(6), rs.getLong(7)), tenantId).stream().findFirst().orElse(null);
    }

    /** The highest quota among the plan features the business has, else the configured default. */
    private int planQuota() {
        int best = 0;
        for (var tier : jdbc.query("select feature, daily_per_user from ai_plan_quota", (rs, i) -> new Object[] { rs.getString(1), rs.getInt(2) })) {
            try {
                entitlements.requireFeature((String) tier[0]);
                if (hasPlan()) {
                    best = Math.max(best, (int) tier[1]);
                }
            } catch (MarunthagamException notInPlan) {
                // Not part of this business's plan.
            }
        }
        return best == 0 ? properties.defaultDailyQuota() : best;
    }

    /** {@code requireFeature} passes for a business with no plan to enforce (trial); only an actual plan raises the quota. */
    private boolean hasPlan() {
        try {
            entitlements.requireFeature("assistant-no-such-feature");
            return false;
        } catch (MarunthagamException enforced) {
            return true;
        }
    }

    Policy policy(UUID tenantId) {
        Row r = row(tenantId);
        boolean on = r != null && r.enabled() && Objects.equals(r.consentVersion(), notice()[0]);
        int plan = planQuota();
        int quota = r == null || r.dailyQuota() == null ? plan : Math.min(plan, r.dailyQuota());
        return new Policy(on, r != null && r.sendPartyNames(), quota);
    }

    @Transactional(readOnly = true)
    public View read() {
        permissions.require(MANAGE);
        return view(TenantContext.requireTenantId());
    }

    private View view(UUID tenantId) {
        Row r = row(tenantId);
        String[] n = notice();
        boolean accepted = r != null && Objects.equals(r.consentVersion(), n[0]);
        int plan = planQuota();
        Integer chosen = r == null ? null : r.dailyQuota();
        String by = r == null || r.consentBy() == null ? null
                : jdbc.queryForList("select full_name from app_user where tenant_id = ? and id = ?", String.class, tenantId, r.consentBy()).stream().findFirst().orElse(null);
        return new View(r != null && r.enabled() && accepted, n[0], n[1], accepted, r == null ? null : r.consentAt(), by, r != null && r.sendPartyNames(), chosen, plan,
                chosen == null ? plan : Math.min(plan, chosen), properties.tenantPerMinute(), llm.available(), llm.available() ? llm.model() : null, r == null ? null : r.version(), usage(tenantId));
    }

    private Usage usage(UUID tenantId) {
        LocalDate today = ToolArguments.today(clock);
        Timestamp day = Timestamp.from(today.atStartOfDay(ToolArguments.ZONE).toInstant());
        Timestamp month = Timestamp.from(today.withDayOfMonth(1).atStartOfDay(ToolArguments.ZONE).toInstant());
        long todayCount = jdbc.queryForObject("select count(*) from ai_question_log where tenant_id = ? and created_at >= ? and outcome <> 'FAILED'", Long.class, tenantId, day);
        var byUser = jdbc.query("""
                select coalesce(u.full_name, 'Unknown'), count(*), coalesce(sum(l.tokens_in), 0), coalesce(sum(l.tokens_out), 0)
                  from ai_question_log l left join app_user u on u.id = l.user_id
                 where l.tenant_id = ? and l.created_at >= ? and l.outcome <> 'FAILED' group by u.full_name order by count(*) desc, 1""",
                (rs, i) -> new UserUsage(rs.getString(1), rs.getLong(2), rs.getLong(3), rs.getLong(4)), tenantId, month);
        return new Usage(todayCount, byUser.stream().mapToLong(UserUsage::questions).sum(), byUser.stream().mapToLong(UserUsage::tokensIn).sum(),
                byUser.stream().mapToLong(UserUsage::tokensOut).sum(), byUser);
    }

    @Transactional
    public View save(Long version, Change c) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID user = TenantContext.userId().orElseThrow();
        String[] n = notice();
        Row before = row(tenantId);
        if ((before == null) != (version == null) || before != null && before.version() != version) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
        }
        int plan = planQuota();
        if (c.dailyQuota() != null && (c.dailyQuota() < 1 || c.dailyQuota() > plan)) {
            throw invalid("dailyQuota", "Choose from 1 to " + plan + " questions a day, which is what your plan allows.");
        }
        boolean acceptingNow = c.acceptNoticeVersion() != null && !c.acceptNoticeVersion().isBlank();
        if (acceptingNow && !c.acceptNoticeVersion().equals(n[0])) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "ASSISTANT_NOTICE_CHANGED", "The notice changed. Read the new one before accepting.").setProperty("field", "acceptNoticeVersion");
        }
        boolean already = before != null && Objects.equals(before.consentVersion(), n[0]);
        if (c.enabled() && !acceptingNow && !already) {
            throw invalid("acceptNoticeVersion", "Read and accept the notice to switch the assistant on.");
        }
        boolean fresh = acceptingNow && !already;
        String consentVersion = fresh || already ? n[0] : before == null ? null : before.consentVersion();
        UUID consentBy = fresh ? user : before == null ? null : before.consentBy();
        Instant consentAt = fresh ? clock.instant() : before == null ? null : before.consentAt();
        jdbc.update("""
                insert into ai_setting (tenant_id, enabled, consent_version, consent_by, consent_at, send_party_names, daily_quota, updated_at, updated_by)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?)
                on conflict (tenant_id) do update set enabled = excluded.enabled, consent_version = excluded.consent_version, consent_by = excluded.consent_by,
                    consent_at = excluded.consent_at, send_party_names = excluded.send_party_names, daily_quota = excluded.daily_quota,
                    updated_at = excluded.updated_at, updated_by = excluded.updated_by, version = ai_setting.version + 1""",
                tenantId, c.enabled(), consentVersion, consentBy, consentAt == null ? null : Timestamp.from(consentAt), c.sendPartyNames(), c.dailyQuota(), Timestamp.from(clock.instant()), user);
        StringBuilder what = new StringBuilder(c.enabled() ? "Assistant on" : "Assistant off");
        if (fresh) {
            what.append("; accepted the privacy notice ").append(n[0]);
        }
        what.append(c.sendPartyNames() ? "; party names may be sent" : "; party names not sent");
        if (c.dailyQuota() != null) {
            what.append("; ").append(c.dailyQuota()).append(" questions a person a day");
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ASSISTANT_SETTING, tenantId, what.toString()));
        return view(tenantId);
    }

    private static MarunthagamException invalid(String field, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, "ASSISTANT_SETTING_INVALID", message).setProperty("field", field);
    }
}
