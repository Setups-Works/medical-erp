package com.setupsworks.marunthagam.modules.party.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Party merge (PTY-31): the party rows being merged (locked, compared, marked merged), the candidate list and the
 * counts of the party's own linked records. Plain JDBC under the RLS tenant; every query also filters on
 * {@code tenant_id}. Doctors are never part of a merge, so every query is limited to SUPPLIER, CUSTOMER, RETAILER.
 */
@Repository
public class PartyMergeStore {

    /** Everything the side-by-side comparison shows, plus what the rules need (type, state, version). */
    public record PartyRow(UUID id, String type, String code, String name, String printName, String gstin,
            String stateCode, String phone, Integer creditDays, BigDecimal creditLimit, String registrationType,
            String partyKind, String city, BigDecimal openingBalance, String openingSide, String groupName,
            BigDecimal discountPct, boolean active, UUID mergedIntoId, long version) {
    }

    public record Candidate(UUID id, String code, String name, String gstin, String city, boolean active,
            long version) {
    }

    public record MergedInto(UUID id, String name) {
    }

    private static final String SELECT = """
            select p.id, p.party_type, p.code, p.name, p.print_name, p.gstin, p.state_code, p.phone, p.credit_days,
                   p.credit_limit, p.registration_type, p.party_kind, p.opening_balance, p.opening_side,
                   p.discount_pct, p.is_active, p.merged_into_id, p.version, g.name as group_name,
                   (select a.city from party_address a where a.tenant_id = p.tenant_id and a.party_id = p.id
                       and a.address_type = 'BILLING') as city
              from party p
              left join party_group g on g.id = p.party_group_id and g.tenant_id = p.tenant_id
             where p.tenant_id = :tenantId and p.party_type in ('SUPPLIER', 'CUSTOMER', 'RETAILER')""";

    private final NamedParameterJdbcTemplate jdbc;

    PartyMergeStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The party without a lock (preview); empty for a doctor, an unknown id or another tenant's id. */
    public Optional<PartyRow> find(UUID tenantId, UUID id) {
        return jdbc.query(SELECT + " and p.id = :id", new MapSqlParameterSource("tenantId", tenantId)
                .addValue("id", id), (rs, n) -> row(rs)).stream().findFirst();
    }

    /**
     * Locks the parties of {@code ids} (given in ascending order by the caller) one by one, so two merges of the same
     * pair in opposite directions queue instead of deadlocking. Missing ones are simply not in the result.
     */
    public List<PartyRow> lockInOrder(UUID tenantId, UUID first, UUID second) {
        List<PartyRow> rows = new ArrayList<>();
        for (UUID id : List.of(first, second)) {
            // "for update of p" locks only the party row, not the group it joins.
            jdbc.query(SELECT + " and p.id = :id for update of p", new MapSqlParameterSource("tenantId", tenantId)
                    .addValue("id", id), (rs, n) -> row(rs)).stream().findFirst().ifPresent(rows::add);
        }
        return rows;
    }

    /** Makes the party inactive and points it at the survivor; the caller locked the row and checked the version. */
    public void markMerged(UUID tenantId, UUID id, UUID keepId, UUID userId, Instant now) {
        jdbc.update("""
                update party set is_active = false, merged_into_id = :keepId, merged_at = :now, merged_by = :userId,
                       updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""", params(tenantId, id, userId, now).addValue("keepId", keepId));
    }

    /** The survivor's version goes up so a stale form of it can't be saved over the merge. */
    public void touch(UUID tenantId, UUID id, UUID userId, Instant now) {
        jdbc.update("""
                update party set updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""", params(tenantId, id, userId, now));
    }

    public Optional<MergedInto> mergedInto(UUID tenantId, UUID id) {
        return jdbc.query("""
                select s.id, s.name from party p join party s on s.id = p.merged_into_id and s.tenant_id = p.tenant_id
                 where p.tenant_id = :tenantId and p.id = :id""", new MapSqlParameterSource("tenantId", tenantId)
                .addValue("id", id), (rs, n) -> new MergedInto(rs.getObject("id", UUID.class), rs.getString("name")))
                .stream().findFirst();
    }

    /** Parties of one type that were not merged away, for the two pickers. Search over name, code, GSTIN, phone. */
    public long countCandidates(UUID tenantId, String type, String search) {
        MapSqlParameterSource p = new MapSqlParameterSource();
        Long n = jdbc.queryForObject("select count(*) from party p where " + candidateWhere(tenantId, type, search, p),
                p, Long.class);
        return n == null ? 0 : n;
    }

    public List<Candidate> candidates(UUID tenantId, String type, String search, int offset, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource();
        String where = candidateWhere(tenantId, type, search, p);
        String order = search == null ? "lower(p.name), p.id"
                : "(lower(p.name) like :prefix escape '\\') desc, lower(p.name), p.id";
        if (search != null) {
            p.addValue("prefix", escape(search) + "%");
        }
        p.addValue("offset", offset).addValue("limit", limit);
        return jdbc.query("""
                select p.id, p.code, p.name, p.gstin, p.is_active, p.version,
                       (select a.city from party_address a where a.tenant_id = p.tenant_id and a.party_id = p.id
                           and a.address_type = 'BILLING') as city
                  from party p where\s""" + where + " order by " + order + " offset :offset limit :limit", p,
                (rs, n) -> new Candidate(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"),
                        rs.getString("gstin"), rs.getString("city"), rs.getBoolean("is_active"), rs.getLong("version")));
    }

    /** What the party itself holds that a merge leaves where it is (the module's own linked records). */
    public long countContacts(UUID tenantId, UUID partyId) {
        return count("party_contact", tenantId, partyId);
    }

    public long countAddresses(UUID tenantId, UUID partyId) {
        return count("party_address", tenantId, partyId);
    }

    public long countLicences(UUID tenantId, UUID partyId) {
        return count("party_licence", tenantId, partyId);
    }

    /**
     * Moves the merged party's licences to the survivor, except a licence the survivor already holds (same kind, form
     * and number): that one stays on the merged party. Reminders follow the licence id, so they continue.
     */
    public int moveLicences(UUID tenantId, UUID keepId, UUID mergedId) {
        return jdbc.update("""
                update party_licence l set party_id = :keepId
                 where l.tenant_id = :tenantId and l.party_id = :mergedId
                   and not exists (select 1 from party_licence k where k.tenant_id = l.tenant_id
                        and k.party_id = :keepId and k.kind = l.kind and coalesce(k.form, '') = coalesce(l.form, '')
                        and lower(btrim(k.number)) = lower(btrim(l.number)))""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("keepId", keepId)
                        .addValue("mergedId", mergedId));
    }

    private long count(String table, UUID tenantId, UUID partyId) {
        // table is one of the three fixed names above, never user input.
        Long n = jdbc.queryForObject("select count(*) from " + table + " where tenant_id = :tenantId and party_id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", partyId), Long.class);
        return n == null ? 0 : n;
    }

    private static String candidateWhere(UUID tenantId, String type, String search, MapSqlParameterSource p) {
        p.addValue("tenantId", tenantId).addValue("type", type);
        String where = "p.tenant_id = :tenantId and p.party_type = :type and p.merged_into_id is null";
        if (search != null) {
            where += " and (lower(p.name) like :pattern escape '\\' or lower(p.code) like :pattern escape '\\'"
                    + " or lower(p.gstin) like :pattern escape '\\' or p.phone like :pattern escape '\\')";
            p.addValue("pattern", "%" + escape(search) + "%");
        }
        return where;
    }

    private static String escape(String s) {
        return s.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static MapSqlParameterSource params(UUID tenantId, UUID id, UUID userId, Instant now) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("id", id)
                .addValue("userId", userId, java.sql.Types.OTHER).addValue("now", Timestamp.from(now));
    }

    private static PartyRow row(ResultSet rs) throws SQLException {
        return new PartyRow(rs.getObject("id", UUID.class), rs.getString("party_type"), rs.getString("code"),
                rs.getString("name"), rs.getString("print_name"), rs.getString("gstin"), rs.getString("state_code"),
                rs.getString("phone"), (Integer) rs.getObject("credit_days"), rs.getBigDecimal("credit_limit"),
                rs.getString("registration_type"), rs.getString("party_kind"), rs.getString("city"),
                rs.getBigDecimal("opening_balance"), rs.getString("opening_side"), rs.getString("group_name"),
                rs.getBigDecimal("discount_pct"), rs.getBoolean("is_active"),
                rs.getObject("merged_into_id", UUID.class), rs.getLong("version"));
    }
}
