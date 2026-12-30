package com.setupsworks.marunthagam.modules.sales.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Printing of sales invoices (POS-10, POS-25, POS-27): the insert-only print log, the verification token and the
 * letterhead facts. Plain JDBC under the caller's RLS tenant, also filtering on tenant_id. Only the verification
 * lookup is tenant-free: the token is the key and the caller runs it as the system (see the public controller).
 */
@Repository
public class SalesPrintStore {

    public record Letterhead(String companyName, String tradeName, String gstin, String companyAddress,
            String companyPhone, String companyEmail, String branchAddress, String branchPhone, String billStatement) {}

    public record EInvoice(String irn, String ackNo, Instant ackAt, String signedQr) {}

    public record PrintRow(int copyNo, String template, UUID printedBy, String printedByName, Instant printedAt) {}

    public record Verification(String docNo, LocalDate docDate, String status, BigDecimal net, String branchName,
            String companyName) {}

    private final NamedParameterJdbcTemplate jdbc;

    SalesPrintStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Locks the invoice row so two prints of one bill take copy numbers one after the other. Empty: no such invoice. */
    public Optional<InvoiceFacts> lockInvoice(UUID tenantId, UUID invoiceId) {
        return jdbc.query("""
                select id, branch_id, status, verify_token from sales_invoice
                 where tenant_id = :tenantId and id = :id and status <> 'DRAFT' for update""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", invoiceId),
                (rs, i) -> new InvoiceFacts(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class),
                        rs.getString("status"), rs.getString("verify_token"))).stream().findFirst();
    }

    public record InvoiceFacts(UUID id, UUID branchId, String status, String verifyToken) {}

    public String token(UUID tenantId, UUID invoiceId) {
        return jdbc.query("select verify_token from sales_invoice where tenant_id = :tenantId and id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", invoiceId),
                rs -> rs.next() ? rs.getString(1) : null);
    }

    public void setToken(UUID tenantId, UUID invoiceId, String token) {
        jdbc.update("update sales_invoice set verify_token = :t where tenant_id = :tenantId and id = :id and verify_token is null",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", invoiceId).addValue("t", token));
    }

    public int lastCopyNo(UUID tenantId, UUID invoiceId) {
        Integer n = jdbc.queryForObject("select coalesce(max(copy_no), 0) from sales_print_log where tenant_id = :tenantId and invoice_id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", invoiceId), Integer.class);
        return n == null ? 0 : n;
    }

    public Optional<PrintRow> findByKey(UUID tenantId, UUID userId, UUID key) {
        return jdbc.query(ROWS + " where l.tenant_id = :tenantId and l.printed_by = :user and l.idempotency_key = :key",
                new MapSqlParameterSource("tenantId", tenantId).addValue("user", userId).addValue("key", key),
                SalesPrintStore::row).stream().findFirst();
    }

    public void insert(UUID tenantId, UUID id, UUID branchId, UUID invoiceId, int copyNo, String template,
            UUID userId, UUID key, Instant now) {
        jdbc.update("""
                insert into sales_print_log (id, tenant_id, branch_id, invoice_id, copy_no, template, printed_by, printed_at,
                       idempotency_key, created_at, created_by, updated_at, updated_by, version)
                values (:id, :tenantId, :branch, :invoice, :copy, :template, :user, :at, :key, :at, :user, :at, :user, 0)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("branch", branchId)
                        .addValue("invoice", invoiceId).addValue("copy", copyNo).addValue("template", template)
                        .addValue("user", userId).addValue("key", key).addValue("at", Timestamp.from(now)));
    }

    /** Newest first. */
    public List<PrintRow> history(UUID tenantId, UUID invoiceId, int limit) {
        return jdbc.query(ROWS + " where l.tenant_id = :tenantId and l.invoice_id = :id order by l.copy_no desc limit :limit",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", invoiceId).addValue("limit", limit),
                SalesPrintStore::row);
    }

    public Optional<PrintRow> copy(UUID tenantId, UUID invoiceId, int copyNo) {
        return jdbc.query(ROWS + " where l.tenant_id = :tenantId and l.invoice_id = :id and l.copy_no = :copy",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", invoiceId).addValue("copy", copyNo),
                SalesPrintStore::row).stream().findFirst();
    }

    private static final String ROWS = """
            select l.copy_no, l.template, l.printed_by, l.printed_at,
                   (select u.full_name from app_user u where u.id = l.printed_by and u.tenant_id = l.tenant_id) as printed_by_name
              from sales_print_log l""";

    private static PrintRow row(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new PrintRow(rs.getInt("copy_no"), rs.getString("template"), rs.getObject("printed_by", UUID.class),
                rs.getString("printed_by_name"), rs.getTimestamp("printed_at").toInstant());
    }

    public Optional<Letterhead> letterhead(UUID tenantId, UUID invoiceId) {
        return jdbc.query("""
                select c.legal_name, c.trade_name, c.gstin, c.phone as company_phone, c.email as company_email,
                       concat_ws(', ', c.address_line1, c.address_line2, c.city, c.pin) as company_address,
                       concat_ws(', ', b.address_line1, b.address_line2, b.city, b.pin) as branch_address,
                       b.phone as branch_phone,
                       (select r.bill_statement from registration_type_rule r
                         where i.composition_scheme and r.code = 'COMPOSITION') as bill_statement
                  from sales_invoice i
                  join branch b on b.id = i.branch_id and b.tenant_id = i.tenant_id
                  join company c on c.id = i.company_id and c.tenant_id = i.tenant_id
                 where i.tenant_id = :tenantId and i.id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", invoiceId),
                (rs, i) -> new Letterhead(rs.getString("legal_name"), rs.getString("trade_name"), rs.getString("gstin"),
                        rs.getString("company_address"), rs.getString("company_phone"), rs.getString("company_email"),
                        rs.getString("branch_address"), rs.getString("branch_phone"), rs.getString("bill_statement"))).stream().findFirst();
    }

    /** The IRP's answer kept on the invoice (WHS-06 fills it); empty until the invoice has an IRN. */
    public Optional<EInvoice> einvoice(UUID tenantId, UUID invoiceId) {
        return jdbc.query("""
                select einvoice_irn, einvoice_ack_no, einvoice_ack_at, einvoice_signed_qr
                  from sales_invoice where tenant_id = :tenantId and id = :id and einvoice_irn is not null and einvoice_cancelled_at is null""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", invoiceId),
                (rs, i) -> new EInvoice(rs.getString("einvoice_irn"), rs.getString("einvoice_ack_no"),
                        rs.getTimestamp("einvoice_ack_at") == null ? null : rs.getTimestamp("einvoice_ack_at").toInstant(),
                        rs.getString("einvoice_signed_qr"))).stream().findFirst();
    }

    /** By token alone, across businesses (run as the system). Drafts and unprinted invoices have no token;
     * a practice bill is never confirmed as real. */
    public Optional<Verification> verify(String token) {
        return jdbc.query("""
                select i.doc_no, i.doc_date, i.status, i.grand_total, b.name as branch_name, c.legal_name
                  from sales_invoice i
                  join branch b on b.id = i.branch_id and b.tenant_id = i.tenant_id
                  join company c on c.id = i.company_id and c.tenant_id = i.tenant_id
                 where i.verify_token = :t and i.status <> 'DRAFT'
                   and not exists (select 1 from tenant_sandbox x where x.tenant_id = i.tenant_id)""",
                new MapSqlParameterSource("t", token),
                (rs, i) -> new Verification(rs.getString("doc_no"), rs.getObject("doc_date", LocalDate.class),
                        rs.getString("status"), rs.getBigDecimal("grand_total"), rs.getString("branch_name"),
                        rs.getString("legal_name"))).stream().findFirst();
    }
}
