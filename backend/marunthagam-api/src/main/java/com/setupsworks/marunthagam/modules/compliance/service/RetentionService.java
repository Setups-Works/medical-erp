package com.setupsworks.marunthagam.modules.compliance.service;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/** Retention periods per kind of record (ADM-09) and patients' deletion requests (CMP-07). */
@Service
public class RetentionService {

    public static final String VIEW = "compliance.retention.view";
    public static final String MANAGE = "compliance.retention.manage";

    @Schema(name = "RetentionPolicy")
    public record Policy(String code, String label, String legalBasis, String sourceUrl, int minimumYears, int keepYears,
            boolean legalHold) {
    }

    @Schema(name = "DeletionRequest")
    public record Request(UUID id, UUID customerId, String customerName, LocalDate requestedOn, String note,
            String status, String decisionNote) {
    }

    @Schema(name = "RetentionOverview")
    public record Overview(List<Policy> policies, List<Request> requests) {
    }

    private final NamedParameterJdbcTemplate jdbc;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final CustomerHealthService health;
    private final Clock clock;

    RetentionService(NamedParameterJdbcTemplate jdbc, PermissionChecker permissions, AuditRecorder audit,
            CustomerHealthService health, Clock clock) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.audit = audit;
        this.health = health;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Overview overview() {
        permissions.require(VIEW);
        var tenant = new MapSqlParameterSource("tenantId", TenantContext.requireTenantId());
        List<Policy> policies = jdbc.query("""
                select r.code, r.label, r.legal_basis, r.source_url, r.years,
                       greatest(coalesce(p.keep_years, r.years), r.years) as keep_years,
                       coalesce(p.legal_hold, false) as legal_hold
                  from retention_rule r
                  left join tenant_retention_policy p on p.tenant_id = :tenantId and p.rule_code = r.code
                 order by r.sort_order, r.code""", tenant,
                (rs, i) -> new Policy(rs.getString("code"), rs.getString("label"), rs.getString("legal_basis"),
                        rs.getString("source_url"), rs.getInt("years"), rs.getInt("keep_years"),
                        rs.getBoolean("legal_hold")));
        List<Request> requests = jdbc.query("""
                select d.id, d.customer_id, c.name, d.requested_on, d.note, d.status, d.decision_note
                  from data_deletion_request d
                  join party c on c.tenant_id = d.tenant_id and c.id = d.customer_id
                 where d.tenant_id = :tenantId
                 order by (d.status = 'OPEN') desc, d.requested_on desc, d.id desc
                 limit 200""", tenant,
                (rs, i) -> new Request(rs.getObject("id", UUID.class), rs.getObject("customer_id", UUID.class),
                        rs.getString("name"), rs.getDate("requested_on").toLocalDate(), rs.getString("note"),
                        rs.getString("status"), rs.getString("decision_note")));
        return new Overview(policies, requests);
    }

    @Transactional
    public void savePolicy(String code, int keepYears, boolean legalHold) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Integer minimum = jdbc.query("select years from retention_rule where code = :code",
                new MapSqlParameterSource("code", code), (rs, i) -> rs.getInt(1)).stream().findFirst()
                .orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "COMPLIANCE_RETENTION_UNKNOWN",
                        "That record type was not found."));
        if (keepYears < minimum || keepYears > 30) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMPLIANCE_RETENTION_TOO_SHORT",
                    "Keep these records for " + minimum + " to 30 years.");
        }
        jdbc.update("""
                insert into tenant_retention_policy (tenant_id, rule_code, keep_years, legal_hold, created_at,
                    created_by, updated_at, updated_by)
                values (:tenantId, :code, :years, :hold, :at, :by, :at, :by)
                on conflict (tenant_id, rule_code) do update set keep_years = :years, legal_hold = :hold,
                    updated_at = :at, updated_by = :by, version = tenant_retention_policy.version + 1""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("code", code).addValue("years", keepYears)
                        .addValue("hold", legalHold).addValue("at", Timestamp.from(clock.instant()))
                        .addValue("by", TenantContext.userId().orElse(null)));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.RETENTION_POLICY, code,
                "Retention for " + code + " set to " + keepYears + " years" + (legalHold ? ", legal hold" : "")));
    }

    @Transactional
    public UUID open(UUID customerId, String note) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        var who = new MapSqlParameterSource("tenantId", tenantId).addValue("customer", customerId);
        Integer found = jdbc.queryForObject("""
                select count(*) from party where tenant_id = :tenantId and id = :customer and party_type = 'CUSTOMER'""",
                who, Integer.class);
        if (found == null || found == 0) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "COMPLIANCE_CUSTOMER_NOT_FOUND", "That customer was not found.");
        }
        Integer open = jdbc.queryForObject("""
                select count(*) from data_deletion_request
                 where tenant_id = :tenantId and customer_id = :customer and status = 'OPEN'""", who, Integer.class);
        if (open != null && open > 0) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMPLIANCE_DELETION_ALREADY_OPEN",
                    "This customer already has an open request.");
        }
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into data_deletion_request (id, tenant_id, customer_id, requested_on, note, created_at,
                    created_by, updated_at, updated_by)
                values (:id, :tenantId, :customer, :on, :note, :at, :by, :at, :by)""",
                who.addValue("id", id)
                        .addValue("on", Date.valueOf(LocalDate.now(clock.withZone(ZoneId.of("Asia/Kolkata")))))
                        .addValue("note", note == null || note.isBlank() ? null : note.trim())
                        .addValue("at", Timestamp.from(clock.instant())).addValue("by", TenantContext.userId().orElse(null)));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.DATA_DELETION_REQUEST, id,
                "Data deletion request recorded"));
        return id;
    }

    /**
     * DONE removes the health profile and its consent; bills and statutory registers stay for their retention period.
     * REFUSED needs the reason.
     */
    @Transactional
    public void decide(UUID id, boolean done, String decisionNote) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        String note = decisionNote == null || decisionNote.isBlank() ? null : decisionNote.trim();
        if (!done && note == null) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMPLIANCE_DELETION_REASON", "Say why it is refused.");
        }
        var key = new MapSqlParameterSource("tenantId", tenantId).addValue("id", id);
        UUID customer = jdbc.query("""
                select customer_id from data_deletion_request
                 where tenant_id = :tenantId and id = :id and status = 'OPEN' for update""", key,
                (rs, i) -> rs.getObject(1, UUID.class)).stream().findFirst()
                .orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "COMPLIANCE_DELETION_NOT_FOUND",
                        "That open request was not found."));
        if (done) {
            Integer hasProfile = jdbc.queryForObject(
                    "select count(*) from customer_health where tenant_id = :tenantId and party_id = :customer",
                    new MapSqlParameterSource("tenantId", tenantId).addValue("customer", customer), Integer.class);
            if (hasProfile != null && hasProfile > 0) {
                health.withdrawConsent(customer);
            }
        }
        jdbc.update("""
                update data_deletion_request set status = :status, decision_note = :note, decided_at = :at,
                    decided_by = :by, updated_at = :at, updated_by = :by, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                key.addValue("status", done ? "DONE" : "REFUSED").addValue("note", note)
                        .addValue("at", Timestamp.from(clock.instant())).addValue("by", TenantContext.userId().orElse(null)));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.DATA_DELETION_REQUEST, id,
                "Data deletion request " + (done ? "completed" : "refused")));
    }
}
