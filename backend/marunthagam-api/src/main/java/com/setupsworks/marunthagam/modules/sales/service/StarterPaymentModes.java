package com.setupsworks.marunthagam.modules.sales.service;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.tenancy.api.CompanySetUp;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** A business without any payment mode gets the usual ones ({@code starter_payment_mode}); its own list is never touched. */
@Component
class StarterPaymentModes {

    private final JdbcTemplate jdbc;
    private final AuditRecorder audit;
    private final Clock clock;

    StarterPaymentModes(JdbcTemplate jdbc, AuditRecorder audit, Clock clock) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.clock = clock;
    }

    /** In the set-up's own transaction. */
    @EventListener
    @Transactional
    public void on(CompanySetUp event) {
        UUID tenantId = event.tenantId();
        Integer added = jdbc.queryForObject("select add_default_payment_modes(?, ?, ?)", Integer.class, tenantId,
                TenantContext.userId().orElse(null), Timestamp.from(clock.instant()));
        if (added != null && added > 0) {
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.PAYMENT_MODE, null,
                    "Added " + added + " payment modes to start with").after(Map.of("added", added)));
        }
    }
}
