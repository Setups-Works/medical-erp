package com.setupsworks.marunthagam.modules.compliance.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;

/**
 * Read side of the configured schedule register: captured prescriptions with their supplies and the prescriber's address
 * from the doctor master. Reads only; patient fields stay ciphertext here and are opened by the service.
 */
@Repository
public class ScheduleRegisterStore {

    public record Filter(UUID tenantId, List<UUID> branchIds, String schedule, LocalDate from, LocalDate to, String q) { }

    public record Row(UUID id, UUID branchId, String schedule, String rxNumber, LocalDate rxDate,
            String invoiceNumber, Integer retentionYears, String doctorName, String doctorLine1, String doctorLine2,
            String doctorCity, String doctorDistrict, String doctorPincode, byte[] patientCiphertext,
            byte[] patientNonce, byte[] wrappedDataKey, String wrappingKeyId, byte[] addressCiphertext,
            byte[] addressNonce, byte[] addressWrappedKey, String addressKeyId) { }

    public record LineRow(String drugName, BigDecimal quantity, String manufacturer, String batchNo, LocalDate expiryDate) { }

    private static final String SELECT = """
            select p.id, p.branch_id, p.schedule_code, p.rx_number, p.rx_date, p.invoice_number_snapshot,
                   p.retention_years, coalesce(d.name, p.doctor_name_snapshot) as doctor_name,
                   d.address_line1, d.address_line2, d.city, d.district, d.pincode,
                   p.patient_ciphertext, p.patient_nonce, p.wrapped_data_key, p.wrapping_key_id,
                   p.patient_address_ciphertext, p.patient_address_nonce, p.patient_address_wrapped_key,
                   p.patient_address_key_id
              from prescription p
              left join doctor d on d.tenant_id = p.tenant_id and d.id = p.doctor_id
             where p.tenant_id = :tenantId
            """;

    private final NamedParameterJdbcTemplate jdbc;

    ScheduleRegisterStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long count(Filter f) {
        Long n = jdbc.queryForObject("select count(*) from prescription p where p.tenant_id = :tenantId" + where(),
                params(f), Long.class);
        return n == null ? 0 : n;
    }

    /** Newest prescription date first, like the prescription list; a stable tie-break so paging never repeats a row. */
    public List<Row> page(Filter f, int offset, int size) {
        return jdbc.query(SELECT + where()
                + " order by p.rx_date desc nulls last, p.created_at desc, p.id limit :size offset :offset",
                params(f).addValue("size", size).addValue("offset", offset), (rs, n) -> {
                    Date date = rs.getDate("rx_date");
                    return new Row(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class),
                            rs.getString("schedule_code"), rs.getString("rx_number"),
                            date == null ? null : date.toLocalDate(), rs.getString("invoice_number_snapshot"),
                            (Integer) rs.getObject("retention_years"), rs.getString("doctor_name"),
                            rs.getString("address_line1"), rs.getString("address_line2"), rs.getString("city"),
                            rs.getString("district"), rs.getString("pincode"), rs.getBytes("patient_ciphertext"),
                            rs.getBytes("patient_nonce"), rs.getBytes("wrapped_data_key"),
                            rs.getString("wrapping_key_id"), rs.getBytes("patient_address_ciphertext"),
                            rs.getBytes("patient_address_nonce"), rs.getBytes("patient_address_wrapped_key"),
                            rs.getString("patient_address_key_id"));
                });
    }

    /** The supplies of the given prescriptions, in line order, keyed by prescription id. */
    public Map<UUID, List<LineRow>> lines(UUID tenantId, List<UUID> prescriptionIds) {
        Map<UUID, List<LineRow>> byId = new LinkedHashMap<>();
        if (prescriptionIds.isEmpty()) {
            return byId;
        }
        jdbc.query("""
                select prescription_id, drug_name, quantity, manufacturer, batch_no, expiry_date from prescription_line
                 where tenant_id = :tenantId and prescription_id in (:ids) order by prescription_id, line_no
                """, new MapSqlParameterSource("tenantId", tenantId).addValue("ids", prescriptionIds), rs -> {
                    byId.computeIfAbsent(rs.getObject("prescription_id", UUID.class), k -> new ArrayList<>())
                            .add(new LineRow(rs.getString("drug_name"), rs.getBigDecimal("quantity"), rs.getString("manufacturer"),
                                    rs.getString("batch_no"), rs.getDate("expiry_date").toLocalDate()));
                });
        return byId;
    }

    /** One immutable access event per prescription whose patient details were opened. */
    public void logAccess(UUID tenantId, List<UUID> prescriptionIds, UUID actor, String purpose, Instant now) {
        if (prescriptionIds.isEmpty()) {
            return;
        }
        SqlParameterSource[] batch = prescriptionIds.stream().map(id -> new MapSqlParameterSource("id", Uuids.v7())
                .addValue("tenant", tenantId).addValue("prescription", id).addValue("actor", actor)
                .addValue("purpose", purpose).addValue("now", Timestamp.from(now))).toArray(SqlParameterSource[]::new);
        jdbc.batchUpdate("insert into prescription_access_event (id, tenant_id, prescription_id, actor_id, purpose, "
                + "accessed_at) values (:id, :tenant, :prescription, :actor, :purpose, :now)", batch);
    }

    /** Drug name or Rx number, for the search box. Patient names are sealed, so they are never searched. */
    private static String where() {
        return " and p.branch_id in (:branchIds) and p.schedule_code = :schedule"
                + " and (cast(:fromDate as date) is null or p.rx_date >= :fromDate)"
                + " and (cast(:toDate as date) is null or p.rx_date <= :toDate)"
                + " and (cast(:q as text) is null or p.rx_number ilike '%' || :q || '%' escape '\\'"
                + " or exists (select 1 from prescription_line l where l.tenant_id = p.tenant_id"
                + " and l.prescription_id = p.id and l.drug_name ilike '%' || :q || '%' escape '\\'))";
    }

    private static MapSqlParameterSource params(Filter f) {
        return new MapSqlParameterSource("tenantId", f.tenantId()).addValue("branchIds", f.branchIds())
                .addValue("schedule", f.schedule()).addValue("q", f.q() == null ? null : escape(f.q()))
                .addValue("fromDate", f.from() == null ? null : Date.valueOf(f.from()))
                .addValue("toDate", f.to() == null ? null : Date.valueOf(f.to()));
    }

    private static String escape(String q) {
        return q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
