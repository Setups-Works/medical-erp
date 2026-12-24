package com.setupsworks.marunthagam.modules.pricing.repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** price_list and price_list_item (PRC-02), always filtered by the business. */
@Repository
public class PriceListStore {

    public record PriceList(UUID id, String name, boolean active, long items, long version) {
    }

    public record Rate(UUID itemId, String itemCode, String itemName, BigDecimal rate) {
    }

    private static final String LISTS = """
            select l.id, l.name, l.is_active, l.version,
                   (select count(*) from price_list_item i where i.tenant_id = l.tenant_id and i.price_list_id = l.id)
                       as items
              from price_list l
             where l.tenant_id = :tenantId""";

    private static final String RATES = """
              from price_list_item p
              join item i on i.tenant_id = p.tenant_id and i.id = p.item_id
             where p.tenant_id = :tenantId and p.price_list_id = :listId
               and (cast(:q as text) is null or lower(i.name) like :q or lower(coalesce(i.code, '')) like :q)""";

    private static final RowMapper<PriceList> LIST = (rs, n) -> new PriceList(rs.getObject("id", UUID.class),
            rs.getString("name"), rs.getBoolean("is_active"), rs.getLong("items"), rs.getLong("version"));

    private final NamedParameterJdbcTemplate jdbc;

    PriceListStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<PriceList> lists(UUID tenantId) {
        return jdbc.query(LISTS + " order by l.is_active desc, lower(l.name), l.id", tenant(tenantId), LIST);
    }

    public Optional<PriceList> list(UUID tenantId, UUID id) {
        return jdbc.query(LISTS + " and l.id = :id", tenant(tenantId).addValue("id", id), LIST).stream().findFirst();
    }

    public boolean insert(UUID tenantId, UUID id, String name, UUID by, Instant now) {
        return jdbc.update("""
                insert into price_list (id, tenant_id, name, is_active, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :name, true, :now, :by, :now, :by)
                on conflict do nothing""", stamp(tenantId, by, now).addValue("id", id).addValue("name", name)) == 1;
    }

    public boolean update(UUID tenantId, UUID id, String name, boolean active, long version, UUID by, Instant now) {
        return jdbc.update("""
                update price_list set name = :name, is_active = :active, updated_at = :now, updated_by = :by,
                       version = version + 1
                 where tenant_id = :tenantId and id = :id and version = :version""",
                stamp(tenantId, by, now).addValue("id", id).addValue("name", name).addValue("active", active)
                        .addValue("version", version)) == 1;
    }

    public long countRates(UUID tenantId, UUID listId, String like) {
        Long n = jdbc.queryForObject("select count(*) " + RATES, search(tenantId, listId, like), Long.class);
        return n == null ? 0 : n;
    }

    public List<Rate> rates(UUID tenantId, UUID listId, String like, long offset, int limit) {
        return jdbc.query("select p.item_id, i.code, i.name, p.rate " + RATES
                + " order by lower(i.name), p.item_id offset :offset limit :limit",
                search(tenantId, listId, like).addValue("offset", offset).addValue("limit", limit),
                (rs, n) -> new Rate(rs.getObject("item_id", UUID.class), rs.getString("code"), rs.getString("name"),
                        rs.getBigDecimal("rate")));
    }

    public Optional<BigDecimal> activeRate(UUID tenantId, UUID listId, UUID itemId) {
        return jdbc.queryForList("""
                select p.rate from price_list_item p
                  join price_list l on l.tenant_id = p.tenant_id and l.id = p.price_list_id and l.is_active
                 where p.tenant_id = :tenantId and p.price_list_id = :listId and p.item_id = :itemId""",
                tenant(tenantId).addValue("listId", listId).addValue("itemId", itemId), BigDecimal.class).stream()
                .findFirst();
    }

    public Optional<BigDecimal> rate(UUID tenantId, UUID listId, UUID itemId) {
        return jdbc.queryForList("select rate from price_list_item where tenant_id = :tenantId "
                + "and price_list_id = :listId and item_id = :itemId",
                tenant(tenantId).addValue("listId", listId).addValue("itemId", itemId), BigDecimal.class).stream()
                .findFirst();
    }

    public boolean itemExists(UUID tenantId, UUID itemId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from item where tenant_id = :tenantId and id = :itemId)",
                tenant(tenantId).addValue("itemId", itemId), Boolean.class));
    }

    public String itemName(UUID tenantId, UUID itemId) {
        return jdbc.queryForObject("select name from item where tenant_id = :tenantId and id = :itemId",
                tenant(tenantId).addValue("itemId", itemId), String.class);
    }

    public void setRate(UUID tenantId, UUID listId, UUID itemId, BigDecimal rate, UUID by, Instant now) {
        jdbc.update("""
                insert into price_list_item (price_list_id, tenant_id, item_id, rate, created_at, created_by,
                                             updated_at, updated_by)
                values (:listId, :tenantId, :itemId, :rate, :now, :by, :now, :by)
                on conflict (price_list_id, item_id) do update
                   set rate = excluded.rate, updated_at = excluded.updated_at, updated_by = excluded.updated_by,
                       version = price_list_item.version + 1""",
                stamp(tenantId, by, now).addValue("listId", listId).addValue("itemId", itemId).addValue("rate", rate));
    }

    public void removeRate(UUID tenantId, UUID listId, UUID itemId) {
        jdbc.update("delete from price_list_item where tenant_id = :tenantId and price_list_id = :listId "
                + "and item_id = :itemId", tenant(tenantId).addValue("listId", listId).addValue("itemId", itemId));
    }

    private static MapSqlParameterSource tenant(UUID tenantId) {
        return new MapSqlParameterSource("tenantId", tenantId);
    }

    private static MapSqlParameterSource stamp(UUID tenantId, UUID by, Instant now) {
        return tenant(tenantId).addValue("by", by, Types.OTHER).addValue("now", Timestamp.from(now));
    }

    private static MapSqlParameterSource search(UUID tenantId, UUID listId, String like) {
        return tenant(tenantId).addValue("listId", listId).addValue("q", like, Types.VARCHAR);
    }
}
