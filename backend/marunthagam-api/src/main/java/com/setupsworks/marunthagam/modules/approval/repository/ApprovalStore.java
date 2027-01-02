package com.setupsworks.marunthagam.modules.approval.repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Approval types, rules and requests (PLT-19). Every statement names the tenant. */
@Repository
public class ApprovalStore {

    public record Type(String code, String label, String entityType, boolean amountBased, boolean ruleBased) {
    }

    public record Rule(UUID id, String type, boolean enabled, BigDecimal threshold, boolean allowSelfApproval, long version) {
    }

    public record Request(UUID id, String type, String typeLabel, UUID entityId, String entityNo, UUID branchId, BigDecimal amount,
            String summary, String status, UUID requestedBy, Instant requestedAt, UUID decidedBy, Instant decidedAt,
            String decisionNote, long version) {
    }

    /** Approved or rejected from one moment until another. */
    public record Decided(Instant from, Instant until) {
    }

    private static final String REQUEST = """
            select r.id, r.approval_type, t.label as type_label, r.entity_id, r.entity_no, r.branch_id, r.amount, r.summary, r.status,
                   r.requested_by, r.requested_at, r.decided_by, r.decided_at, r.decision_note, r.version
              from approval_request r join approval_type t on t.code = r.approval_type
             where r.tenant_id = :t""";
    private static final String RULE = "select id, approval_type, enabled, threshold, allow_self_approval, version from approval_rule where tenant_id = :t";

    private final NamedParameterJdbcTemplate jdbc;

    ApprovalStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Type> types() {
        return jdbc.query("select code, label, entity_type, amount_based, rule_based from approval_type order by sort_order, code",
                (rs, n) -> new Type(rs.getString(1), rs.getString(2), rs.getString(3), rs.getBoolean(4), rs.getBoolean(5)));
    }

    private static Rule rule(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        return new Rule(rs.getObject(1, UUID.class), rs.getString(2), rs.getBoolean(3), rs.getBigDecimal(4), rs.getBoolean(5), rs.getLong(6));
    }

    public Optional<Rule> rule(UUID tenantId, String type) {
        return jdbc.query(RULE + " and approval_type = :type", new MapSqlParameterSource("t", tenantId).addValue("type", type), ApprovalStore::rule).stream().findFirst();
    }

    public List<Rule> rules(UUID tenantId) {
        return jdbc.query(RULE, new MapSqlParameterSource("t", tenantId), ApprovalStore::rule);
    }

    public void insertRule(UUID tenantId, String type, boolean enabled, BigDecimal threshold, boolean self, UUID by, Instant now) {
        jdbc.update("""
                insert into approval_rule (id, tenant_id, approval_type, enabled, threshold, allow_self_approval, created_at, created_by, updated_at, updated_by)
                values (:id, :t, :type, :en, :th, :self, :now, :by, :now, :by)""",
                new MapSqlParameterSource("id", Uuids.v7()).addValue("t", tenantId).addValue("type", type).addValue("en", enabled)
                        .addValue("th", threshold).addValue("self", self).addValue("by", by, Types.OTHER).addValue("now", Timestamp.from(now)));
    }

    public boolean updateRule(UUID tenantId, String type, long version, boolean enabled, BigDecimal threshold, boolean self, UUID by, Instant now) {
        return jdbc.update("""
                update approval_rule set enabled = :en, threshold = :th, allow_self_approval = :self, updated_at = :now, updated_by = :by, version = version + 1
                 where tenant_id = :t and approval_type = :type and version = :v""",
                new MapSqlParameterSource("t", tenantId).addValue("type", type).addValue("v", version).addValue("en", enabled)
                        .addValue("th", threshold).addValue("self", self).addValue("by", by, Types.OTHER).addValue("now", Timestamp.from(now))) == 1;
    }

    /** The pending or approved request of a document, if any (at most one by the unique index). */
    public Optional<Request> live(UUID tenantId, String type, UUID entityId) {
        return jdbc.query(REQUEST + " and r.approval_type = :type and r.entity_id = :e and r.status in ('PENDING', 'APPROVED') and r.used_at is null",
                new MapSqlParameterSource("t", tenantId).addValue("type", type).addValue("e", entityId), (rs, n) -> row(rs)).stream().findFirst();
    }

    /** Uses an approval up; false when it was used already. */
    public boolean markUsed(UUID tenantId, UUID id, UUID by, Instant now) {
        return jdbc.update("""
                update approval_request set used_at = :now, updated_at = :now, updated_by = :by, version = version + 1
                 where tenant_id = :t and id = :id and status = 'APPROVED' and used_at is null""",
                new MapSqlParameterSource("t", tenantId).addValue("id", id).addValue("by", by, Types.OTHER).addValue("now", Timestamp.from(now))) == 1;
    }

    /** Cancels a pending or approved request that was not used yet; false when it is already closed. */
    public boolean withdraw(UUID tenantId, UUID id, UUID by, Instant now) {
        return jdbc.update("""
                update approval_request set status = 'CANCELLED', decided_by = :by, decided_at = :now, updated_at = :now,
                       updated_by = :by, version = version + 1
                 where tenant_id = :t and id = :id and status in ('PENDING', 'APPROVED') and used_at is null""",
                new MapSqlParameterSource("t", tenantId).addValue("id", id).addValue("by", by, Types.OTHER).addValue("now", Timestamp.from(now))) == 1;
    }

    public UUID insert(UUID tenantId, String type, UUID entityId, String entityNo, UUID branchId, BigDecimal amount, String summary, UUID by, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into approval_request (id, tenant_id, approval_type, entity_id, entity_no, branch_id, amount, summary, requested_by, requested_at,
                    created_at, created_by, updated_at, updated_by)
                values (:id, :t, :type, :e, :no, :branch, :amt, :sum, :by, :now, :now, :by, :now, :by)""",
                new MapSqlParameterSource("id", id).addValue("t", tenantId).addValue("type", type).addValue("e", entityId).addValue("no", entityNo)
                        .addValue("branch", branchId, Types.OTHER).addValue("amt", amount).addValue("sum", summary).addValue("by", by).addValue("now", Timestamp.from(now)));
        return id;
    }

    public UUID insertFor(UUID tenantId, String type, UUID entityId, UUID subjectId, String entityNo, UUID branchId, BigDecimal amount, String summary, UUID by, Instant now) {
        UUID id = insert(tenantId, type, entityId, entityNo, branchId, amount, summary, by, now);
        jdbc.update("update approval_request set subject_id = :s where tenant_id = :t and id = :id", new MapSqlParameterSource("t", tenantId).addValue("id", id).addValue("s", subjectId));
        return id;
    }

    public Optional<UUID> subjectOf(UUID tenantId, UUID id) {
        return jdbc.query("select subject_id from approval_request where tenant_id = :t and id = :id and subject_id is not null", new MapSqlParameterSource("t", tenantId).addValue("id", id), (rs, n) -> rs.getObject(1, UUID.class)).stream().findFirst();
    }

    public boolean pendingFor(UUID tenantId, String type, UUID subjectId) {
        Boolean b = jdbc.queryForObject("select exists (select 1 from approval_request where tenant_id = :t and approval_type = :type and subject_id = :s and status = 'PENDING')",
                new MapSqlParameterSource("t", tenantId).addValue("type", type).addValue("s", subjectId), Boolean.class);
        return Boolean.TRUE.equals(b);
    }

    /** The waiting request of an entity, if any. */
    public Optional<Request> pending(UUID tenantId, String type, UUID entityId) {
        return live(tenantId, type, entityId).filter(r -> "PENDING".equals(r.status()));
    }

    public Optional<Request> find(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(REQUEST + " and r.id = :id" + (forUpdate ? " for update of r" : ""),
                new MapSqlParameterSource("t", tenantId).addValue("id", id), (rs, n) -> row(rs)).stream().findFirst();
    }

    private static String where(String type, String status, Decided decided, String like, UUID onlyBy, MapSqlParameterSource p) {
        StringBuilder w = new StringBuilder();
        if (type != null) {
            w.append(" and r.approval_type = :type");
            p.addValue("type", type);
        }
        if (status != null) {
            w.append(" and r.status = :status");
            p.addValue("status", status);
        }
        if (decided != null) {
            w.append(" and r.status in ('APPROVED', 'REJECTED') and r.decided_at >= :decidedFrom and r.decided_at < :decidedUntil");
            p.addValue("decidedFrom", Timestamp.from(decided.from())).addValue("decidedUntil", Timestamp.from(decided.until()));
        }
        if (onlyBy != null) {
            w.append(" and r.requested_by = :onlyBy");
            p.addValue("onlyBy", onlyBy);
        }
        if (like != null) {
            w.append(" and (lower(coalesce(r.entity_no, '')) like :like escape '\\' or lower(r.summary) like :like escape '\\')");
            p.addValue("like", like);
        }
        return w.toString();
    }

    public long count(UUID tenantId, String type, String status, Decided decided, String like, UUID onlyBy) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId);
        Long n = jdbc.queryForObject("select count(*) from approval_request r where r.tenant_id = :t" + where(type, status, decided, like, onlyBy, p), p, Long.class);
        return n == null ? 0 : n;
    }

    public List<Request> page(UUID tenantId, String type, String status, Decided decided, String like, UUID onlyBy, int offset, int size) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("offset", offset).addValue("size", size);
        return jdbc.query(REQUEST + where(type, status, decided, like, onlyBy, p) + " order by (r.status = 'PENDING') desc, r.requested_at desc, r.id desc offset :offset limit :size",
                p, (rs, n) -> row(rs));
    }

    public List<String[]> counts(UUID tenantId, String type, UUID onlyBy) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId);
        String w = "";
        if (type != null) {
            w = " and approval_type = :type";
            p.addValue("type", type);
        }
        if (onlyBy != null) {
            w += " and requested_by = :onlyBy";
            p.addValue("onlyBy", onlyBy);
        }
        return jdbc.query("select status, count(*) from approval_request where tenant_id = :t" + w + " group by status", p,
                (rs, n) -> new String[] { rs.getString(1), rs.getString(2) });
    }

    public boolean decide(UUID tenantId, UUID id, long version, String status, String note, UUID by, Instant now) {
        return jdbc.update("""
                update approval_request set status = :st, decided_by = :by, decided_at = :now, decision_note = :note, updated_at = :now, updated_by = :by,
                       version = version + 1
                 where tenant_id = :t and id = :id and version = :v and status = 'PENDING'""",
                new MapSqlParameterSource("t", tenantId).addValue("id", id).addValue("v", version).addValue("st", status).addValue("note", note)
                        .addValue("by", by, Types.OTHER).addValue("now", Timestamp.from(now))) == 1;
    }

    private static Request row(java.sql.ResultSet rs) throws java.sql.SQLException {
        Timestamp decided = rs.getTimestamp("decided_at");
        return new Request(rs.getObject("id", UUID.class), rs.getString("approval_type"), rs.getString("type_label"), rs.getObject("entity_id", UUID.class),
                rs.getString("entity_no"), rs.getObject("branch_id", UUID.class), rs.getBigDecimal("amount"), rs.getString("summary"), rs.getString("status"),
                rs.getObject("requested_by", UUID.class), rs.getTimestamp("requested_at").toInstant(), rs.getObject("decided_by", UUID.class),
                decided == null ? null : decided.toInstant(), rs.getString("decision_note"), rs.getLong("version"));
    }
}
