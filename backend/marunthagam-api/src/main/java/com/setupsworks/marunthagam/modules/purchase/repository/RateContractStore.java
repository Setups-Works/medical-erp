package com.setupsworks.marunthagam.modules.purchase.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Distributor rate contracts (PTY-14): plain JDBC under the caller's RLS tenant, filtering on tenant_id as well. */
@Repository
public class RateContractStore {

    public record Contract(UUID id, UUID supplierId, UUID itemId, String itemCode, String itemName,
            BigDecimal agreedRate, BigDecimal discountPct, BigDecimal schemeBuy, BigDecimal schemeFree,
            Integer creditDays, LocalDate validFrom, LocalDate validTo, String notes, long version) {
    }

    private static final String SELECT = """
            select c.id, c.party_id, c.item_id, m.code, m.name, c.agreed_rate, c.discount_pct, c.scheme_buy,
                   c.scheme_free, c.credit_days, c.valid_from, c.valid_to, c.notes, c.version
              from supplier_rate_contract c
              join item m on m.tenant_id = c.tenant_id and m.id = c.item_id
             where c.tenant_id = :tenantId""";

    private static final RowMapper<Contract> ROW = (rs, n) -> new Contract(rs.getObject("id", UUID.class),
            rs.getObject("party_id", UUID.class), rs.getObject("item_id", UUID.class), rs.getString("code"),
            rs.getString("name"), rs.getBigDecimal("agreed_rate"), rs.getBigDecimal("discount_pct"),
            rs.getBigDecimal("scheme_buy"), rs.getBigDecimal("scheme_free"), (Integer) rs.getObject("credit_days"),
            rs.getObject("valid_from", LocalDate.class), rs.getObject("valid_to", LocalDate.class),
            rs.getString("notes"), rs.getLong("version"));

    private final NamedParameterJdbcTemplate jdbc;

    RateContractStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Contract> forSupplier(UUID tenantId, UUID supplierId) {
        return jdbc.query(SELECT + " and c.party_id = :supplier order by m.name, c.valid_from desc, c.id limit 500",
                new MapSqlParameterSource("tenantId", tenantId).addValue("supplier", supplierId), ROW);
    }

    public Optional<Contract> find(UUID tenantId, UUID id, boolean lock) {
        return jdbc.query(SELECT + " and c.id = :id" + (lock ? " for update of c" : ""),
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), ROW).stream().findFirst();
    }

    /** The contracts of these medicines that cover {@code on}, newest start first. */
    public List<Contract> valid(UUID tenantId, UUID supplierId, Collection<UUID> itemIds, LocalDate on) {
        if (itemIds.isEmpty()) {
            return List.of();
        }
        return jdbc.query(SELECT + """
                \s and c.party_id = :supplier and c.item_id in (:items) and c.valid_from <= :on
                 and (c.valid_to is null or c.valid_to >= :on) order by c.valid_from desc, c.id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("supplier", supplierId)
                        .addValue("items", itemIds).addValue("on", Date.valueOf(on)), ROW);
    }

    /** The contracts of these medicines that cover {@code on}, with every active supplier. */
    public List<Contract> validForItems(UUID tenantId, Collection<UUID> itemIds, LocalDate on) {
        if (itemIds.isEmpty()) {
            return List.of();
        }
        return jdbc.query(SELECT + """
                \s and c.item_id in (:items) and c.valid_from <= :on and (c.valid_to is null or c.valid_to >= :on)
                 and exists (select 1 from party p where p.tenant_id = c.tenant_id and p.id = c.party_id and p.is_active)
                 order by c.valid_from desc, c.id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("items", itemIds).addValue("on", Date.valueOf(on)), ROW);
    }

    /** Takes a per-supplier-and-medicine lock so two saves cannot both pass the overlap check. */
    public void lockPair(UUID tenantId, UUID supplierId, UUID itemId) {
        jdbc.queryForList("select pg_advisory_xact_lock(hashtextextended(:key, 0))",
                new MapSqlParameterSource("key", "rate_contract:" + tenantId + ":" + supplierId + ":" + itemId));
    }

    public boolean overlaps(UUID tenantId, UUID supplierId, UUID itemId, UUID exceptId, LocalDate from, LocalDate to) {
        Integer n = jdbc.queryForObject("""
                select count(*) from supplier_rate_contract
                 where tenant_id = :tenantId and party_id = :supplier and item_id = :item
                   and (cast(:except as uuid) is null or id <> :except)
                   and valid_from <= coalesce(cast(:to as date), 'infinity'::date)
                   and :from <= coalesce(valid_to, 'infinity'::date)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("supplier", supplierId)
                        .addValue("item", itemId).addValue("except", exceptId, Types.OTHER)
                        .addValue("from", Date.valueOf(from)).addValue("to", to == null ? null : Date.valueOf(to),
                                Types.DATE), Integer.class);
        return n != null && n > 0;
    }

    public void insert(UUID tenantId, Contract c, UUID userId, Instant now) {
        jdbc.update("""
                insert into supplier_rate_contract (id, tenant_id, party_id, item_id, agreed_rate, discount_pct,
                    scheme_buy, scheme_free, credit_days, valid_from, valid_to, notes, created_at, created_by,
                    updated_at, updated_by)
                values (:id, :tenantId, :supplier, :item, :rate, :disc, :buy, :free, :days, :from, :to, :notes, :now,
                    :by, :now, :by)""", params(tenantId, c, userId, now));
    }

    public void update(UUID tenantId, Contract c, UUID userId, Instant now) {
        jdbc.update("""
                update supplier_rate_contract set agreed_rate = :rate, discount_pct = :disc, scheme_buy = :buy,
                       scheme_free = :free, credit_days = :days, valid_from = :from, valid_to = :to, notes = :notes,
                       updated_at = :now, updated_by = :by, version = version + 1
                 where tenant_id = :tenantId and id = :id""", params(tenantId, c, userId, now));
    }

    public void delete(UUID tenantId, UUID id) {
        jdbc.update("delete from supplier_rate_contract where tenant_id = :tenantId and id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id));
    }

    private static MapSqlParameterSource params(UUID tenantId, Contract c, UUID userId, Instant now) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("id", c.id())
                .addValue("supplier", c.supplierId()).addValue("item", c.itemId())
                .addValue("rate", c.agreedRate(), Types.NUMERIC).addValue("disc", c.discountPct())
                .addValue("buy", c.schemeBuy(), Types.NUMERIC).addValue("free", c.schemeFree(), Types.NUMERIC)
                .addValue("days", c.creditDays(), Types.INTEGER).addValue("from", Date.valueOf(c.validFrom()))
                .addValue("to", c.validTo() == null ? null : Date.valueOf(c.validTo()), Types.DATE)
                .addValue("notes", c.notes(), Types.VARCHAR).addValue("now", Timestamp.from(now))
                .addValue("by", userId, Types.OTHER);
    }
}
