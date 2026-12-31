package com.setupsworks.marunthagam.modules.crm.service;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.notification.api.ReadyTemplates;
import com.setupsworks.marunthagam.security.TenantContext;

/** The business's message settings, one row. Callers check their own permission first. */
@Component
class MessageSettingService {

    record Settings(String refillTemplate, int refillDaysBefore, boolean refillAuto, String birthdayTemplate,
            String anniversaryTemplate, boolean greetingAuto) {
    }

    private final JdbcTemplate jdbc;
    private final AuditRecorder audit;
    private final Clock clock;
    private final ReadyTemplates templates;

    MessageSettingService(JdbcTemplate jdbc, AuditRecorder audit, Clock clock, ReadyTemplates templates) {
        this.templates = templates;
        this.jdbc = jdbc;
        this.audit = audit;
        this.clock = clock;
    }

    Settings read(UUID tenantId) {
        return jdbc.query("select * from crm_message_setting where tenant_id = ?",
                (rs, i) -> new Settings(rs.getString("refill_template"), rs.getInt("refill_days_before"),
                        rs.getBoolean("refill_auto"), rs.getString("birthday_template"),
                        rs.getString("anniversary_template"), rs.getBoolean("greeting_auto")),
                tenantId).stream().findFirst().orElse(new Settings(null, 3, false, null, null, false));
    }

    /** A template must be one the business has marked approved. */
    void requireApproved(UUID tenantId, String template, String field) {
        if (template != null && !templates.ready(template)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "CRM_TEMPLATE_NOT_APPROVED",
                    "Use a template that is marked approved.").setProperty("field", field);
        }
    }

    void write(UUID tenantId, Settings s) {
        jdbc.update("""
                insert into crm_message_setting (tenant_id, refill_template, refill_days_before, refill_auto,
                    birthday_template, anniversary_template, greeting_auto, updated_at, updated_by)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?)
                on conflict (tenant_id) do update set refill_template = excluded.refill_template,
                    refill_days_before = excluded.refill_days_before, refill_auto = excluded.refill_auto,
                    birthday_template = excluded.birthday_template,
                    anniversary_template = excluded.anniversary_template, greeting_auto = excluded.greeting_auto,
                    updated_at = excluded.updated_at, updated_by = excluded.updated_by""",
                tenantId, s.refillTemplate(), s.refillDaysBefore(), s.refillAuto(), s.birthdayTemplate(),
                s.anniversaryTemplate(), s.greetingAuto(), Timestamp.from(clock.instant()),
                TenantContext.userId().orElse(null));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CRM_MESSAGE_SETTING, tenantId,
                "Changed the customer message settings"));
    }
}
