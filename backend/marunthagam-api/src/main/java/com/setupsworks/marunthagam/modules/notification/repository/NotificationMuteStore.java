package com.setupsworks.marunthagam.modules.notification.repository;

import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@code notification_mute} rows (a row means "off"), under the caller's RLS tenant and filtering on tenant_id too. */
@Repository
public class NotificationMuteStore {

    /** Exactly one of {@code role} and {@code userId} is set. */
    public record Mute(String typeCode, String role, UUID userId) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    NotificationMuteStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Every role switch of the business, plus this person's own. */
    public List<Mute> forPerson(UUID tenantId, UUID userId) {
        return jdbc.query("select type_code, role, user_id from notification_mute "
                + "where tenant_id = :tenantId and (role is not null or user_id = :userId)",
                new MapSqlParameterSource("tenantId", tenantId).addValue("userId", userId),
                (rs, n) -> new Mute(rs.getString("type_code"), rs.getString("role"),
                        rs.getObject("user_id", UUID.class)));
    }

    /** Switches off; empty when it already was. */
    public Optional<UUID> insert(UUID tenantId, UUID id, String typeCode, String role, UUID userId, UUID by,
            Instant now) {
        int rows = jdbc.update("""
                insert into notification_mute (id, tenant_id, type_code, role, user_id, created_at, created_by,
                    updated_at, updated_by)
                values (:id, :tenantId, :type, :role, :userId, :now, :by, :now, :by)
                on conflict do nothing""",
                new MapSqlParameterSource("id", id).addValue("tenantId", tenantId).addValue("type", typeCode)
                        .addValue("role", role, Types.VARCHAR).addValue("userId", userId, Types.OTHER)
                        .addValue("by", by, Types.OTHER).addValue("now", Timestamp.from(now)));
        return rows == 0 ? Optional.empty() : Optional.of(id);
    }

    /** Switches back on; empty when it already was. */
    public Optional<UUID> delete(UUID tenantId, String typeCode, String role, UUID userId) {
        return jdbc.query("delete from notification_mute where tenant_id = :tenantId and type_code = :type and "
                + (role != null ? "role = :role" : "user_id = :userId") + " returning id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("type", typeCode).addValue("role", role)
                        .addValue("userId", userId, Types.OTHER),
                (rs, n) -> rs.getObject("id", UUID.class)).stream().findFirst();
    }
}
