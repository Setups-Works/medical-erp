package com.setupsworks.marunthagam.modules.catalog.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import com.setupsworks.marunthagam.common.persistence.Uuids;

/**
 * Manufacturers and marketers (CAT-16): the company master the brands and medicines point at. Plain JDBC under the
 * caller's RLS tenant, filtering on {@code tenant_id} as well.
 */
@Repository
public class ManufacturerStore {

    public record Values(String name, boolean manufacturer, boolean marketer, String gstin, String contactPerson,
            String phone, String email, String address, boolean active) {
    }

    /** {@code brandCount}: brands made or sold by it; {@code itemCount}: medicines that name it as manufacturer. */
    public record Row(UUID id, Values values, long brandCount, long itemCount, Instant updatedAt, long version) {
    }

    public record Page(List<Row> rows, long total) {
    }

    private static final String SELECT = """
            select m.id, m.name, m.is_manufacturer, m.is_marketer, m.gstin, m.contact_person, m.phone, m.email,
                   m.address, m.is_active, m.updated_at, m.version,
                   (select count(*) from brand b where b.tenant_id = m.tenant_id
                       and (b.manufacturer_id = m.id or b.marketer_id = m.id)) as brand_count,
                   (select count(*) from item i where i.tenant_id = m.tenant_id and i.manufacturer_id = m.id) as item_count
              from manufacturer m where m.tenant_id = :tenantId""";

    private static final RowMapper<Row> ROW = (rs, n) -> new Row(rs.getObject("id", UUID.class),
            new Values(rs.getString("name"), rs.getBoolean("is_manufacturer"), rs.getBoolean("is_marketer"),
                    rs.getString("gstin"), rs.getString("contact_person"), rs.getString("phone"),
                    rs.getString("email"), rs.getString("address"), rs.getBoolean("is_active")),
            rs.getLong("brand_count"), rs.getLong("item_count"), rs.getTimestamp("updated_at").toInstant(),
            rs.getLong("version"));

    private final NamedParameterJdbcTemplate jdbc;

    ManufacturerStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Names, GSTINs and contact people containing {@code q}, names starting with it first. {@code role} MANUFACTURER or
     * MARKETER keeps only companies with that flag.
     */
    public Page page(UUID tenantId, String q, String role, Boolean active, int offset, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("active", active)
                .addValue("q", q == null ? null : like(q, false)).addValue("starts", q == null ? null : like(q, true))
                .addValue("offset", offset).addValue("limit", limit);
        String where = (q == null ? "" : " and (lower(m.name) like :q escape '\\' or lower(m.gstin) like :q escape '\\'"
                + " or lower(m.contact_person) like :q escape '\\')")
                + ("MANUFACTURER".equals(role) ? " and m.is_manufacturer" : "")
                + ("MARKETER".equals(role) ? " and m.is_marketer" : "")
                + (active == null ? "" : " and m.is_active = :active");
        Long total = jdbc.queryForObject("select count(*) from manufacturer m where m.tenant_id = :tenantId" + where,
                p, Long.class);
        String order = q == null ? " order by lower(m.name), m.id"
                : " order by (lower(m.name) like :starts escape '\\') desc, lower(m.name), m.id";
        return new Page(jdbc.query(SELECT + where + order + " offset :offset limit :limit", p, ROW),
                total == null ? 0 : total);
    }

    public Optional<Row> find(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(SELECT + " and m.id = :id" + (forUpdate ? " for update of m" : ""),
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), ROW).stream().findFirst();
    }

    public boolean nameTaken(UUID tenantId, String name, UUID exceptId) {
        Boolean taken = jdbc.queryForObject("""
                select exists (select 1 from manufacturer where tenant_id = :tenantId and lower(name) = lower(:name)
                                  and id <> :id)""", new MapSqlParameterSource("tenantId", tenantId)
                .addValue("name", name).addValue("id", exceptId == null ? new UUID(0, 0) : exceptId), Boolean.class);
        return Boolean.TRUE.equals(taken);
    }

    public boolean gstinTaken(UUID tenantId, String gstin, UUID exceptId) {
        Boolean taken = jdbc.queryForObject("""
                select exists (select 1 from manufacturer where tenant_id = :tenantId and gstin = :gstin
                                  and id <> :id)""", new MapSqlParameterSource("tenantId", tenantId)
                .addValue("gstin", gstin).addValue("id", exceptId == null ? new UUID(0, 0) : exceptId), Boolean.class);
        return Boolean.TRUE.equals(taken);
    }

    /** True when an active brand is made or sold by this company. */
    public boolean hasActiveBrands(UUID tenantId, UUID id) {
        Boolean has = jdbc.queryForObject("""
                select exists (select 1 from brand where tenant_id = :tenantId and is_active
                                  and (manufacturer_id = :id or marketer_id = :id))""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), Boolean.class);
        return Boolean.TRUE.equals(has);
    }

    public UUID insert(UUID tenantId, Values v, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into manufacturer (id, tenant_id, name, is_manufacturer, is_marketer, gstin, contact_person, phone,
                                          email, address, is_active, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :name, :manufacturer, :marketer, :gstin, :contactPerson, :phone, :email,
                        :address, :active, :now, :userId, :now, :userId)""", params(tenantId, id, v, userId, now));
        return id;
    }

    public void update(UUID tenantId, UUID id, Values v, UUID userId, Instant now) {
        jdbc.update("""
                update manufacturer set name = :name, is_manufacturer = :manufacturer, is_marketer = :marketer,
                       gstin = :gstin, contact_person = :contactPerson, phone = :phone, email = :email,
                       address = :address, is_active = :active, updated_at = :now, updated_by = :userId,
                       version = version + 1
                 where tenant_id = :tenantId and id = :id""", params(tenantId, id, v, userId, now));
    }

    private static MapSqlParameterSource params(UUID tenantId, UUID id, Values v, UUID userId, Instant now) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("name", v.name())
                .addValue("manufacturer", v.manufacturer()).addValue("marketer", v.marketer())
                .addValue("gstin", v.gstin()).addValue("contactPerson", v.contactPerson())
                .addValue("phone", v.phone()).addValue("email", v.email()).addValue("address", v.address())
                .addValue("active", v.active()).addValue("now", Timestamp.from(now)).addValue("userId", userId);
    }

    /** A LIKE pattern for the text with %, _ and \ taken literally. */
    private static String like(String q, boolean startsWith) {
        String escaped = q.toLowerCase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return (startsWith ? "" : "%") + escaped + "%";
    }
}
