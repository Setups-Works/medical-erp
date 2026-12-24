package com.setupsworks.marunthagam.modules.hospital.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher.Sealed;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/** Tables of V202612303100 (payers, admissions, indents, admission bills, claims, received prescriptions). */
@Repository
public class HospitalStore {

    private final JdbcTemplate jdbc;

    HospitalStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Payer(UUID id, String name, String type, BigDecimal copayPct, boolean active, long version) {
    }

    public record Option(String code, String label) {
    }

    public record Secret(byte[] cipher, byte[] nonce, byte[] wrappedKey, String keyId) {
    }

    public record Admission(UUID id, UUID branchId, String ipNo, Secret patient, String ward, String bed, String doctorName, UUID payerId,
            String payerName, String payerRef, BigDecimal copayPct, String status, String source, LocalDate admittedOn, LocalDate dischargedOn,
            String finalStatement, long version) {
    }

    public record Indent(UUID id, UUID admissionId, String refNo, String status, String source, String note, Instant createdAt) {
    }

    public record IndentLine(UUID indentId, UUID itemId, String itemName, BigDecimal qty) {
    }

    public record Claim(UUID id, UUID admissionId, String ipNo, String payerName, String claimRef, String status, BigDecimal claimed,
            BigDecimal approved, BigDecimal settled, String note, long version) {
    }

    public record Prescription(UUID id, String source, String externalRef, Secret payload, int lineCount, String status, UUID invoiceId,
            String invoiceNo, String rejectReason, Instant receivedAt, long version) {
    }

    public record PageOf<T>(List<T> items, long total) {
    }

    // ---- payers

    public List<Option> payerTypes() {
        return jdbc.query("select code, label from lookup_option where list_code = 'hospital_payer_type' and active order by sort_order",
                (rs, n) -> new Option(rs.getString(1), rs.getString(2)));
    }

    private static final RowMapper<Payer> PAYER = (rs, n) -> new Payer(rs.getObject("id", UUID.class), rs.getString("name"),
            rs.getString("payer_type"), rs.getBigDecimal("copay_pct"), rs.getBoolean("active"), rs.getLong("version"));

    public List<Payer> payers(UUID tenant) {
        return jdbc.query("select * from hospital_payer where tenant_id = ? order by lower(name)", PAYER, tenant);
    }

    public Optional<Payer> payer(UUID tenant, UUID id) {
        return jdbc.query("select * from hospital_payer where tenant_id = ? and id = ?", PAYER, tenant, id).stream().findFirst();
    }

    public void insertPayer(UUID tenant, Payer p, UUID by, Instant now) {
        jdbc.update("insert into hospital_payer (id, tenant_id, name, payer_type, copay_pct, active, created_at, created_by, updated_at, updated_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                p.id(), tenant, p.name(), p.type(), p.copayPct(), p.active(), ts(now), by, ts(now), by);
    }

    public boolean updatePayer(UUID tenant, Payer p, long version, UUID by, Instant now) {
        return jdbc.update("update hospital_payer set name = ?, payer_type = ?, copay_pct = ?, active = ?, updated_at = ?, updated_by = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?",
                p.name(), p.type(), p.copayPct(), p.active(), ts(now), by, tenant, p.id(), version) == 1;
    }

    // ---- admissions

    public List<UUID> branchIds(UUID tenant) {
        return jdbc.queryForList("select id from branch where tenant_id = ?", UUID.class, tenant);
    }

    private static final String ADMISSIONS = "select a.*, p.name as payer_name from hospital_admission a left join hospital_payer p on p.tenant_id = a.tenant_id and p.id = a.payer_id ";

    private static final RowMapper<Admission> ADMISSION = (rs, n) -> new Admission(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class),
            rs.getString("ip_no"), secret(rs, "patient_cipher", "patient_nonce"), rs.getString("ward"), rs.getString("bed"), rs.getString("doctor_name"),
            rs.getObject("payer_id", UUID.class), rs.getString("payer_name"), rs.getString("payer_ref"), rs.getBigDecimal("copay_pct"), rs.getString("status"),
            rs.getString("source"), rs.getObject("admitted_on", LocalDate.class), rs.getObject("discharged_on", LocalDate.class),
            rs.getString("final_statement"), rs.getLong("version"));

    public PageOf<Admission> admissions(UUID tenant, List<UUID> branches, String status, String q, int offset, int limit) {
        if (branches.isEmpty()) {
            return new PageOf<>(List.of(), 0);
        }
        StringBuilder where = new StringBuilder("where a.tenant_id = ? and a.branch_id in (" + marks(branches.size()) + ")");
        List<Object> args = new ArrayList<>();
        args.add(tenant);
        args.addAll(branches);
        if (status != null) {
            where.append(" and a.status = ?");
            args.add(status);
        }
        if (q != null && !q.isBlank()) {
            where.append(" and position(lower(?) in lower(a.ip_no)) > 0");
            args.add(q.strip());
        }
        Long total = jdbc.queryForObject("select count(*) from hospital_admission a " + where, Long.class, args.toArray());
        args.add(limit);
        args.add(offset);
        return new PageOf<>(jdbc.query(ADMISSIONS + where + " order by a.admitted_on desc, a.ip_no limit ? offset ?", ADMISSION, args.toArray()), total);
    }

    public Optional<Admission> admission(UUID tenant, UUID id, boolean lock) {
        return jdbc.query(ADMISSIONS + "where a.tenant_id = ? and a.id = ?" + (lock ? " for update of a" : ""), ADMISSION, tenant, id).stream().findFirst();
    }

    public Optional<Admission> admissionByIp(UUID tenant, String ipNo) {
        return jdbc.query(ADMISSIONS + "where a.tenant_id = ? and a.ip_no = ?", ADMISSION, tenant, ipNo).stream().findFirst();
    }

    public void insertAdmission(UUID tenant, Admission a, Sealed patient, UUID by, Instant now) {
        jdbc.update("""
                insert into hospital_admission (id, tenant_id, branch_id, ip_no, patient_cipher, patient_nonce, wrapped_data_key, wrapping_key_id, ward, bed,
                    doctor_name, payer_id, payer_ref, copay_pct, source, admitted_on, created_at, created_by, updated_at, updated_by)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                a.id(), tenant, a.branchId(), a.ipNo(), patient.ciphertext(), patient.nonce(), patient.wrappedKey(), patient.keyId(), a.ward(), a.bed(),
                a.doctorName(), a.payerId(), a.payerRef(), a.copayPct(), a.source(), a.admittedOn(), ts(now), by, ts(now), by);
    }

    public void closeAdmission(UUID tenant, UUID id, String status, LocalDate on, String statement, UUID by, Instant now) {
        jdbc.update("update hospital_admission set status = ?, discharged_on = ?, final_statement = cast(? as jsonb), updated_at = ?, updated_by = ?, version = version + 1 where tenant_id = ? and id = ?",
                status, on, statement, ts(now), by, tenant, id);
    }

    // ---- indents and bills

    private static final RowMapper<Indent> INDENT = (rs, n) -> new Indent(rs.getObject("id", UUID.class), rs.getObject("admission_id", UUID.class),
            rs.getString("ref_no"), rs.getString("status"), rs.getString("source"), rs.getString("note"), rs.getTimestamp("created_at").toInstant());

    public List<Indent> indents(UUID tenant, UUID admissionId) {
        return jdbc.query("select * from hospital_indent where tenant_id = ? and admission_id = ? order by created_at, ref_no", INDENT, tenant, admissionId);
    }

    public Optional<Indent> indent(UUID tenant, UUID id) {
        return jdbc.query("select * from hospital_indent where tenant_id = ? and id = ?", INDENT, tenant, id).stream().findFirst();
    }

    public Optional<Indent> indentByRef(UUID tenant, String refNo) {
        return jdbc.query("select * from hospital_indent where tenant_id = ? and ref_no = ?", INDENT, tenant, refNo).stream().findFirst();
    }

    public boolean itemExists(UUID tenant, UUID itemId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from item where tenant_id = ? and id = ?)", Boolean.class, tenant, itemId));
    }

    public void insertIndent(UUID tenant, Indent i, List<IndentLine> lines, List<UUID> lineIds, UUID by) {
        jdbc.update("insert into hospital_indent (id, tenant_id, admission_id, ref_no, source, note, created_at, created_by, updated_at, updated_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                i.id(), tenant, i.admissionId(), i.refNo(), i.source(), i.note(), ts(i.createdAt()), by, ts(i.createdAt()), by);
        for (int n = 0; n < lines.size(); n++) {
            IndentLine l = lines.get(n);
            jdbc.update("insert into hospital_indent_line (id, tenant_id, indent_id, line_no, item_id, item_name, qty) values (?, ?, ?, ?, ?, ?, ?)",
                    lineIds.get(n), tenant, i.id(), n + 1, l.itemId(), l.itemName(), l.qty());
        }
    }

    public List<IndentLine> indentLines(UUID tenant, UUID admissionId) {
        return jdbc.query("""
                select l.* from hospital_indent_line l join hospital_indent i on i.tenant_id = l.tenant_id and i.id = l.indent_id
                 where l.tenant_id = ? and i.admission_id = ? order by l.indent_id, l.line_no""",
                (rs, n) -> new IndentLine(rs.getObject("indent_id", UUID.class), rs.getObject("item_id", UUID.class), rs.getString("item_name"), rs.getBigDecimal("qty")),
                tenant, admissionId);
    }

    public void indentStatus(UUID tenant, UUID id, String status, UUID by, Instant now) {
        jdbc.update("update hospital_indent set status = ?, updated_at = ?, updated_by = ?, version = version + 1 where tenant_id = ? and id = ?", status, ts(now), by, tenant, id);
    }

    public record Linked(UUID invoiceId, UUID admissionId, UUID indentId) {
    }

    private static final RowMapper<Linked> LINKED = (rs, n) -> new Linked(rs.getObject("invoice_id", UUID.class), rs.getObject("admission_id", UUID.class),
            rs.getObject("indent_id", UUID.class));

    public List<Linked> bills(UUID tenant, UUID admissionId) {
        return jdbc.query("select * from hospital_admission_bill where tenant_id = ? and admission_id = ?", LINKED, tenant, admissionId);
    }

    public Optional<Linked> bill(UUID tenant, UUID invoiceId) {
        return jdbc.query("select * from hospital_admission_bill where tenant_id = ? and invoice_id = ?", LINKED, tenant, invoiceId).stream().findFirst();
    }

    public void linkBill(UUID tenant, Linked l, UUID by, Instant now) {
        jdbc.update("insert into hospital_admission_bill (tenant_id, invoice_id, admission_id, indent_id, linked_at, linked_by) values (?, ?, ?, ?, ?, ?)",
                tenant, l.invoiceId(), l.admissionId(), l.indentId(), ts(now), by);
    }

    // ---- claims

    private static final String CLAIMS = """
            select c.*, a.ip_no, p.name as payer_name from hospital_claim c
              join hospital_admission a on a.tenant_id = c.tenant_id and a.id = c.admission_id
              join hospital_payer p on p.tenant_id = a.tenant_id and p.id = a.payer_id
             where c.tenant_id = ?\s""";

    private static final RowMapper<Claim> CLAIM = (rs, n) -> new Claim(rs.getObject("id", UUID.class), rs.getObject("admission_id", UUID.class),
            rs.getString("ip_no"), rs.getString("payer_name"), rs.getString("claim_ref"), rs.getString("status"), rs.getBigDecimal("claimed"),
            rs.getBigDecimal("approved"), rs.getBigDecimal("settled"), rs.getString("note"), rs.getLong("version"));

    public List<Claim> claims(UUID tenant, String status) {
        return status == null ? jdbc.query(CLAIMS + "order by c.updated_at desc limit 200", CLAIM, tenant)
                : jdbc.query(CLAIMS + "and c.status = ? order by c.updated_at desc limit 200", CLAIM, tenant, status);
    }

    public Optional<Claim> claim(UUID tenant, UUID id) {
        return jdbc.query(CLAIMS + "and c.id = ?", CLAIM, tenant, id).stream().findFirst();
    }

    public Optional<Claim> claimOfAdmission(UUID tenant, UUID admissionId) {
        return jdbc.query(CLAIMS + "and c.admission_id = ?", CLAIM, tenant, admissionId).stream().findFirst();
    }

    public void insertClaim(UUID tenant, UUID id, UUID admissionId, BigDecimal claimed, UUID by, Instant now) {
        jdbc.update("insert into hospital_claim (id, tenant_id, admission_id, claimed, created_at, created_by, updated_at, updated_by) values (?, ?, ?, ?, ?, ?, ?, ?)",
                id, tenant, admissionId, claimed, ts(now), by, ts(now), by);
    }

    public boolean updateClaim(UUID tenant, Claim c, long version, UUID by, Instant now) {
        return jdbc.update("update hospital_claim set claim_ref = ?, status = ?, approved = ?, settled = ?, note = ?, updated_at = ?, updated_by = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?",
                c.claimRef(), c.status(), c.approved(), c.settled(), c.note(), ts(now), by, tenant, c.id(), version) == 1;
    }

    // ---- received prescriptions

    private static final RowMapper<Prescription> RX = (rs, n) -> new Prescription(rs.getObject("id", UUID.class), rs.getString("source"),
            rs.getString("external_ref"), secret(rs, "payload_cipher", "payload_nonce"), rs.getInt("line_count"), rs.getString("status"),
            rs.getObject("invoice_id", UUID.class), rs.getString("invoice_no"), rs.getString("reject_reason"), rs.getTimestamp("created_at").toInstant(),
            rs.getLong("version"));

    public PageOf<Prescription> prescriptions(UUID tenant, String status, int offset, int limit) {
        Long total = jdbc.queryForObject("select count(*) from inbound_prescription where tenant_id = ? and status = ?", Long.class, tenant, status);
        return new PageOf<>(jdbc.query("select * from inbound_prescription where tenant_id = ? and status = ? order by created_at desc limit ? offset ?",
                RX, tenant, status, limit, offset), total);
    }

    public Optional<Prescription> prescription(UUID tenant, UUID id) {
        return jdbc.query("select * from inbound_prescription where tenant_id = ? and id = ?", RX, tenant, id).stream().findFirst();
    }

    public Optional<Prescription> prescriptionByRef(UUID tenant, String source, String ref) {
        return jdbc.query("select * from inbound_prescription where tenant_id = ? and source = ? and external_ref = ?", RX, tenant, source, ref).stream().findFirst();
    }

    public void insertPrescription(UUID tenant, UUID id, String source, String ref, Sealed payload, int lines, UUID by, Instant now) {
        jdbc.update("""
                insert into inbound_prescription (id, tenant_id, source, external_ref, payload_cipher, payload_nonce, wrapped_data_key, wrapping_key_id,
                    line_count, created_at, created_by, updated_at, updated_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                id, tenant, source, ref, payload.ciphertext(), payload.nonce(), payload.wrappedKey(), payload.keyId(), lines, ts(now), by, ts(now), by);
    }

    public boolean finishPrescription(UUID tenant, UUID id, String status, UUID invoiceId, String invoiceNo, String reason, UUID by, Instant now) {
        return jdbc.update("update inbound_prescription set status = ?, invoice_id = ?, invoice_no = ?, reject_reason = ?, updated_at = ?, updated_by = ?, version = version + 1 where tenant_id = ? and id = ? and status = 'NEW'",
                status, invoiceId, invoiceNo, reason, ts(now), by, tenant, id) == 1;
    }

    // ----

    private static Secret secret(ResultSet rs, String cipher, String nonce) throws SQLException {
        return new Secret(rs.getBytes(cipher), rs.getBytes(nonce), rs.getBytes("wrapped_data_key"), rs.getString("wrapping_key_id"));
    }

    private static String marks(int n) {
        return String.join(",", java.util.Collections.nCopies(n, "?"));
    }

    private static Timestamp ts(Instant at) {
        return Timestamp.from(at);
    }
}
