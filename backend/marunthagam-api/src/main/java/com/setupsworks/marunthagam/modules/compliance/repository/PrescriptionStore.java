package com.setupsworks.marunthagam.modules.compliance.repository;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Tenant-filtered access to the prescription vault. Restricted payload fields are ciphertext only. */
@Repository
public class PrescriptionStore {

    public record Filter(UUID tenantId, List<UUID> branchIds, String q, String schedule, LocalDate from, LocalDate to) { }

    public record Row(UUID id, UUID tenantId, UUID branchId, UUID invoiceId, String invoiceNumber,
            String schedule, String rxNumber, LocalDate rxDate, byte[] patientCiphertext, byte[] patientNonce,
            byte[] wrappedDataKey, String wrappingKeyId, Integer retentionYears, String retentionSource,
            LocalDate retentionStartDate, Instant createdAt, long version, long attachmentCount, UUID doctorId,
            String doctorName, byte[] addressCiphertext, byte[] addressNonce, byte[] addressWrappedKey,
            String addressKeyId) { }

    /** The patient address sealed like the name; null when none was given. */
    public record SealedAddress(byte[] ciphertext, byte[] nonce, byte[] wrappedKey, String keyId) { }

    public record Line(UUID id, int lineNo, String drugName, java.math.BigDecimal quantity, String manufacturer,
            String batchNo, LocalDate expiryDate) { }

    public record NewPrescription(UUID id, UUID tenantId, UUID branchId, UUID invoiceId, String invoiceNumber,
            String schedule, String rxNumber, LocalDate rxDate, byte[] patientCiphertext, byte[] patientNonce,
            short patientNameLength, byte[] wrappedDataKey, String wrappingKeyId, Integer retentionYears, String retentionSource,
            LocalDate retentionStartDate, UUID doctorId, String doctorName, SealedAddress address, UUID actorId,
            Instant now) { }

    public record Attachment(UUID id, UUID tenantId, UUID prescriptionId, String originalName, String contentType,
            long sizeBytes, String sha256, byte[] ciphertext, byte[] nonce, byte[] wrappedDataKey,
            String wrappingKeyId, Instant createdAt) { }

    public record NewAttachment(UUID id, UUID tenantId, UUID prescriptionId, String originalName, String contentType,
            long sizeBytes, String sha256, byte[] ciphertext, byte[] nonce, byte[] wrappedDataKey,
            String wrappingKeyId, UUID actorId, Instant now) { }

    private static final String SELECT = """
            select p.id, p.tenant_id, p.branch_id, p.invoice_id, p.invoice_number_snapshot, p.schedule_code,
                   p.rx_number, p.rx_date, p.patient_ciphertext, p.patient_nonce, p.wrapped_data_key,
                   p.wrapping_key_id, p.retention_years, p.retention_source, p.retention_start_date,
                   p.created_at, p.version, p.doctor_id, p.doctor_name_snapshot, p.patient_address_ciphertext,
                   p.patient_address_nonce, p.patient_address_wrapped_key, p.patient_address_key_id,
                   (select count(*) from prescription_attachment a where a.tenant_id = p.tenant_id and a.prescription_id = p.id) as attachment_count
              from prescription p
             where p.tenant_id = :tenantId
            """;

    private final NamedParameterJdbcTemplate jdbc;

    PrescriptionStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long count(Filter f) {
        Long n = jdbc.queryForObject("select count(*) from prescription p where p.tenant_id = :tenantId" + where(), params(f), Long.class);
        return n == null ? 0 : n;
    }

    public List<Row> page(Filter f, int offset, int size) {
        return jdbc.query(SELECT + where() + " order by p.rx_date desc nulls last, p.created_at desc, p.id limit :size offset :offset",
                params(f).addValue("size", size).addValue("offset", offset), (rs, n) -> row(rs));
    }

    public Optional<Row> find(UUID tenantId, UUID id) {
        return jdbc.query(SELECT + " and p.id = :id", new MapSqlParameterSource("tenantId", tenantId).addValue("id", id),
                (rs, n) -> row(rs)).stream().findFirst();
    }

    public List<UUID> branches(UUID tenantId) {
        return jdbc.queryForList("select id from branch where tenant_id = :tenantId", new MapSqlParameterSource("tenantId", tenantId), UUID.class);
    }

    public UUID insert(NewPrescription p) {
        jdbc.update("""
                insert into prescription (id, tenant_id, branch_id, invoice_id, invoice_number_snapshot, schedule_code,
                  rx_number, rx_date, patient_ciphertext, patient_nonce, patient_name_length, wrapped_data_key, wrapping_key_id,
                  retention_years, retention_source, retention_start_date, doctor_id, doctor_name_snapshot,
                  patient_address_ciphertext, patient_address_nonce, patient_address_wrapped_key, patient_address_key_id, created_at, created_by, updated_at, updated_by)
                values (:id, :tenant, :branch, :invoiceId, :invoiceNo, :schedule, :rxNo, :rxDate, :cipher, :nonce, :nameLength,
                  :wrapped, :keyId, :retention, :source, :retentionStart, :doctorId, :doctorName,
                  :addrCipher, :addrNonce, :addrWrapped, :addrKeyId, :now, :actor, :now, :actor)
                """, new MapSqlParameterSource("id", p.id()).addValue("tenant", p.tenantId())
                .addValue("branch", p.branchId()).addValue("invoiceId", p.invoiceId()).addValue("invoiceNo", p.invoiceNumber())
                .addValue("schedule", p.schedule()).addValue("rxNo", p.rxNumber()).addValue("rxDate", p.rxDate())
                .addValue("cipher", p.patientCiphertext()).addValue("nonce", p.patientNonce())
                .addValue("nameLength", p.patientNameLength())
                .addValue("wrapped", p.wrappedDataKey()).addValue("keyId", p.wrappingKeyId())
                .addValue("retention", p.retentionYears()).addValue("source", p.retentionSource())
                .addValue("retentionStart", p.retentionStartDate())
                .addValue("doctorId", p.doctorId()).addValue("doctorName", p.doctorName())
                .addValue("addrCipher", p.address() == null ? null : p.address().ciphertext())
                .addValue("addrNonce", p.address() == null ? null : p.address().nonce())
                .addValue("addrWrapped", p.address() == null ? null : p.address().wrappedKey())
                .addValue("addrKeyId", p.address() == null ? null : p.address().keyId()).addValue("now", Timestamp.from(p.now()))
                .addValue("actor", p.actorId()));
        return p.id();
    }

    public void insertLines(UUID tenantId, UUID prescriptionId, List<Line> lines, UUID actor, Instant now) {
        for (Line l : lines) {
            jdbc.update("""
                    insert into prescription_line (id, tenant_id, prescription_id, line_no, drug_name, quantity,
                      manufacturer, batch_no, expiry_date, created_at, created_by, updated_at, updated_by)
                    values (:id, :tenant, :prescription, :lineNo, :drug, :qty, :maker, :batch, :expiry, :now, :actor, :now, :actor)
                    """, new MapSqlParameterSource("id", l.id()).addValue("tenant", tenantId)
                    .addValue("prescription", prescriptionId).addValue("lineNo", l.lineNo()).addValue("drug", l.drugName())
                    .addValue("qty", l.quantity()).addValue("maker", l.manufacturer()).addValue("batch", l.batchNo())
                    .addValue("expiry", Date.valueOf(l.expiryDate())).addValue("now", Timestamp.from(now)).addValue("actor", actor));
        }
    }

    public List<Line> lines(UUID tenantId, UUID prescriptionId) {
        return jdbc.query("""
                select id, line_no, drug_name, quantity, manufacturer, batch_no, expiry_date from prescription_line
                 where tenant_id = :tenant and prescription_id = :prescription order by line_no
                """, new MapSqlParameterSource("tenant", tenantId).addValue("prescription", prescriptionId),
                (rs, n) -> new Line(rs.getObject("id", UUID.class), rs.getInt("line_no"), rs.getString("drug_name"),
                        rs.getBigDecimal("quantity"), rs.getString("manufacturer"), rs.getString("batch_no"),
                        rs.getDate("expiry_date").toLocalDate()));
    }

    /** A prescription already captured for this sale and schedule: the replay check of the sale-posting recorder. */
    public Optional<UUID> findByInvoice(UUID tenantId, UUID invoiceId, String schedule) {
        return jdbc.query("""
                select id from prescription where tenant_id = :tenant and invoice_id = :invoice and schedule_code = :schedule
                 order by created_at, id limit 1
                """, new MapSqlParameterSource("tenant", tenantId).addValue("invoice", invoiceId).addValue("schedule", schedule),
                (rs, n) -> rs.getObject("id", UUID.class)).stream().findFirst();
    }

    public boolean existsBranch(UUID tenantId, UUID branchId) {
        Boolean found = jdbc.queryForObject("select exists(select 1 from branch where tenant_id = :tenant and id = :branch)",
                new MapSqlParameterSource("tenant", tenantId).addValue("branch", branchId), Boolean.class);
        return Boolean.TRUE.equals(found);
    }

    public void addAttachment(NewAttachment a) {
        jdbc.update("""
                insert into prescription_attachment (id, tenant_id, prescription_id, original_name, content_type,
                  size_bytes, sha256, content_ciphertext, content_nonce, wrapped_data_key, wrapping_key_id,
                  created_at, created_by, updated_at, updated_by)
                values (:id, :tenant, :prescription, :name, :type, :size, :sha, :cipher, :nonce, :wrapped, :keyId,
                  :now, :actor, :now, :actor)
                """, new MapSqlParameterSource("id", a.id()).addValue("tenant", a.tenantId())
                .addValue("prescription", a.prescriptionId()).addValue("name", a.originalName())
                .addValue("type", a.contentType()).addValue("size", a.sizeBytes()).addValue("sha", a.sha256())
                .addValue("cipher", a.ciphertext()).addValue("nonce", a.nonce()).addValue("wrapped", a.wrappedDataKey())
                .addValue("keyId", a.wrappingKeyId()).addValue("now", Timestamp.from(a.now())).addValue("actor", a.actorId()));
    }

    public List<Attachment> attachments(UUID tenantId, UUID prescriptionId) {
        return jdbc.query("""
                select id, tenant_id, prescription_id, original_name, content_type, size_bytes, sha256,
                       content_ciphertext, content_nonce, wrapped_data_key, wrapping_key_id, created_at
                  from prescription_attachment where tenant_id = :tenant and prescription_id = :prescription
                 order by created_at, id
                """, new MapSqlParameterSource("tenant", tenantId).addValue("prescription", prescriptionId),
                (rs, n) -> new Attachment(rs.getObject("id", UUID.class), rs.getObject("tenant_id", UUID.class),
                        rs.getObject("prescription_id", UUID.class), rs.getString("original_name"), rs.getString("content_type"),
                        rs.getLong("size_bytes"), rs.getString("sha256"), rs.getBytes("content_ciphertext"),
                        rs.getBytes("content_nonce"), rs.getBytes("wrapped_data_key"), rs.getString("wrapping_key_id"),
                        rs.getTimestamp("created_at").toInstant()));
    }

    public Optional<Attachment> attachment(UUID tenantId, UUID prescriptionId, UUID id) {
        return attachments(tenantId, prescriptionId).stream().filter(a -> a.id().equals(id)).findFirst();
    }

    public boolean legalHold(UUID tenantId) {
        Boolean hold = jdbc.query("select legal_hold from tenant_prescription_vault_policy where tenant_id = :tenant",
                new MapSqlParameterSource("tenant", tenantId), rs -> rs.next() && rs.getBoolean(1));
        return Boolean.TRUE.equals(hold);
    }

    public void setLegalHold(UUID tenantId, boolean hold, UUID actor, Instant now) {
        jdbc.update("""
                insert into tenant_prescription_vault_policy (tenant_id, legal_hold, created_at, created_by, updated_at, updated_by)
                values (:tenant, :hold, :now, :actor, :now, :actor)
                on conflict (tenant_id) do update set legal_hold = excluded.legal_hold,
                  updated_at = excluded.updated_at, updated_by = excluded.updated_by,
                  version = tenant_prescription_vault_policy.version + 1
                """, new MapSqlParameterSource("tenant", tenantId).addValue("hold", hold)
                .addValue("now", Timestamp.from(now)).addValue("actor", actor));
    }

    /**
     * Sets the invoice link of a prescription that has none, only while its version is still {@code expectedVersion}.
     * Returns false when the row changed (or was linked) in the meantime.
     */
    public boolean linkInvoice(UUID tenantId, UUID id, UUID invoiceId, String invoiceNumber, long expectedVersion,
            UUID actor, Instant now) {
        return jdbc.update("""
                update prescription set invoice_id = :invoiceId, invoice_number_snapshot = :invoiceNo, linked_at = :now,
                       updated_at = :now, updated_by = :actor, version = version + 1
                 where tenant_id = :tenant and id = :id and version = :version and invoice_id is null
                """, new MapSqlParameterSource("invoiceId", invoiceId).addValue("invoiceNo", invoiceNumber)
                .addValue("now", Timestamp.from(now)).addValue("actor", actor).addValue("tenant", tenantId)
                .addValue("id", id).addValue("version", expectedVersion)) == 1;
    }

    /** When someone linked it by hand; empty for an unlinked prescription and for a register entry the sale itself wrote. */
    public Optional<Instant> linkedAt(UUID tenantId, UUID id) {
        return jdbc.query("select linked_at from prescription where tenant_id = :tenant and id = :id and linked_at is not null",
                new MapSqlParameterSource("tenant", tenantId).addValue("id", id), (rs, n) -> rs.getTimestamp(1).toInstant()).stream().findFirst();
    }

    /** Takes the link off and keeps it in the history; false when the row changed in the meantime. */
    public boolean unlinkInvoice(UUID tenantId, UUID id, String reason, long expectedVersion, UUID actor, Instant now) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenant", tenantId).addValue("id", id).addValue("version", expectedVersion)
                .addValue("removal", Uuids.v7()).addValue("reason", reason).addValue("actor", actor).addValue("now", Timestamp.from(now));
        return jdbc.update("""
                insert into prescription_link_removal (id, tenant_id, prescription_id, invoice_id, invoice_number_snapshot, reason,
                       linked_at, removed_at, removed_by)
                select :removal, tenant_id, id, invoice_id, invoice_number_snapshot, :reason, linked_at, :now, :actor
                  from prescription where tenant_id = :tenant and id = :id and version = :version and linked_at is not null
                   for update""", p) == 1
                && jdbc.update("""
                update prescription set invoice_id = null, invoice_number_snapshot = null, linked_at = null, updated_at = :now,
                       updated_by = :actor, version = version + 1
                 where tenant_id = :tenant and id = :id and version = :version""", p) == 1;
    }

    /** A link that was taken off; no patient field. */
    public record Removal(String invoiceNumber, String reason, Instant removedAt, UUID removedBy) { }

    public List<Removal> removals(UUID tenantId, UUID id) {
        return jdbc.query("""
                select invoice_number_snapshot, reason, removed_at, removed_by from prescription_link_removal
                 where tenant_id = :tenant and prescription_id = :id order by removed_at desc, id desc""",
                new MapSqlParameterSource("tenant", tenantId).addValue("id", id),
                (rs, n) -> new Removal(rs.getString(1), rs.getString(2), rs.getTimestamp(3).toInstant(), rs.getObject(4, UUID.class)));
    }

    public void logAccess(UUID tenantId, UUID prescriptionId, UUID actor, String purpose, Instant now) {
        jdbc.update("insert into prescription_access_event (id, tenant_id, prescription_id, actor_id, purpose, accessed_at) values (:id, :tenant, :prescription, :actor, :purpose, :now)",
                new MapSqlParameterSource("id", Uuids.v7()).addValue("tenant", tenantId).addValue("prescription", prescriptionId)
                        .addValue("actor", actor).addValue("purpose", purpose).addValue("now", Timestamp.from(now)));
    }

    /** Metadata of a prescription found through its linked invoice: no patient field, no ciphertext is read. */
    public record LinkedRow(UUID id, LocalDate rxDate, String schedule, String rxNumber, UUID branchId, UUID invoiceId,
            String invoiceNumber, UUID doctorId, String doctorName) { }

    public record DoctorTally(UUID doctorId, String doctorName, long prescriptions) { }

    private static final String LINKED_WHERE = " where p.tenant_id = :tenantId and p.invoice_id in (:invoiceIds)"
            + " and p.branch_id in (:branchIds)";

    public long countLinked(UUID tenantId, Collection<UUID> invoiceIds, Collection<UUID> branchIds) {
        Long n = jdbc.queryForObject("select count(*) from prescription p" + LINKED_WHERE,
                linked(tenantId, invoiceIds, branchIds), Long.class);
        return n == null ? 0 : n;
    }

    /** Newest prescription date first, ties by creation time and id so pages never overlap. */
    public List<LinkedRow> pageLinked(UUID tenantId, Collection<UUID> invoiceIds, Collection<UUID> branchIds,
            int offset, int size) {
        return jdbc.query("""
                select p.id, p.rx_date, p.schedule_code, p.rx_number, p.branch_id, p.invoice_id,
                       p.invoice_number_snapshot, p.doctor_id, p.doctor_name_snapshot
                  from prescription p""" + LINKED_WHERE
                + " order by p.rx_date desc nulls last, p.created_at desc, p.id limit :size offset :offset",
                linked(tenantId, invoiceIds, branchIds).addValue("size", size).addValue("offset", offset),
                (rs, n) -> {
                    Date d = rs.getDate("rx_date");
                    return new LinkedRow(rs.getObject("id", UUID.class), d == null ? null : d.toLocalDate(),
                            rs.getString("schedule_code"), rs.getString("rx_number"), rs.getObject("branch_id", UUID.class),
                            rs.getObject("invoice_id", UUID.class), rs.getString("invoice_number_snapshot"),
                            rs.getObject("doctor_id", UUID.class), rs.getString("doctor_name_snapshot"));
                });
    }

    /** Prescribers named on the matching prescriptions, most prescriptions first. Prescriptions with no prescriber are not listed. */
    public List<DoctorTally> doctorTallies(UUID tenantId, Collection<UUID> invoiceIds, Collection<UUID> branchIds) {
        return jdbc.query("""
                select p.doctor_id, max(p.doctor_name_snapshot) as doctor_name, count(*) as n
                  from prescription p""" + LINKED_WHERE + """
                   and p.doctor_id is not null
                 group by p.doctor_id
                 order by count(*) desc, max(p.doctor_name_snapshot), p.doctor_id""",
                linked(tenantId, invoiceIds, branchIds),
                (rs, n) -> new DoctorTally(rs.getObject("doctor_id", UUID.class), rs.getString("doctor_name"),
                        rs.getLong("n")));
    }

    private static MapSqlParameterSource linked(UUID tenantId, Collection<UUID> invoiceIds, Collection<UUID> branchIds) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("invoiceIds", invoiceIds)
                .addValue("branchIds", branchIds);
    }

    private static String where() {
        return " and p.branch_id in (:branchIds)"
                + " and (cast(:q as text) is null or p.rx_number ilike '%' || :q || '%' or p.invoice_number_snapshot ilike '%' || :q || '%')"
                + " and (cast(:schedule as text) is null or p.schedule_code = :schedule)"
                + " and (cast(:fromDate as date) is null or p.rx_date >= :fromDate)"
                + " and (cast(:toDate as date) is null or p.rx_date <= :toDate)";
    }

    private static MapSqlParameterSource params(Filter f) {
        return new MapSqlParameterSource("tenantId", f.tenantId()).addValue("branchIds", f.branchIds()).addValue("q", f.q())
                .addValue("schedule", f.schedule()).addValue("fromDate", f.from() == null ? null : Date.valueOf(f.from()))
                .addValue("toDate", f.to() == null ? null : Date.valueOf(f.to()));
    }

    private static Row row(java.sql.ResultSet rs, int n) throws java.sql.SQLException { return row(rs); }

    private static Row row(java.sql.ResultSet rs) throws java.sql.SQLException {
        Date date = rs.getDate("rx_date");
        Date start = rs.getDate("retention_start_date");
        return new Row(rs.getObject("id", UUID.class), rs.getObject("tenant_id", UUID.class), rs.getObject("branch_id", UUID.class),
                rs.getObject("invoice_id", UUID.class), rs.getString("invoice_number_snapshot"), rs.getString("schedule_code"),
                rs.getString("rx_number"), date == null ? null : date.toLocalDate(), rs.getBytes("patient_ciphertext"),
                rs.getBytes("patient_nonce"), rs.getBytes("wrapped_data_key"), rs.getString("wrapping_key_id"),
                (Integer) rs.getObject("retention_years"), rs.getString("retention_source"), start == null ? null : start.toLocalDate(),
                rs.getTimestamp("created_at").toInstant(), rs.getLong("version"), rs.getLong("attachment_count"),
                rs.getObject("doctor_id", UUID.class), rs.getString("doctor_name_snapshot"),
                rs.getBytes("patient_address_ciphertext"), rs.getBytes("patient_address_nonce"),
                rs.getBytes("patient_address_wrapped_key"), rs.getString("patient_address_key_id"));
    }
}
