package com.setupsworks.marunthagam.modules.notification.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@code push_phone} rows under the caller's RLS tenant, and the platform list {@code push_text}. */
@Repository
public class PushPhoneStore {

    public record Phone(UUID id, UUID userId, UUID sessionId, String token) {
    }

    public record Ticket(UUID phoneId, String ticket, Instant at) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    PushPhoneStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The phone now belongs to this session: whoever had it before gets nothing on it, whichever business. Needs the system scope. */
    public void release(String token, UUID exceptSession) {
        jdbc.update("delete from push_phone where token = :token and session_id <> :session",
                new MapSqlParameterSource("token", token).addValue("session", exceptSession));
    }

    /** Saves the phone of this session. An address that changed drops the ticket of the one before. */
    public void save(UUID id, UUID tenantId, UUID userId, UUID sessionId, String token, String platform, Instant now) {
        jdbc.update("""
                insert into push_phone (id, tenant_id, user_id, session_id, token, platform, last_seen_at, created_at, created_by, updated_at, updated_by)
                values (:id, :t, :u, :session, :token, :platform, :now, :now, :u, :now, :u)
                on conflict (session_id) do update set token = excluded.token, platform = excluded.platform, last_seen_at = excluded.last_seen_at,
                    ticket_id = case when push_phone.token = excluded.token then push_phone.ticket_id end,
                    ticket_at = case when push_phone.token = excluded.token then push_phone.ticket_at end,
                    updated_at = excluded.updated_at, updated_by = excluded.updated_by, version = push_phone.version + 1
                where push_phone.tenant_id = excluded.tenant_id and push_phone.user_id = excluded.user_id""",
                new MapSqlParameterSource("id", id).addValue("t", tenantId).addValue("u", userId).addValue("session", sessionId)
                        .addValue("token", token).addValue("platform", platform).addValue("now", Timestamp.from(now)));
    }

    public boolean exists(UUID tenantId, UUID userId, UUID sessionId) {
        Integer n = jdbc.queryForObject("select count(*) from push_phone where tenant_id = :t and user_id = :u and session_id = :session",
                new MapSqlParameterSource("t", tenantId).addValue("u", userId).addValue("session", sessionId), Integer.class);
        return n != null && n > 0;
    }

    public void remove(UUID tenantId, UUID userId, UUID sessionId) {
        jdbc.update("delete from push_phone where tenant_id = :t and user_id = :u and session_id = :session",
                new MapSqlParameterSource("t", tenantId).addValue("u", userId).addValue("session", sessionId));
    }

    public void removeSession(UUID sessionId) {
        jdbc.update("delete from push_phone where session_id = :session", new MapSqlParameterSource("session", sessionId));
    }

    public List<Phone> of(UUID tenantId, Collection<UUID> userIds) {
        return userIds.isEmpty() ? List.of() : jdbc.query("select id, user_id, session_id, token from push_phone where tenant_id = :t and user_id in (:users) order by id",
                new MapSqlParameterSource("t", tenantId).addValue("users", userIds),
                (rs, n) -> new Phone(rs.getObject("id", UUID.class), rs.getObject("user_id", UUID.class), rs.getObject("session_id", UUID.class), rs.getString("token")));
    }

    public void delete(Collection<UUID> ids) {
        if (!ids.isEmpty()) {
            jdbc.update("delete from push_phone where id in (:ids)", new MapSqlParameterSource("ids", ids));
        }
    }

    /** Keeps the first open ticket: one receipt is enough to learn that a phone is gone, and a busy phone would never come to its receipt. */
    public void keepTicket(UUID id, String ticket, Instant now) {
        jdbc.update("update push_phone set ticket_id = :ticket, ticket_at = :now where id = :id and ticket_id is null",
                new MapSqlParameterSource("id", id).addValue("ticket", ticket).addValue("now", Timestamp.from(now)));
    }

    /** Open tickets of every business, oldest first. Needs the system scope. */
    public List<Ticket> tickets(Instant sentBefore, int limit) {
        return jdbc.query("select id, ticket_id, ticket_at from push_phone where ticket_at <= :before order by ticket_at limit :limit",
                new MapSqlParameterSource("before", Timestamp.from(sentBefore)).addValue("limit", limit),
                (rs, n) -> new Ticket(rs.getObject("id", UUID.class), rs.getString("ticket_id"), rs.getTimestamp("ticket_at").toInstant()));
    }

    public void clearTickets(Collection<UUID> ids) {
        if (!ids.isEmpty()) {
            jdbc.update("update push_phone set ticket_id = null, ticket_at = null where id in (:ids)", new MapSqlParameterSource("ids", ids));
        }
    }

    /** The words for this kind, or the general ones. */
    public String title(String kind) {
        return jdbc.queryForObject("select title from push_text where kind in (:kind, 'OTHER') order by (kind = 'OTHER') limit 1",
                new MapSqlParameterSource("kind", kind), String.class);
    }
}
