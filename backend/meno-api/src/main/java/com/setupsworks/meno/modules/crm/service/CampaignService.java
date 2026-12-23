package com.setupsworks.meno.modules.crm.service;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.meno.common.error.MenoException;
import com.setupsworks.meno.modules.audit.api.AuditAction;
import com.setupsworks.meno.modules.audit.api.AuditEntity;
import com.setupsworks.meno.modules.audit.api.AuditEvent;
import com.setupsworks.meno.modules.audit.api.AuditRecorder;
import com.setupsworks.meno.security.PermissionChecker;
import com.setupsworks.meno.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** ENG-01: broadcast campaigns to consenting customers, with what happened to each message. */
@Service
public class CampaignService {

    public static final String MANAGE = "crm.campaign.manage";
    /** One press never messages more than this; a bigger audience needs a narrower segment. */
    private static final int MAX_AUDIENCE = 500;

    @Schema(name = "Campaign")
    public record View(UUID id, String name, String template, Instant at, long sent, long failed, long notSent) {
    }

    @Schema(name = "CampaignBook")
    public record Book(boolean connected, List<View> items) {
    }

    @Schema(name = "CampaignRequest")
    public record Create(@NotNull UUID id, @NotBlank @Size(max = 100) String name,
            @NotBlank @Pattern(regexp = "[a-z0-9_]{1,80}") String template, UUID segmentId) {
    }

    private final JdbcTemplate jdbc;
    private final CrmMessenger messenger;
    private final SegmentService segments;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    CampaignService(JdbcTemplate jdbc, CrmMessenger messenger, SegmentService segments, PermissionChecker permissions,
            AuditRecorder audit, Clock clock) {
        this.jdbc = jdbc;
        this.messenger = messenger;
        this.segments = segments;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Book list() {
        permissions.require(MANAGE);
        return read(TenantContext.requireTenantId());
    }

    private Book read(UUID tenantId) {
        return new Book(messenger.enabled(), jdbc.query("""
                select c.id, c.name, c.template, c.created_at,
                       count(l.id) filter (where l.status = 'SENT') as sent,
                       count(l.id) filter (where l.status = 'FAILED') as failed,
                       count(l.id) filter (where l.status = 'NOT_SENT') as not_sent
                  from whatsapp_campaign c
                  left join crm_message_log l on l.campaign_id = c.id and l.tenant_id = c.tenant_id
                 where c.tenant_id = ?
                 group by c.id order by c.created_at desc limit 100""",
                (rs, i) -> new View(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("template"),
                        rs.getTimestamp("created_at").toInstant(), rs.getLong("sent"), rs.getLong("failed"),
                        rs.getLong("not_sent")),
                tenantId));
    }

    /** Only an approved template; only customers who said yes to WhatsApp. A repeat with the same id sends nothing. */
    @Transactional
    public Book send(Create in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (!messenger.enabled()) {
            throw new MenoException(HttpStatus.CONFLICT, "CRM_WHATSAPP_NOT_CONNECTED", "WhatsApp is not connected.");
        }
        if (jdbc.queryForObject("""
                select count(*) from whatsapp_template where tenant_id = ? and name = ? and status = 'APPROVED'""",
                Long.class, tenantId, in.template()) == 0) {
            throw new MenoException(HttpStatus.BAD_REQUEST, "CRM_TEMPLATE_NOT_APPROVED",
                    "Use a template that is marked approved.").setProperty("field", "template");
        }
        List<UUID> audience = in.segmentId() == null
                ? jdbc.queryForList("""
                        select p.id from party p join party_reminder_rule w on w.party_id = p.id and w.tenant_id = p.tenant_id
                         where p.tenant_id = ? and p.party_type = 'CUSTOMER' and w.whatsapp_opt_in limit ?""", UUID.class, tenantId, MAX_AUDIENCE + 1)
                : segments.members(in.segmentId()).items().stream().map(SegmentService.Member::id).toList();
        if (audience.size() > MAX_AUDIENCE) {
            throw new MenoException(HttpStatus.BAD_REQUEST, "CRM_CAMPAIGN_TOO_BIG",
                    "Choose a segment of " + MAX_AUDIENCE + " customers or fewer.").setProperty("field", "segmentId");
        }
        if (audience.isEmpty()) {
            throw new MenoException(HttpStatus.BAD_REQUEST, "CRM_CAMPAIGN_EMPTY", "Nobody would get this message.")
                    .setProperty("field", "segmentId");
        }
        if (jdbc.update("""
                insert into whatsapp_campaign (id, tenant_id, name, template, segment_id, created_at, created_by)
                values (?, ?, ?, ?, ?, ?, ?) on conflict (id) do nothing""",
                in.id(), tenantId, in.name().strip(), in.template(), in.segmentId(), Timestamp.from(clock.instant()),
                TenantContext.userId().orElse(null)) == 0) {
            return read(tenantId);
        }
        audience.forEach(party -> messenger.send(tenantId, party, "CAMPAIGN", in.id().toString(), in.id(),
                in.template()));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.WHATSAPP_CAMPAIGN, in.id(),
                "Sent the campaign " + in.name().strip() + " to " + audience.size() + " customers"));
        return read(tenantId);
    }
}
