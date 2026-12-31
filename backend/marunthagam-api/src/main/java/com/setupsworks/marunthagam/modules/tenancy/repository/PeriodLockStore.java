package com.setupsworks.marunthagam.modules.tenancy.repository;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Period locks (PLT-23). Plain JDBC under RLS; every statement names the tenant. */
@Repository
public class PeriodLockStore {

    public record Lock(UUID id, UUID companyId, String companyName, LocalDate from, LocalDate to, String status, String note, Instant lockedAt, UUID lockedBy, Instant unlockedAt, UUID unlockedBy, String unlockReason, long version) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    PeriodLockStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static MapSqlParameterSource t(UUID tenantId) {
        return new MapSqlParameterSource("tenantId", tenantId);
    }

    private static final String SELECT = "select l.id, l.company_id, c.legal_name, l.from_date, l.to_date, l.status, l.note, l.locked_at, l.locked_by, l.unlocked_at, l.unlocked_by, l.unlock_reason, l.version "
            + "from period_lock l join company c on c.id = l.company_id and c.tenant_id = l.tenant_id ";

    private static Lock lock(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        Timestamp un = rs.getTimestamp(10);
        return new Lock(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getDate(4).toLocalDate(), rs.getDate(5).toLocalDate(), rs.getString(6), rs.getString(7), rs.getTimestamp(8).toInstant(),
                rs.getObject(9, UUID.class), un == null ? null : un.toInstant(), rs.getObject(11, UUID.class), rs.getString(12), rs.getLong(13));
    }

    public List<Lock> list(UUID tenantId, UUID companyId, String status) {
        MapSqlParameterSource p = t(tenantId);
        StringBuilder w = new StringBuilder("where l.tenant_id = :tenantId");
        if (companyId != null) {
            w.append(" and l.company_id = :c");
            p.addValue("c", companyId);
        }
        if (status != null) {
            w.append(" and l.status = :s");
            p.addValue("s", status);
        }
        return jdbc.query(SELECT + w + " order by l.from_date desc, l.locked_at desc", p, PeriodLockStore::lock);
    }

    public Optional<Lock> find(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(SELECT + "where l.tenant_id = :tenantId and l.id = :id" + (forUpdate ? " for update of l" : ""), t(tenantId).addValue("id", id), PeriodLockStore::lock).stream().findFirst();
    }

    public boolean companyExists(UUID tenantId, UUID companyId) {
        Long n = jdbc.queryForObject("select count(*) from company where tenant_id = :tenantId and id = :c", t(tenantId).addValue("c", companyId), Long.class);
        return n != null && n > 0;
    }

    public boolean overlaps(UUID tenantId, UUID companyId, LocalDate from, LocalDate to) {
        Long n = jdbc.queryForObject("select count(*) from period_lock where tenant_id = :tenantId and company_id = :c and status = 'LOCKED' and from_date <= :to and to_date >= :from",
                t(tenantId).addValue("c", companyId).addValue("from", Date.valueOf(from)).addValue("to", Date.valueOf(to)), Long.class);
        return n != null && n > 0;
    }

    public UUID insert(UUID tenantId, UUID companyId, LocalDate from, LocalDate to, String note, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("insert into period_lock (id, tenant_id, company_id, from_date, to_date, note, locked_at, locked_by, created_at, created_by, updated_at, updated_by) values (:id, :tenantId, :c, :from, :to, :note, :now, :u, :now, :u, :now, :u)",
                t(tenantId).addValue("id", id).addValue("c", companyId).addValue("from", Date.valueOf(from)).addValue("to", Date.valueOf(to)).addValue("note", note).addValue("now", Timestamp.from(now)).addValue("u", userId));
        return id;
    }

    public void unlock(UUID tenantId, UUID id, String reason, UUID userId, Instant now) {
        jdbc.update("update period_lock set status = 'UNLOCKED', unlocked_at = :now, unlocked_by = :u, unlock_reason = :r, updated_at = :now, updated_by = :u, version = version + 1 where tenant_id = :tenantId and id = :id",
                t(tenantId).addValue("id", id).addValue("r", reason).addValue("now", Timestamp.from(now)).addValue("u", userId));
    }

    /** The first locked range that holds the date for the branch's company (every company when the branch is null). */
    public Optional<Lock> covering(UUID tenantId, UUID branchId, LocalDate date) {
        return jdbc.query(SELECT + "where l.tenant_id = :tenantId and l.status = 'LOCKED' and :d between l.from_date and l.to_date and (cast(:b as uuid) is null or l.company_id = (select company_id from branch where tenant_id = :tenantId and id = :b)) order by l.from_date limit 1",
                t(tenantId).addValue("b", branchId, java.sql.Types.OTHER).addValue("d", Date.valueOf(date)), PeriodLockStore::lock).stream().findFirst();
    }
}
