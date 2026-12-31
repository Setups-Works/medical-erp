package com.setupsworks.marunthagam.modules.purchase.repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Agreed rates per supplier and medicine (PTY-11): plain JDBC under the caller's RLS tenant, filtering on tenant_id
 * as well. The list is every medicine that has an agreed rate with the supplier or was ever bought from it (a posted
 * purchase line); the last rate is the latest such line, never stored.
 */
@Repository
public class SupplierRateStore {

    public record Row(UUID itemId, String itemCode, String itemName, UUID rateId, BigDecimal agreedRate,
            Long rateVersion, Instant rateUpdatedAt, BigDecimal lastRate, LocalDate lastDate, String lastDocNo) {
    }

    public record Agreed(UUID id, BigDecimal rate, long version) {
    }

    private static final String LAST = """
            with last as (
              select distinct on (l.item_id) l.item_id, l.rate, i.doc_date, i.doc_no
                from purchase_line l
                join purchase_invoice i on i.id = l.invoice_id and i.tenant_id = l.tenant_id
               where l.tenant_id = :tenantId and i.party_id = :supplierId and i.status = 'POSTED'
               order by l.item_id, i.doc_date desc, i.posted_at desc, i.id desc, l.line_no desc)
            """;

    private static final String FROM = """
              from item m
              left join supplier_item_rate r on r.tenant_id = m.tenant_id and r.item_id = m.id
                                            and r.party_id = :supplierId
              left join last la on la.item_id = m.id
             where m.tenant_id = :tenantId and (r.id is not null or la.item_id is not null)""";

    private final NamedParameterJdbcTemplate jdbc;

    SupplierRateStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long count(UUID tenantId, UUID supplierId, String search) {
        MapSqlParameterSource p = scope(tenantId, supplierId);
        Long n = jdbc.queryForObject(LAST + "select count(*) " + FROM + filter(search, p), p, Long.class);
        return n == null ? 0 : n;
    }

    /** By medicine name; ties by id so pages never overlap. */
    public List<Row> page(UUID tenantId, UUID supplierId, String search, int offset, int limit) {
        MapSqlParameterSource p = scope(tenantId, supplierId).addValue("offset", offset).addValue("limit", limit);
        String where = filter(search, p);
        return jdbc.query(LAST + """
                select m.id, m.code, m.name, r.id as rate_id, r.agreed_rate, r.version as rate_version,
                       r.updated_at as rate_updated_at, la.rate as last_rate, la.doc_date as last_date,
                       la.doc_no as last_doc_no
                """ + FROM + where + " order by lower(m.name), m.id offset :offset limit :limit", p,
                (rs, n) -> new Row(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"),
                        rs.getObject("rate_id", UUID.class), rs.getBigDecimal("agreed_rate"),
                        (Long) rs.getObject("rate_version"),
                        rs.getTimestamp("rate_updated_at") == null ? null : rs.getTimestamp("rate_updated_at").toInstant(),
                        rs.getBigDecimal("last_rate"),
                        rs.getDate("last_date") == null ? null : rs.getDate("last_date").toLocalDate(),
                        rs.getString("last_doc_no")));
    }

    /** One medicine of the list (for the answer after a save), or empty when it has neither a rate nor a purchase. */
    public Optional<Row> one(UUID tenantId, UUID supplierId, UUID itemId) {
        MapSqlParameterSource p = scope(tenantId, supplierId).addValue("itemId", itemId);
        return jdbc.query(LAST + """
                select m.id, m.code, m.name, r.id as rate_id, r.agreed_rate, r.version as rate_version,
                       r.updated_at as rate_updated_at, la.rate as last_rate, la.doc_date as last_date,
                       la.doc_no as last_doc_no
                """ + FROM + " and m.id = :itemId", p,
                (rs, n) -> new Row(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"),
                        rs.getObject("rate_id", UUID.class), rs.getBigDecimal("agreed_rate"),
                        (Long) rs.getObject("rate_version"),
                        rs.getTimestamp("rate_updated_at") == null ? null : rs.getTimestamp("rate_updated_at").toInstant(),
                        rs.getBigDecimal("last_rate"),
                        rs.getDate("last_date") == null ? null : rs.getDate("last_date").toLocalDate(),
                        rs.getString("last_doc_no"))).stream().findFirst();
    }

    public Optional<Agreed> findAgreed(UUID tenantId, UUID supplierId, UUID itemId, boolean forUpdate) {
        return jdbc.query("""
                select id, agreed_rate, version from supplier_item_rate
                 where tenant_id = :tenantId and party_id = :supplierId and item_id = :itemId""" + (forUpdate ? " for update" : ""),
                scope(tenantId, supplierId).addValue("itemId", itemId),
                (rs, n) -> new Agreed(rs.getObject("id", UUID.class), rs.getBigDecimal("agreed_rate"),
                        rs.getLong("version"))).stream().findFirst();
    }

    public UUID insert(UUID tenantId, UUID supplierId, UUID itemId, BigDecimal rate, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into supplier_item_rate (id, tenant_id, party_id, item_id, agreed_rate, created_at, created_by,
                                                updated_at, updated_by)
                values (:id, :tenantId, :supplierId, :itemId, :rate, :now, :userId, :now, :userId)""",
                scope(tenantId, supplierId).addValue("id", id).addValue("itemId", itemId).addValue("rate", rate)
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
        return id;
    }

    public void updateRate(UUID tenantId, UUID id, BigDecimal rate, UUID userId, Instant now) {
        jdbc.update("""
                update supplier_item_rate set agreed_rate = :rate, updated_at = :now, updated_by = :userId,
                       version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("rate", rate)
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    public void delete(UUID tenantId, UUID id) {
        jdbc.update("delete from supplier_item_rate where tenant_id = :tenantId and id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id));
    }

    private static MapSqlParameterSource scope(UUID tenantId, UUID supplierId) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("supplierId", supplierId);
    }

    private static String filter(String search, MapSqlParameterSource p) {
        List<String> c = new ArrayList<>();
        if (search != null) {
            c.add("(lower(m.name) like :pattern escape '\\' or lower(m.code) like :pattern escape '\\')");
            p.addValue("pattern", "%" + search.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%")
                    .replace("_", "\\_") + "%");
        }
        return c.isEmpty() ? "" : " and " + String.join(" and ", c);
    }
}
