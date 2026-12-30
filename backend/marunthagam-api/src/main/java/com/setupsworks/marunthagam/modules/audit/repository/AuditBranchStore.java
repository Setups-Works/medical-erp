package com.setupsworks.marunthagam.modules.audit.repository;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Which branch an entry is about: the branch of the record it names, read in the same transaction that wrote it. */
@Repository
public class AuditBranchStore {

    public record Branch(UUID id, String name) {
    }

    /** Kind of record -> the table that has its branch. A kind not here belongs to the whole business. */
    static final Map<String, String> TABLES = Map.ofEntries(
            Map.entry("SALES_INVOICE", "sales_invoice"), Map.entry("SALES_ORDER", "sales_order"),
            Map.entry("SALES_RETURN", "sales_return"), Map.entry("HELD_BILL", "held_bill"), Map.entry("QUOTATION", "quotation"),
            Map.entry("CASH_SHIFT", "cash_shift"), Map.entry("DELIVERY_CHALLAN", "delivery_challan"),
            Map.entry("DISPATCH_CHECK", "dispatch_check"), Map.entry("GIFT_VOUCHER", "gift_voucher"),
            Map.entry("CUSTOMER_CLAIM", "customer_claim"), Map.entry("REPLACEMENT", "replacement"),
            Map.entry("OFFER", "offer"), Map.entry("SALES_TARGET", "sales_target"), Map.entry("EWAY_BILL", "eway_bill"),
            Map.entry("PURCHASE_ORDER", "purchase_order"), Map.entry("GOODS_RECEIPT", "goods_receipt"),
            Map.entry("GRN_CHECK", "grn_check"), Map.entry("PURCHASE_INVOICE", "purchase_invoice"),
            Map.entry("PURCHASE_RETURN", "purchase_return"),
            Map.entry("SUPPLIER_CLAIM", "supplier_claim"), Map.entry("INDENT", "indent"),
            Map.entry("SHORT_BOOK", "short_book_entry"), Map.entry("STOCK_REQUEST", "stock_request"),
            Map.entry("STOCK_ADJUSTMENT", "stock_adjustment"), Map.entry("STOCK_VOUCHER", "stock_voucher"),
            Map.entry("STOCK_JOURNAL", "stock_journal"), Map.entry("STOCK_COUNT", "stock_count"),
            Map.entry("STOCK_RESERVATION", "stock_reservation"), Map.entry("STOCK_DESTRUCTION", "stock_destruction"),
            Map.entry("STOCK_LOCATION_MOVE", "stock_location_move"), Map.entry("BATCH", "batch"), Map.entry("RACK", "rack"),
            Map.entry("WAREHOUSE", "warehouse"), Map.entry("PRESCRIPTION", "prescription"), Map.entry("PHARMACIST", "pharmacist"),
            Map.entry("JOURNAL", "journal_entry"), Map.entry("VOUCHER", "voucher"),
            Map.entry("CUSTOMER_RECEIPT", "customer_receipt"), Map.entry("SUPPLIER_PAYMENT", "supplier_payment"),
            Map.entry("COLLECTION_SHEET", "collection_sheet"), Map.entry("CHEQUE_BOUNCE", "cheque_bounce"),
            Map.entry("PARTY_ADJUSTMENT", "party_adjustment"), Map.entry("CARD_TERMINAL", "card_terminal"), Map.entry("DEVICE", "device"), Map.entry("COUNTER", "counter"),
            Map.entry("PRINTER_PROFILE", "printer_profile"), Map.entry("NUMBER_SERIES", "number_series"),
            Map.entry("TRADE_CONNECTION", "trade_connection"), Map.entry("PORTAL_ACCESS", "portal_access"),
            Map.entry("CUSTOMER_FEEDBACK", "crm_feedback"));

    private final NamedParameterJdbcTemplate jdbc;

    AuditBranchStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The branch of the record, else the branch named in the change itself, else null. */
    public UUID branchOf(UUID tenantId, String entityType, String entityId, Object named) {
        UUID id = uuid(entityId);
        if (id != null) {
            if (entityType.equals("BRANCH")) {
                return known(tenantId, id);
            }
            if (entityType.equals("STOCK_TRANSFER")) {
                return first("select from_branch_id from stock_transfer where tenant_id = :t and id = :id", tenantId, id);
            }
            String table = TABLES.get(entityType);
            UUID found = table == null ? null
                    : first("select branch_id from " + table + " where tenant_id = :t and id = :id", tenantId, id);
            if (found != null) {
                return found;
            }
        }
        UUID said = named == null ? null : uuid(named.toString());
        return said == null ? null : known(tenantId, said);
    }

    public List<Branch> branches(UUID tenantId) {
        return jdbc.query("select id, name from branch where tenant_id = :t order by is_head_office desc, lower(name), id",
                new MapSqlParameterSource("t", tenantId), (rs, n) -> new Branch(rs.getObject(1, UUID.class), rs.getString(2)));
    }

    private UUID known(UUID tenantId, UUID id) {
        return first("select id from branch where tenant_id = :t and id = :id", tenantId, id);
    }

    private UUID first(String sql, UUID tenantId, UUID id) {
        List<UUID> found = jdbc.query(sql, new MapSqlParameterSource("t", tenantId).addValue("id", id),
                (rs, n) -> rs.getObject(1, UUID.class));
        return found.isEmpty() ? null : found.getFirst();
    }

    private static UUID uuid(String text) {
        if (text == null || text.length() != 36) {
            return null;
        }
        try {
            return UUID.fromString(text);
        } catch (IllegalArgumentException e) {
            return null; // some entries name a code or a setting, not a record id
        }
    }
}
