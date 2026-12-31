package com.setupsworks.marunthagam.modules.purchase.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@code supplier_offer_list} and {@code supplier_offer} (PUR-18), under the caller's RLS tenant and filtering on it too. */
@Repository
public class SupplierOfferStore {

    public record ListRow(UUID id, UUID supplierId, String supplierName, LocalDate asOf, LocalDate validTo, String fileName,
            String columns, int lineCount, int unmatched, Instant updatedAt, long version) {
    }

    public record Line(UUID id, int lineNo, String code, String name, String packLabel, String manufacturer, UUID itemId,
            String matchedBy, BigDecimal rate, BigDecimal discountPct, BigDecimal schemeBuy, BigDecimal schemeFree,
            BigDecimal stockQty) {
    }

    public record LineRow(Line line, UUID supplierId, String supplierName, LocalDate asOf, String itemName) {
    }

    private static final String LISTS = """
            select l.*, p.name as supplier_name,
                   (select count(*) from supplier_offer o where o.tenant_id = l.tenant_id and o.list_id = l.id) as line_count,
                   (select count(*) from supplier_offer o where o.tenant_id = l.tenant_id and o.list_id = l.id
                       and o.item_id is null) as unmatched
              from supplier_offer_list l join party p on p.tenant_id = l.tenant_id and p.id = l.party_id
             where l.tenant_id = :t""";

    private static final String LINES = """
            select o.*, l.party_id, l.as_of, p.name as supplier_name, i.name as item_name
              from supplier_offer o
              join supplier_offer_list l on l.tenant_id = o.tenant_id and l.id = o.list_id
              join party p on p.tenant_id = l.tenant_id and p.id = l.party_id
              left join item i on i.tenant_id = o.tenant_id and i.id = o.item_id
             where o.tenant_id = :t""";

    /** Still valid, from an active supplier, and not a medicine we stopped buying. */
    private static final String LIVE = """
            \s and l.valid_to >= :today and p.is_active
             and (o.item_id is null or (i.is_active and i.discontinued_at is null))""";

    private final NamedParameterJdbcTemplate jdbc;

    SupplierOfferStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<ListRow> lists(UUID tenantId) {
        return jdbc.query(LISTS + " order by lower(p.name), l.id", tenant(tenantId), SupplierOfferStore::listRow);
    }

    public Optional<ListRow> list(UUID tenantId, UUID supplierId) {
        return jdbc.query(LISTS + " and l.party_id = :party", tenant(tenantId).addValue("party", supplierId),
                SupplierOfferStore::listRow).stream().findFirst();
    }

    /** Makes or renews the supplier's one list and locks it until the transaction ends; returns its id. */
    public UUID saveList(UUID id, UUID tenantId, UUID supplierId, LocalDate asOf, LocalDate validTo, String fileName,
            String columns, UUID userId, Instant now) {
        return jdbc.queryForObject("""
                insert into supplier_offer_list (id, tenant_id, party_id, as_of, valid_to, file_name, columns, created_at,
                                                 created_by, updated_at, updated_by)
                values (:id, :t, :party, :asOf, :validTo, :file, cast(:columns as jsonb), :now, :by, :now, :by)
                on conflict (tenant_id, party_id) do update set as_of = excluded.as_of, valid_to = excluded.valid_to,
                       file_name = excluded.file_name, columns = excluded.columns, updated_at = excluded.updated_at,
                       updated_by = excluded.updated_by, version = supplier_offer_list.version + 1
                returning id""", tenant(tenantId).addValue("id", id).addValue("party", supplierId)
                .addValue("asOf", Date.valueOf(asOf)).addValue("validTo", Date.valueOf(validTo))
                .addValue("file", fileName, Types.VARCHAR).addValue("columns", columns)
                .addValue("now", Timestamp.from(now)).addValue("by", userId, Types.OTHER), UUID.class);
    }

    /** Lines a person matched by hand, so a new list of the same supplier keeps the answer. */
    public List<Line> matchedByPerson(UUID tenantId, UUID listId) {
        return jdbc.query(LINES + " and o.list_id = :list and o.matched_by = 'PERSON'",
                tenant(tenantId).addValue("list", listId), (rs, n) -> line(rs));
    }

    public void replaceLines(UUID tenantId, UUID listId, List<Line> lines, UUID userId, Instant now) {
        jdbc.update("delete from supplier_offer where tenant_id = :t and list_id = :list", tenant(tenantId).addValue("list", listId));
        jdbc.batchUpdate("""
                insert into supplier_offer (id, tenant_id, list_id, line_no, supplier_code, name, pack_label, manufacturer,
                    item_id, matched_by, rate, discount_pct, scheme_buy, scheme_free, stock_qty, created_at, created_by,
                    updated_at, updated_by)
                values (:id, :t, :list, :no, :code, :name, :pack, :maker, :item, :how, :rate, :pct, :buy, :free, :stock,
                    :now, :by, :now, :by)""", lines.stream().map(l -> tenant(tenantId).addValue("id", l.id())
                .addValue("list", listId).addValue("no", l.lineNo()).addValue("code", l.code(), Types.VARCHAR)
                .addValue("name", l.name()).addValue("pack", l.packLabel(), Types.VARCHAR)
                .addValue("maker", l.manufacturer(), Types.VARCHAR).addValue("item", l.itemId(), Types.OTHER)
                .addValue("how", l.matchedBy(), Types.VARCHAR).addValue("rate", l.rate()).addValue("pct", l.discountPct())
                .addValue("buy", l.schemeBuy(), Types.NUMERIC).addValue("free", l.schemeFree(), Types.NUMERIC)
                .addValue("stock", l.stockQty(), Types.NUMERIC).addValue("now", Timestamp.from(now))
                .addValue("by", userId, Types.OTHER)).toArray(MapSqlParameterSource[]::new));
    }

    /**
     * The one active medicine with the same name. Pack and manufacturer rule a medicine out only when both sides name
     * them; two medicines that fit leave the line for a person.
     */
    public int matchByName(UUID tenantId, UUID listId) {
        return jdbc.update("""
                update supplier_offer o set item_id = f.item_id, matched_by = 'NAME'
                  from (select x.id, min(i.id::text)::uuid as item_id
                          from supplier_offer x
                          join item i on i.tenant_id = x.tenant_id and lower(btrim(i.name)) = lower(x.name)
                                     and i.is_active and i.discontinued_at is null
                                     and (x.pack_label is null or i.pack_label is null
                                          or lower(btrim(i.pack_label)) = lower(x.pack_label))
                          left join manufacturer m on m.tenant_id = i.tenant_id and m.id = i.manufacturer_id
                         where x.tenant_id = :t and x.list_id = :list and x.item_id is null
                           and (x.manufacturer is null or m.name is null or lower(btrim(m.name)) = lower(x.manufacturer))
                         group by x.id having count(*) = 1) f
                 where o.tenant_id = :t and o.id = f.id""", tenant(tenantId).addValue("list", listId));
    }

    public List<LineRow> lines(UUID tenantId, UUID supplierId, boolean unmatchedOnly, long offset, int size) {
        return jdbc.query(LINES + " and l.party_id = :party" + (unmatchedOnly ? " and o.item_id is null" : "")
                + " order by o.line_no offset :offset limit :size", tenant(tenantId).addValue("party", supplierId)
                .addValue("offset", offset).addValue("size", size), SupplierOfferStore::lineRow);
    }

    public Optional<LineRow> line(UUID tenantId, UUID id) {
        return jdbc.query(LINES + " and o.id = :id", tenant(tenantId).addValue("id", id), SupplierOfferStore::lineRow)
                .stream().findFirst();
    }

    public void match(UUID tenantId, UUID id, UUID itemId, UUID userId, Instant now) {
        jdbc.update("""
                update supplier_offer set item_id = :item, matched_by = 'PERSON', updated_at = :now, updated_by = :by,
                       version = version + 1 where tenant_id = :t and id = :id""", tenant(tenantId).addValue("id", id)
                .addValue("item", itemId).addValue("now", Timestamp.from(now)).addValue("by", userId, Types.OTHER));
    }

    public boolean delete(UUID tenantId, UUID supplierId, long version) {
        return jdbc.update("delete from supplier_offer_list where tenant_id = :t and party_id = :party and version = :version",
                tenant(tenantId).addValue("party", supplierId).addValue("version", version)) == 1;
    }

    public List<LineRow> search(UUID tenantId, String text, Collection<UUID> itemIds, LocalDate today, int limit) {
        String q = text.toLowerCase(Locale.ROOT);
        String like = "%" + q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        MapSqlParameterSource p = live(tenantId, today).addValue("q", q).addValue("like", like).addValue("limit", limit);
        List<LineRow> found = new ArrayList<>(jdbc.query(LINES + LIVE
                + " and (lower(o.name) like :like escape '\\' or lower(o.supplier_code) = :q) order by lower(o.name), o.id limit :limit",
                p, SupplierOfferStore::lineRow));
        Set<UUID> seen = new HashSet<>(found.stream().map(r -> r.line().id()).toList());
        listed(tenantId, itemIds, today).stream().filter(r -> seen.add(r.line().id())).forEach(found::add);
        return found;
    }

    /** Every valid offer of these medicines. */
    public List<LineRow> listed(UUID tenantId, Collection<UUID> itemIds, LocalDate today) {
        return itemIds.isEmpty() ? List.of() : jdbc.query(LINES + LIVE + " and o.item_id in (:items) order by lower(o.name), o.id",
                live(tenantId, today).addValue("items", itemIds), SupplierOfferStore::lineRow);
    }

    public List<LineRow> live(UUID tenantId, Collection<UUID> ids, LocalDate today) {
        return ids.isEmpty() ? List.of() : jdbc.query(LINES + LIVE + " and o.id in (:ids)",
                live(tenantId, today).addValue("ids", ids), SupplierOfferStore::lineRow);
    }

    public int repointItem(UUID tenantId, UUID keepId, UUID mergedId) {
        return jdbc.update("update supplier_offer set item_id = :keep, version = version + 1 where tenant_id = :t and item_id = :merged",
                tenant(tenantId).addValue("keep", keepId).addValue("merged", mergedId));
    }

    /** The merged supplier's list, unless the survivor has its own. */
    public int repointSupplier(UUID tenantId, UUID keepId, UUID mergedId) {
        return jdbc.update("""
                update supplier_offer_list l set party_id = :keep, version = version + 1
                 where l.tenant_id = :t and l.party_id = :merged and not exists (select 1 from supplier_offer_list k
                        where k.tenant_id = l.tenant_id and k.party_id = :keep)""",
                tenant(tenantId).addValue("keep", keepId).addValue("merged", mergedId));
    }

    public long countSupplier(UUID tenantId, UUID supplierId) {
        Long n = jdbc.queryForObject("select count(*) from supplier_offer_list where tenant_id = :t and party_id = :party",
                tenant(tenantId).addValue("party", supplierId), Long.class);
        return n == null ? 0 : n;
    }

    private static MapSqlParameterSource tenant(UUID tenantId) {
        return new MapSqlParameterSource("t", tenantId);
    }

    private static MapSqlParameterSource live(UUID tenantId, LocalDate today) {
        return tenant(tenantId).addValue("today", Date.valueOf(today));
    }

    private static ListRow listRow(ResultSet rs, int n) throws SQLException {
        return new ListRow(rs.getObject("id", UUID.class), rs.getObject("party_id", UUID.class), rs.getString("supplier_name"),
                rs.getObject("as_of", LocalDate.class), rs.getObject("valid_to", LocalDate.class), rs.getString("file_name"),
                rs.getString("columns"), rs.getInt("line_count"), rs.getInt("unmatched"),
                rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));
    }

    private static LineRow lineRow(ResultSet rs, int n) throws SQLException {
        return new LineRow(line(rs), rs.getObject("party_id", UUID.class), rs.getString("supplier_name"),
                rs.getObject("as_of", LocalDate.class), rs.getString("item_name"));
    }

    private static Line line(ResultSet rs) throws SQLException {
        return new Line(rs.getObject("id", UUID.class), rs.getInt("line_no"), rs.getString("supplier_code"),
                rs.getString("name"), rs.getString("pack_label"), rs.getString("manufacturer"),
                rs.getObject("item_id", UUID.class), rs.getString("matched_by"), rs.getBigDecimal("rate"),
                rs.getBigDecimal("discount_pct"), rs.getBigDecimal("scheme_buy"), rs.getBigDecimal("scheme_free"),
                rs.getBigDecimal("stock_qty"));
    }
}
