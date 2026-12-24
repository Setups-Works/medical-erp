package com.setupsworks.marunthagam.modules.tenancy.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@code branch_clone} (the history of clones) and the branch lookups the Clone set-up page needs (PLT-31). */
@Repository
public class BranchCloneStore {

    public record Branch(UUID id, String name, String code, String company, boolean headOffice) {
    }

    public record Log(UUID id, UUID sourceId, String sourceName, UUID targetId, String targetName, String result, long copied, String by, Instant at) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    BranchCloneStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Branch> branches(UUID tenantId) {
        return jdbc.query("select b.id, b.name, b.code, c.legal_name, b.is_head_office from branch b join company c on c.id = b.company_id where b.tenant_id = :t order by b.is_head_office desc, b.name", new MapSqlParameterSource("t", tenantId),
                (rs, n) -> new Branch(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBoolean(5)));
    }

    private static final String LOG_SQL = "select l.id, l.source_branch_id, s.name, l.target_branch_id, t.name, l.result::text, l.copied_total, u.full_name, l.cloned_at from branch_clone l join branch s on s.id = l.source_branch_id join branch t on t.id = l.target_branch_id left join app_user u on u.id = l.cloned_by where l.tenant_id = :t";

    private static Log log(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Log(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getObject(4, UUID.class), rs.getString(5), rs.getString(6), rs.getLong(7), rs.getString(8), rs.getTimestamp(9).toInstant());
    }

    public List<Log> history(UUID tenantId, int limit, int offset) {
        return jdbc.query(LOG_SQL + " order by l.cloned_at desc, l.id limit :lim offset :off", new MapSqlParameterSource("t", tenantId).addValue("lim", limit).addValue("off", offset), (rs, n) -> log(rs));
    }

    public Optional<Log> find(UUID tenantId, UUID id) {
        return jdbc.query(LOG_SQL + " and l.id = :id", new MapSqlParameterSource("t", tenantId).addValue("id", id), (rs, n) -> log(rs)).stream().findFirst();
    }

    public long count(UUID tenantId) {
        return jdbc.queryForObject("select count(*) from branch_clone where tenant_id = :t", new MapSqlParameterSource("t", tenantId), Long.class);
    }

    public void insert(UUID tenantId, UUID id, UUID source, UUID target, String kindsJson, String resultJson, long copied, UUID by, Instant now) {
        jdbc.update("insert into branch_clone (id, tenant_id, source_branch_id, target_branch_id, kinds, result, copied_total, cloned_by, cloned_at) values (:id, :t, :s, :g, cast(:k as jsonb), cast(:r as jsonb), :c, :by, :now)",
                new MapSqlParameterSource("id", id).addValue("t", tenantId).addValue("s", source).addValue("g", target).addValue("k", kindsJson).addValue("r", resultJson).addValue("c", copied).addValue("by", by).addValue("now", Timestamp.from(now)));
    }
}
