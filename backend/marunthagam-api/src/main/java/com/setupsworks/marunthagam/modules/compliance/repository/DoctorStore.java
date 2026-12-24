package com.setupsworks.marunthagam.modules.compliance.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** The tenant's doctors: plain JDBC under the caller's RLS tenant, filtering on tenant_id as well. */
@Repository
public class DoctorStore {

    /** What a doctor holds; text is already tidied and blank is null. */
    public record Values(String name, String qualification, String regNo, String councilState, String specialisation,
            String clinic, String phone, String line1, String line2, String pincode, String stateCode, String district,
            String city, boolean active) {
    }

    public record Row(UUID id, Values values, Instant updatedAt, long version) {
    }

    public record Page(List<Row> rows, long total) {
    }

    private static final String SELECT = "select id, name, qualification, reg_no, council_state, specialisation, "
            + "clinic, phone, address_line1, address_line2, pincode, state_code, district, city, is_active, "
            + "updated_at, version from doctor where tenant_id = :tenantId";

    private final NamedParameterJdbcTemplate jdbc;

    DoctorStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Name, registration no., clinic or phone containing {@code q}; names starting with it first, then by name. */
    public Page page(UUID tenantId, String q, Boolean active, int offset, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("active", active)
                .addValue("q", q == null ? null : like(q, false)).addValue("starts", q == null ? null : like(q, true))
                .addValue("offset", offset).addValue("limit", limit);
        String where = (q == null ? "" : " and (lower(name) like :q escape '\\' or lower(reg_no) like :q escape '\\'"
                + " or lower(clinic) like :q escape '\\' or phone like :q escape '\\')")
                + (active == null ? "" : " and is_active = :active");
        Long total = jdbc.queryForObject("select count(*) from doctor where tenant_id = :tenantId" + where, p,
                Long.class);
        String order = (q == null ? " order by " : " order by (lower(name) like :starts escape '\\') desc, ")
                + "lower(name), id offset :offset limit :limit";
        return new Page(jdbc.query(SELECT + where + order, p, (rs, n) -> row(rs)), total == null ? 0 : total);
    }

    public Optional<Row> find(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(SELECT + " and id = :id" + (forUpdate ? " for update" : ""),
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), (rs, n) -> row(rs)).stream()
                .findFirst();
    }

    /** The same normalisation as {@code ux_doctor_tenant_registration}: case and spaces ignored. */
    public boolean registrationTaken(UUID tenantId, String regNo, String councilState, UUID exceptId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from doctor where tenant_id = :tenantId and council_state = :council
                                  and lower(regexp_replace(reg_no, '\\s', '', 'g'))
                                      = lower(regexp_replace(:regNo, '\\s', '', 'g'))
                                  and id <> :id)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("regNo", regNo)
                        .addValue("council", councilState)
                        .addValue("id", exceptId == null ? new UUID(0, 0) : exceptId), Boolean.class));
    }

    public UUID insert(UUID tenantId, Values v, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into doctor (id, tenant_id, name, qualification, reg_no, council_state, specialisation, clinic,
                    phone, address_line1, address_line2, pincode, state_code, district, city, is_active, created_at,
                    created_by, updated_at, updated_by)
                values (:id, :tenantId, :name, :qualification, :regNo, :councilState, :specialisation, :clinic, :phone,
                    :line1, :line2, :pincode, :stateCode, :district, :city, :active, :now, :userId, :now, :userId)""",
                params(tenantId, id, v, userId, now));
        return id;
    }

    public void update(UUID tenantId, UUID id, Values v, UUID userId, Instant now) {
        jdbc.update("""
                update doctor set name = :name, qualification = :qualification, reg_no = :regNo,
                       council_state = :councilState, specialisation = :specialisation, clinic = :clinic,
                       phone = :phone, address_line1 = :line1, address_line2 = :line2, pincode = :pincode,
                       state_code = :stateCode, district = :district, city = :city, is_active = :active,
                       updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""", params(tenantId, id, v, userId, now));
    }

    private static Row row(ResultSet rs) throws SQLException {
        return new Row(rs.getObject("id", UUID.class),
                new Values(rs.getString("name"), rs.getString("qualification"), rs.getString("reg_no"),
                        rs.getString("council_state"), rs.getString("specialisation"), rs.getString("clinic"),
                        rs.getString("phone"), rs.getString("address_line1"), rs.getString("address_line2"),
                        rs.getString("pincode"), rs.getString("state_code"), rs.getString("district"),
                        rs.getString("city"), rs.getBoolean("is_active")),
                rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));
    }

    private static MapSqlParameterSource params(UUID tenantId, UUID id, Values v, UUID userId, Instant now) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("name", v.name())
                .addValue("qualification", v.qualification()).addValue("regNo", v.regNo())
                .addValue("councilState", v.councilState()).addValue("specialisation", v.specialisation())
                .addValue("clinic", v.clinic()).addValue("phone", v.phone()).addValue("line1", v.line1())
                .addValue("line2", v.line2()).addValue("pincode", v.pincode()).addValue("stateCode", v.stateCode())
                .addValue("district", v.district()).addValue("city", v.city()).addValue("active", v.active())
                .addValue("now", Timestamp.from(now)).addValue("userId", userId);
    }

    /** A LIKE pattern for the text with %, _ and \ taken literally. */
    private static String like(String q, boolean startsWith) {
        String escaped = q.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return (startsWith ? "" : "%") + escaped + "%";
    }
}
