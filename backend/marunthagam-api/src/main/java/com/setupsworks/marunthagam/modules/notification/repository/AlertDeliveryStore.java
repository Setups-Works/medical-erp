package com.setupsworks.marunthagam.modules.notification.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Which alert findings were already delivered (NTF-05), so one finding is never raised twice. */
@Repository
public class AlertDeliveryStore {

    private final NamedParameterJdbcTemplate jdbc;

    AlertDeliveryStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** True the first time: this finding of this alert has not been delivered before. */
    public boolean claim(UUID tenantId, String typeCode, String findingKey, Instant now) {
        return jdbc.update("""
                insert into alert_delivery (tenant_id, type_code, finding_key, delivered_at)
                values (:tenantId, :type, :key, :now) on conflict do nothing""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("type", typeCode)
                        .addValue("key", findingKey).addValue("now", Timestamp.from(now))) == 1;
    }

    /** Every active business; read as the system (RLS bypassed) by the scheduled job only. */
    public List<UUID> activeTenantIds() {
        return jdbc.getJdbcOperations().query("select id from tenant where status = 'ACTIVE' order by id",
                (rs, n) -> rs.getObject("id", UUID.class));
    }
}
