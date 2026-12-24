package com.setupsworks.marunthagam.modules.purchase.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@code purchase_inbox}, its senders and bills, under the RLS tenant (except {@link #owner}). */
@Repository
public class PurchaseInboxStore {

    public record Inbox(String token, UUID branchId, long version) {
    }

    public record Owner(UUID tenantId, UUID runAs) {
    }

    public record Bill(UUID id, String sender, String subject, Instant receivedAt, String fileName, UUID attachmentId,
            UUID supplierId, String status, String reasons, String rateChanges, String invoiceNo,
            LocalDate invoiceDate, UUID purchaseInvoiceId, long version) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    PurchaseInboxStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Whose address this is; needs no signed-in business (a database function that answers only this). */
    public Optional<Owner> owner(String token) {
        return jdbc.query("select tenant_id, run_as from purchase_inbox_owner(:token)",
                new MapSqlParameterSource("token", token), (rs, n) -> new Owner(
                        rs.getObject("tenant_id", UUID.class), rs.getObject("run_as", UUID.class)))
                .stream().findFirst();
    }

    public Optional<Inbox> inbox(UUID tenantId) {
        return jdbc.query("select token, branch_id, version from purchase_inbox where tenant_id = :tenantId",
                new MapSqlParameterSource("tenantId", tenantId), (rs, n) -> new Inbox(rs.getString("token"),
                        rs.getObject("branch_id", UUID.class), rs.getLong("version")))
                .stream().findFirst();
    }

    public void saveInbox(UUID tenantId, String token, UUID branchId, UUID by, Instant now) {
        jdbc.update("""
                insert into purchase_inbox (tenant_id, token, branch_id, run_as, created_at, created_by, updated_at,
                                            updated_by)
                values (:tenantId, :token, :branch, :by, :now, :by, :now, :by)
                on conflict (tenant_id) do update set token = excluded.token, branch_id = excluded.branch_id,
                       run_as = excluded.run_as, updated_at = excluded.updated_at, updated_by = excluded.updated_by,
                       version = purchase_inbox.version + 1""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("token", token).addValue("branch", branchId)
                        .addValue("by", by, Types.OTHER).addValue("now", Timestamp.from(now)));
    }

    public Optional<UUID> senderSupplier(UUID tenantId, String email) {
        return jdbc.queryForList("""
                select party_id from purchase_inbox_sender where tenant_id = :tenantId and email = :email""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("email", email), UUID.class)
                .stream().findFirst();
    }

    public void saveSender(UUID tenantId, String email, UUID supplierId, UUID by, Instant now) {
        jdbc.update("""
                insert into purchase_inbox_sender (tenant_id, email, party_id, created_at, created_by, updated_at,
                                                   updated_by)
                values (:tenantId, :email, :party, :now, :by, :now, :by)
                on conflict (tenant_id, email) do update set party_id = excluded.party_id,
                       updated_at = excluded.updated_at, updated_by = excluded.updated_by,
                       version = purchase_inbox_sender.version + 1""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("email", email).addValue("party", supplierId)
                        .addValue("by", by, Types.OTHER).addValue("now", Timestamp.from(now)));
    }

    /** False when this message's file is already here (delivered twice). */
    public boolean insertBill(UUID tenantId, UUID id, String mailKey, int partNo, String sender, String subject,
            String fileName, String reasonsJson, UUID by, Instant now) {
        return jdbc.update("""
                insert into purchase_inbox_bill (id, tenant_id, mail_key, part_no, sender, subject, received_at,
                        file_name, status, reasons, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :key, :part, :sender, :subject, :now, :file, 'NEEDS_REVIEW',
                        cast(:reasons as jsonb), :now, :by, :now, :by)
                on conflict (tenant_id, mail_key, part_no) do nothing""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("key", mailKey)
                        .addValue("part", partNo).addValue("sender", sender).addValue("subject", subject, Types.VARCHAR)
                        .addValue("file", fileName, Types.VARCHAR).addValue("reasons", reasonsJson)
                        .addValue("by", by, Types.OTHER).addValue("now", Timestamp.from(now))) == 1;
    }

    public void setAttachment(UUID tenantId, UUID id, UUID attachmentId) {
        jdbc.update("""
                update purchase_inbox_bill set attachment_id = :attachment where tenant_id = :tenantId and id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id)
                        .addValue("attachment", attachmentId));
    }

    public Optional<Bill> bill(UUID tenantId, UUID id, boolean lock) {
        return jdbc.query("select * from purchase_inbox_bill where tenant_id = :tenantId and id = :id"
                + (lock ? " for update" : ""), new MapSqlParameterSource("tenantId", tenantId).addValue("id", id),
                (rs, n) -> bill(rs)).stream().findFirst();
    }

    /** Newest first; {@code status} null is every status. */
    public List<Bill> bills(UUID tenantId, String status, int limit, long offset) {
        return jdbc.query("""
                select * from purchase_inbox_bill
                 where tenant_id = :tenantId and (cast(:status as varchar) is null or status = :status)
                 order by received_at desc, id desc limit :limit offset :offset""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("status", status, Types.VARCHAR)
                        .addValue("limit", limit).addValue("offset", offset), (rs, n) -> bill(rs));
    }

    public long count(UUID tenantId, String status) {
        return jdbc.queryForObject("""
                select count(*) from purchase_inbox_bill
                 where tenant_id = :tenantId and (cast(:status as varchar) is null or status = :status)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("status", status, Types.VARCHAR), Long.class);
    }

    public void update(UUID tenantId, Bill b, UUID by, Instant now) {
        jdbc.update("""
                update purchase_inbox_bill set party_id = :party, status = :status, reasons = cast(:reasons as jsonb),
                       rate_changes = cast(:changes as jsonb), invoice_no = :invoiceNo, invoice_date = :invoiceDate,
                       purchase_invoice_id = :invoice, updated_at = :now, updated_by = :by, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", b.id())
                        .addValue("party", b.supplierId(), Types.OTHER).addValue("status", b.status())
                        .addValue("reasons", b.reasons()).addValue("changes", b.rateChanges())
                        .addValue("invoiceNo", b.invoiceNo(), Types.VARCHAR)
                        .addValue("invoiceDate", b.invoiceDate() == null ? null : Date.valueOf(b.invoiceDate()),
                                Types.DATE)
                        .addValue("invoice", b.purchaseInvoiceId(), Types.OTHER)
                        .addValue("by", by, Types.OTHER).addValue("now", Timestamp.from(now)));
    }

    /** The rate on the newest posted purchase of each medicine from this supplier. */
    public Map<UUID, BigDecimal> lastRates(UUID tenantId, UUID supplierId, Collection<UUID> itemIds) {
        Map<UUID, BigDecimal> out = new HashMap<>();
        if (!itemIds.isEmpty()) {
            jdbc.query("""
                    select distinct on (l.item_id) l.item_id, l.rate from purchase_line l
                      join purchase_invoice i on i.id = l.invoice_id and i.tenant_id = l.tenant_id
                     where i.tenant_id = :tenantId and i.party_id = :party and i.status = 'POSTED'
                       and l.item_id in (:items)
                     order by l.item_id, i.doc_date desc, i.id desc""",
                    new MapSqlParameterSource("tenantId", tenantId).addValue("party", supplierId)
                            .addValue("items", itemIds),
                    rs -> {
                        out.put(rs.getObject("item_id", UUID.class), rs.getBigDecimal("rate"));
                    });
        }
        return out;
    }

    private static Bill bill(ResultSet rs) throws SQLException {
        Date date = rs.getDate("invoice_date");
        return new Bill(rs.getObject("id", UUID.class), rs.getString("sender"), rs.getString("subject"),
                rs.getTimestamp("received_at").toInstant(), rs.getString("file_name"),
                rs.getObject("attachment_id", UUID.class), rs.getObject("party_id", UUID.class),
                rs.getString("status"), rs.getString("reasons"), rs.getString("rate_changes"),
                rs.getString("invoice_no"), date == null ? null : date.toLocalDate(),
                rs.getObject("purchase_invoice_id", UUID.class), rs.getLong("version"));
    }
}
