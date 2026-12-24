package com.setupsworks.marunthagam.modules.audit.service;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditPeople;
import com.setupsworks.marunthagam.modules.audit.api.AuditTrail;
import com.setupsworks.marunthagam.security.TenantContext;

@Service
class AuditTrailService implements AuditTrail {

    private final NamedParameterJdbcTemplate jdbc;
    private final ObjectProvider<AuditPeople> people;

    AuditTrailService(NamedParameterJdbcTemplate jdbc, ObjectProvider<AuditPeople> people) {
        this.jdbc = jdbc;
        this.people = people;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Line> between(Set<AuditEntity> entities, Instant from, Instant to, int limit) {
        UUID tenantId = TenantContext.requireTenantId();
        AuditPeople directory = people.getIfAvailable();
        Map<UUID, String> names = directory == null ? Map.of() : directory.names(tenantId);
        return jdbc.query("""
                select at, user_id, action, entity_type, summary from audit_log
                 where tenant_id = :t and entity_type in (:types) and at >= :from and at < :to
                 order by at desc limit :limit""",
                new MapSqlParameterSource("t", tenantId).addValue("types", entities.stream().map(Enum::name).toList())
                        .addValue("from", Timestamp.from(from)).addValue("to", Timestamp.from(to))
                        .addValue("limit", limit),
                (rs, i) -> {
                    UUID user = rs.getObject("user_id", UUID.class);
                    return new Line(rs.getTimestamp("at").toInstant(), user == null ? null : names.get(user),
                            rs.getString("action"), rs.getString("entity_type"), rs.getString("summary"));
                });
    }
}
