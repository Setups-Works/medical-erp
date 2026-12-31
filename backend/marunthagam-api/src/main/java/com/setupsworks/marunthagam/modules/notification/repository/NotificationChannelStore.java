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

/** {@code notification_channel_choice} rows (a row means "also send by this channel"), under the caller's RLS tenant. */
@Repository
public class NotificationChannelStore {

    public record Channel(String code, String label) {
    }

    /** Exactly one of {@code role} and {@code userId} is set. */
    public record Choice(String typeCode, String channel, String role, UUID userId) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    NotificationChannelStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Channel> channels() {
        return jdbc.query("select code, label from notification_channel order by sort_order",
                (rs, n) -> new Channel(rs.getString("code"), rs.getString("label")));
    }

    /** Every role choice of the business, plus this person's own. */
    public List<Choice> forPerson(UUID tenantId, UUID userId) {
        return jdbc.query("select type_code, channel, role, user_id from notification_channel_choice "
                + "where tenant_id = :tenantId and (role is not null or user_id = :userId)",
                new MapSqlParameterSource("tenantId", tenantId).addValue("userId", userId),
                (rs, n) -> new Choice(rs.getString("type_code"), rs.getString("channel"), rs.getString("role"),
                        rs.getObject("user_id", UUID.class)));
    }

    /** Switches on; empty when it already was. */
    public Optional<UUID> insert(UUID tenantId, UUID id, String typeCode, String channel, String role, UUID userId,
            UUID by, Instant now) {
        int rows = jdbc.update("""
                insert into notification_channel_choice (id, tenant_id, type_code, channel, role, user_id, created_at,
                    created_by, updated_at, updated_by)
                values (:id, :tenantId, :type, :channel, :role, :userId, :now, :by, :now, :by)
                on conflict do nothing""",
                new MapSqlParameterSource("id", id).addValue("tenantId", tenantId).addValue("type", typeCode)
                        .addValue("channel", channel).addValue("role", role, Types.VARCHAR)
                        .addValue("userId", userId, Types.OTHER).addValue("by", by, Types.OTHER)
                        .addValue("now", Timestamp.from(now)));
        return rows == 0 ? Optional.empty() : Optional.of(id);
    }

    /** Switches off; empty when it already was. */
    public Optional<UUID> delete(UUID tenantId, String typeCode, String channel, String role, UUID userId) {
        return jdbc.query("delete from notification_channel_choice where tenant_id = :tenantId and type_code = :type "
                + "and channel = :channel and " + (role != null ? "role = :role" : "user_id = :userId") + " returning id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("type", typeCode)
                        .addValue("channel", channel).addValue("role", role, Types.VARCHAR)
                        .addValue("userId", userId, Types.OTHER),
                (rs, n) -> rs.getObject("id", UUID.class)).stream().findFirst();
    }
}
