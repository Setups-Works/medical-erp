package com.setupsworks.marunthagam.modules.sales.service;

import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps a note of a counter bill refused for want of stock (RPT-18). Called after the billing transaction has rolled
 * back, so it has its own transaction. A branch that is not the tenant's own is left out.
 */
@Service
public class RefusedBillRecorder {

    private final NamedParameterJdbcTemplate jdbc;
    private final AuditRecorder audit;

    RefusedBillRecorder(NamedParameterJdbcTemplate jdbc, AuditRecorder audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    @Transactional
    public void record(UUID branchId, String reasonCode, String message) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID id = Uuids.v7();
        String text = message.length() > 300 ? message.substring(0, 300) : message;
        jdbc.update("""
                insert into sales_refused_bill (id, tenant_id, branch_id, refused_by, refused_at, reason_code, message,
                    created_at, created_by, updated_at, updated_by)
                values (:id, :t, (select b.id from branch b where b.id = :branchId and b.tenant_id = :t), :user, now(),
                    :code, :message, now(), :user, now(), :user)
                """, new MapSqlParameterSource("id", id).addValue("t", tenantId)
                        .addValue("branchId", branchId, java.sql.Types.OTHER)
                        .addValue("user", TenantContext.userId().orElse(null), java.sql.Types.OTHER)
                        .addValue("code", reasonCode).addValue("message", text));
        audit.record(AuditEvent.of(AuditAction.REJECT, AuditEntity.SALES_INVOICE, id, "Refused a bill: not enough stock"));
    }
}
