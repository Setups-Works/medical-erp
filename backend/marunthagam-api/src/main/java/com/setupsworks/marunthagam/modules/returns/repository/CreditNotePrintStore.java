package com.setupsworks.marunthagam.modules.returns.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** What a printed sales credit note shows and its insert-only print log. JDBC under the caller's RLS tenant. */
@Repository
public class CreditNotePrintStore {

    public record Paper(String companyName, String tradeName, String gstin, String companyAddress, String companyPhone,
            String branchAddress, String branchPhone, String customerAddress) {}

    /** {@code itemName} is null on a rate-difference note: its lines are one per GST rate. */
    public record Line(int lineNo, String itemName, String batchNo, BigDecimal qty, BigDecimal rate, BigDecimal gstRate,
            BigDecimal taxable, BigDecimal cgst, BigDecimal sgst, BigDecimal igst, BigDecimal total) {}

    public record PrintRow(UUID creditNoteId, int copyNo, UUID printedBy, String printedByName, Instant printedAt) {}

    private static final String ROWS = """
            select l.credit_note_id, l.copy_no, l.printed_by, l.printed_at,
                   (select u.full_name from app_user u where u.id = l.printed_by and u.tenant_id = l.tenant_id) as printed_by_name
              from sales_credit_note_print_log l
             where l.tenant_id = :tenantId""";

    private final NamedParameterJdbcTemplate jdbc;

    CreditNotePrintStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The buyer's address as the invoice kept it; the customer's own address when the note names no invoice. */
    public Optional<Paper> paper(UUID tenantId, UUID noteId) {
        return jdbc.query("""
                select c.legal_name, c.trade_name, c.gstin, c.phone as company_phone,
                       concat_ws(', ', c.address_line1, c.address_line2, c.city, c.pin) as company_address,
                       concat_ws(', ', b.address_line1, b.address_line2, b.city, b.pin) as branch_address,
                       b.phone as branch_phone,
                       coalesce(si.buyer_address, si.walkin_address,
                                (select concat_ws(', ', a.line1, a.line2, a.city, a.pincode) from party_address a
                                  where a.party_id = n.party_id and a.tenant_id = n.tenant_id
                                  order by a.created_at, a.id limit 1)) as customer_address
                  from sales_credit_note n
                  join branch b on b.id = n.branch_id and b.tenant_id = n.tenant_id
                  join company c on c.id = b.company_id and c.tenant_id = b.tenant_id
                  left join sales_invoice si on si.id = n.sales_invoice_id and si.tenant_id = n.tenant_id
                 where n.tenant_id = :tenantId and n.id = :id""", ids(tenantId, noteId),
                (rs, i) -> new Paper(rs.getString("legal_name"), rs.getString("trade_name"), rs.getString("gstin"),
                        rs.getString("company_address"), rs.getString("company_phone"), rs.getString("branch_address"),
                        rs.getString("branch_phone"), rs.getString("customer_address"))).stream().findFirst();
    }

    public List<Line> lines(UUID tenantId, UUID noteId) {
        List<Line> goods = jdbc.query("""
                select l.line_no, l.item_name, l.batch_no, l.qty, l.rate, l.gst_rate, l.taxable, l.cgst, l.sgst, l.igst,
                       l.line_total
                  from sales_return_line l
                  join sales_credit_note n on n.sales_return_id = l.return_id and n.tenant_id = l.tenant_id
                 where n.tenant_id = :tenantId and n.id = :id
                 order by l.line_no""", ids(tenantId, noteId), CreditNotePrintStore::line);
        if (!goods.isEmpty()) {
            return goods;
        }
        return jdbc.query("""
                select l.line_no, null::varchar as item_name, null::varchar as batch_no, null::numeric as qty,
                       null::numeric as rate, l.gst_rate, l.taxable, l.cgst, l.sgst, l.igst,
                       l.taxable + l.cgst + l.sgst + l.igst as line_total
                  from rate_note_line l
                 where l.tenant_id = :tenantId and l.credit_note_id = :id
                 order by l.line_no""", ids(tenantId, noteId), CreditNotePrintStore::line);
    }

    /** Holds the note's row, so two people printing at once never share a copy number. */
    public Optional<String> lockStatus(UUID tenantId, UUID noteId) {
        return jdbc.queryForList("select status from sales_credit_note where tenant_id = :tenantId and id = :id for update",
                ids(tenantId, noteId), String.class).stream().findFirst();
    }

    public int lastCopyNo(UUID tenantId, UUID noteId) {
        Integer n = jdbc.queryForObject("select coalesce(max(copy_no), 0) from sales_credit_note_print_log "
                + "where tenant_id = :tenantId and credit_note_id = :id", ids(tenantId, noteId), Integer.class);
        return n == null ? 0 : n;
    }

    public Optional<PrintRow> findByKey(UUID tenantId, UUID userId, UUID key) {
        return jdbc.query(ROWS + " and l.printed_by = :user and l.idempotency_key = :key",
                new MapSqlParameterSource("tenantId", tenantId).addValue("user", userId).addValue("key", key),
                CreditNotePrintStore::row).stream().findFirst();
    }

    /** Newest first. */
    public List<PrintRow> history(UUID tenantId, UUID noteId, int limit) {
        return jdbc.query(ROWS + " and l.credit_note_id = :id order by l.copy_no desc limit :limit",
                ids(tenantId, noteId).addValue("limit", limit), CreditNotePrintStore::row);
    }

    public void insert(UUID tenantId, UUID id, UUID noteId, int copyNo, UUID userId, UUID key, Instant now) {
        jdbc.update("""
                insert into sales_credit_note_print_log (id, tenant_id, credit_note_id, copy_no, printed_by, printed_at,
                       idempotency_key, created_at, created_by)
                values (:row, :tenantId, :id, :copy, :user, :at, :key, :at, :user)""",
                ids(tenantId, noteId).addValue("row", id).addValue("copy", copyNo).addValue("user", userId)
                        .addValue("key", key).addValue("at", Timestamp.from(now)));
    }

    private static MapSqlParameterSource ids(UUID tenantId, UUID noteId) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("id", noteId);
    }

    private static PrintRow row(ResultSet rs, int i) throws SQLException {
        return new PrintRow(rs.getObject("credit_note_id", UUID.class), rs.getInt("copy_no"),
                rs.getObject("printed_by", UUID.class), rs.getString("printed_by_name"),
                rs.getTimestamp("printed_at").toInstant());
    }

    private static Line line(ResultSet rs, int i) throws SQLException {
        return new Line(rs.getInt("line_no"), rs.getString("item_name"), rs.getString("batch_no"),
                rs.getBigDecimal("qty"), rs.getBigDecimal("rate"), rs.getBigDecimal("gst_rate"),
                rs.getBigDecimal("taxable"), rs.getBigDecimal("cgst"), rs.getBigDecimal("sgst"),
                rs.getBigDecimal("igst"), rs.getBigDecimal("line_total"));
    }
}
