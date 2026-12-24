package com.setupsworks.marunthagam.modules.platform.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Plain JDBC on {@code status_notice} and {@code status_notice_update} (V202612222700). Anyone reads the published
 * rows (RLS); staff read and write all of them.
 */
@Repository
public class StatusStore {

    @io.swagger.v3.oas.annotations.media.Schema(name = "StatusUpdate")
    public record Update(String state, String message, Instant at) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "StatusNotice")
    public record Notice(UUID id, String kind, String title, String impact, String state, Instant startsAt, Instant endsAt,
            boolean published, long version, List<Update> updates) {
    }

    private static final String COLUMNS = "id, kind, title, impact, state, starts_at, ends_at, published, version";

    private final NamedParameterJdbcTemplate jdbc;

    StatusStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Notice row(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        Timestamp end = rs.getTimestamp("ends_at");
        return new Notice(rs.getObject("id", UUID.class), rs.getString("kind"), rs.getString("title"), rs.getString("impact"),
                rs.getString("state"), rs.getTimestamp("starts_at").toInstant(), end == null ? null : end.toInstant(),
                rs.getBoolean("published"), rs.getLong("version"), List.of());
    }

    /** Published notices that are still open or ended after the cutoff: what the public page needs. */
    public List<Notice> published(Instant cutoff) {
        return withUpdates(jdbc.query("select " + COLUMNS + " from status_notice where published and (ends_at is null or ends_at >= :c) order by starts_at desc",
                new MapSqlParameterSource("c", Timestamp.from(cutoff)), StatusStore::row));
    }

    public List<Notice> all(int limit) {
        return withUpdates(jdbc.query("select " + COLUMNS + " from status_notice order by starts_at desc limit :n",
                new MapSqlParameterSource("n", limit), StatusStore::row));
    }

    public Optional<Notice> notice(UUID id) {
        return withUpdates(jdbc.query("select " + COLUMNS + " from status_notice where id = :id", new MapSqlParameterSource("id", id),
                StatusStore::row)).stream().findFirst();
    }

    private List<Notice> withUpdates(List<Notice> notices) {
        if (notices.isEmpty()) {
            return notices;
        }
        Map<UUID, List<Update>> byNotice = new java.util.HashMap<>();
        jdbc.query("select notice_id, state, message, at from status_notice_update where notice_id in (:ids) order by at, id",
                new MapSqlParameterSource("ids", notices.stream().map(Notice::id).collect(Collectors.toList())), rs -> {
                    byNotice.computeIfAbsent(rs.getObject("notice_id", UUID.class), k -> new ArrayList<>())
                            .add(new Update(rs.getString("state"), rs.getString("message"), rs.getTimestamp("at").toInstant()));
                });
        return notices.stream().map(n -> new Notice(n.id(), n.kind(), n.title(), n.impact(), n.state(), n.startsAt(), n.endsAt(),
                n.published(), n.version(), byNotice.getOrDefault(n.id(), List.of()))).toList();
    }

    public void insert(UUID id, String kind, String title, String impact, String state, Instant startsAt, Instant endsAt,
            boolean published, UUID by, Instant now) {
        jdbc.update("""
                insert into status_notice (id, kind, title, impact, state, starts_at, ends_at, published,
                    created_at, created_by, updated_at, updated_by)
                values (:id, :k, :t, :i, :s, :sa, :ea, :p, :now, :by, :now, :by)""",
                params(id, title, impact, startsAt, endsAt, published).addValue("k", kind).addValue("s", state)
                        .addValue("now", Timestamp.from(now)).addValue("by", by));
    }

    public boolean update(UUID id, long version, String title, String impact, Instant startsAt, Instant endsAt,
            boolean published, UUID by, Instant now) {
        return jdbc.update("""
                update status_notice set title = :t, impact = :i, starts_at = :sa, ends_at = :ea, published = :p,
                    updated_at = :now, updated_by = :by, version = version + 1
                where id = :id and version = :v""",
                params(id, title, impact, startsAt, endsAt, published).addValue("v", version)
                        .addValue("now", Timestamp.from(now)).addValue("by", by)) == 1;
    }

    /** Moves the notice to the update's state and appends the update; closing an incident sets its end. */
    public boolean addUpdate(UUID noticeId, long version, UUID updateId, String state, String message, Instant endsAt,
            UUID by, Instant now) {
        boolean moved = jdbc.update("""
                update status_notice set state = :s, ends_at = coalesce(:ea, ends_at), updated_at = :now, updated_by = :by,
                    version = version + 1
                where id = :id and version = :v""",
                new MapSqlParameterSource("id", noticeId).addValue("v", version).addValue("s", state)
                        .addValue("ea", endsAt == null ? null : Timestamp.from(endsAt)).addValue("now", Timestamp.from(now))
                        .addValue("by", by)) == 1;
        if (moved) {
            jdbc.update("insert into status_notice_update (id, notice_id, state, message, at, created_by) values (:u, :id, :s, :m, :now, :by)",
                    new MapSqlParameterSource("u", updateId).addValue("id", noticeId).addValue("s", state).addValue("m", message)
                            .addValue("now", Timestamp.from(now)).addValue("by", by));
        }
        return moved;
    }

    /** The opening update of a new notice. */
    public void firstUpdate(UUID updateId, UUID noticeId, String state, String message, UUID by, Instant now) {
        jdbc.update("insert into status_notice_update (id, notice_id, state, message, at, created_by) values (:u, :id, :s, :m, :now, :by)",
                new MapSqlParameterSource("u", updateId).addValue("id", noticeId).addValue("s", state).addValue("m", message)
                        .addValue("now", Timestamp.from(now)).addValue("by", by));
    }

    private static MapSqlParameterSource params(UUID id, String title, String impact, Instant startsAt, Instant endsAt, boolean published) {
        return new MapSqlParameterSource("id", id).addValue("t", title).addValue("i", impact)
                .addValue("sa", Timestamp.from(startsAt)).addValue("ea", endsAt == null ? null : Timestamp.from(endsAt))
                .addValue("p", published);
    }
}
