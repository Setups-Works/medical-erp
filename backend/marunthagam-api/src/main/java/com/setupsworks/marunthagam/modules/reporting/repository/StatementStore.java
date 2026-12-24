package com.setupsworks.marunthagam.modules.reporting.repository;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** The record of statements sent to parties (PTY-13). Append-only; the tenant is always named in the statement. */
@Repository
public class StatementStore {

    public record Send(UUID id, String channel, LocalDate from, LocalDate to, String closingAmount, String closingSide,
            String recipientHint, String status, String failureCode, UUID sentBy, Instant sentAt) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    StatementStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(UUID tenantId, UUID id, UUID partyId, String channel, LocalDate from, LocalDate to,
            String closingAmount, String closingSide, String hint, String status, String failureCode, UUID by,
            Instant at) {
        jdbc.update("""
                insert into statement_send (id, tenant_id, party_id, channel, from_date, to_date, closing_amount,
                    closing_side, recipient_hint, status, failure_code, sent_by, sent_at, created_at, created_by,
                    updated_at, updated_by)
                values (:id, :t, :p, :ch, :from, :to, :amt::numeric, :side, :hint, :st, :fail, :by, :at, :at, :by, :at, :by)""",
                new MapSqlParameterSource("id", id).addValue("t", tenantId).addValue("p", partyId)
                        .addValue("ch", channel).addValue("from", from == null ? null : java.sql.Date.valueOf(from))
                        .addValue("to", to == null ? null : java.sql.Date.valueOf(to)).addValue("amt", closingAmount)
                        .addValue("side", closingSide).addValue("hint", hint).addValue("st", status)
                        .addValue("fail", failureCode).addValue("by", by)
                        .addValue("at", java.sql.Timestamp.from(at)));
    }

    public List<Send> recent(UUID tenantId, UUID partyId, int limit) {
        return jdbc.query("""
                select id, channel, from_date, to_date, closing_amount, closing_side, recipient_hint, status,
                       failure_code, sent_by, sent_at
                  from statement_send where tenant_id = :t and party_id = :p
                 order by sent_at desc, id desc limit :n""",
                new MapSqlParameterSource("t", tenantId).addValue("p", partyId).addValue("n", limit), (rs, i) -> {
                    java.sql.Date f = rs.getDate("from_date");
                    java.sql.Date t = rs.getDate("to_date");
                    return new Send(rs.getObject("id", UUID.class), rs.getString("channel"),
                            f == null ? null : f.toLocalDate(), t == null ? null : t.toLocalDate(),
                            rs.getBigDecimal("closing_amount").toPlainString(), rs.getString("closing_side"),
                            rs.getString("recipient_hint"), rs.getString("status"), rs.getString("failure_code"),
                            rs.getObject("sent_by", UUID.class), rs.getTimestamp("sent_at").toInstant());
                });
    }
}
