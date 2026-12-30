package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Sales invoices, read side (POS-20 list and details): plain JDBC under the caller's RLS tenant, filtering on tenant_id as well.
 * Joins the branch name and, for a named customer, the party. Drafts are never read. Only fixed SQL fragments are
 * joined; every value is a bound parameter.
 */
@Repository
public class SalesInvoiceStore {

    public record CreateHeader(UUID id, UUID branchId, UUID companyId, UUID fyId, String docNo, LocalDate docDate,
            String saleType, UUID partyId, String customerName, String customerGstin, String paymentMode,
            BigDecimal gross, BigDecimal discount, BigDecimal taxable, BigDecimal cgst, BigDecimal sgst,
            BigDecimal igst, BigDecimal cess, BigDecimal roundOff, BigDecimal net, String printTemplate,
            boolean composition, boolean billOfSupply, BigDecimal tcsPct, BigDecimal tcsAmount,
            BigDecimal tdsPct, BigDecimal tdsAmount, String buyerDl, String sellerDl,
            UUID pharmacistId, String pharmacistName, String pharmacistRegNo, String pharmacistCouncilState) {}

    public record CreateLine(UUID id, int lineNo, UUID itemId, String itemName, UUID batchId, String batchNo,
            LocalDate expiry, BigDecimal qty, BigDecimal freeQty, BigDecimal mrp, BigDecimal rate,
            BigDecimal discountPct, BigDecimal cashDiscountPct, BigDecimal specialDiscountPct,
            BigDecimal discount, BigDecimal gstRate, BigDecimal taxable, BigDecimal cgst, BigDecimal sgst,
            BigDecimal igst, BigDecimal lineTotal) {}

    public record PartyFacts(UUID id, String name, String gstin, String dlNo, BigDecimal discountPct,
            BigDecimal cashDiscountPct, BigDecimal specialDiscountPct) {}

    /** {@code gstRate} is null when no rate is set for the HSN: 0 % is a real rate, so it can't stand for "not set". */
    public record ItemFacts(UUID id, String name, BigDecimal gstRate, BigDecimal unitsPerPack) {}

    public record BatchFacts(UUID id, String batchNo, LocalDate expiry, BigDecimal mrp, BigDecimal ptr, BigDecimal stock,
            UUID itemId, String status) {}

    public record PharmacistFacts(UUID id, String name, String regNo, String councilState) {}

    public record Row(UUID id, String docNo, LocalDate docDate, UUID branchId, String branchName, String customerName,
            String customerGstin, UUID partyId, String status, String saleType, long lineCount, BigDecimal gross, BigDecimal discount,
            BigDecimal taxable, BigDecimal tax, BigDecimal roundOff, BigDecimal net, Instant postedAt) {
    }

    /** Totals over the whole filtered set. {@code netTotal} leaves cancelled invoices out. */
    public record Summary(long invoiceCount, BigDecimal netTotal, long cancelledCount) {
    }

    /** List filters; every one is optional. {@code status} is POSTED or CANCELLED (null = both). */
    public record Filter(String status, String saleType, UUID partyId, UUID branchId, String pattern, LocalDate from, LocalDate to) {
    }

    /** One invoice with everything the details page shows besides its lines. */
    public record Header(UUID id, String docNo, LocalDate docDate, UUID branchId, String branchName, UUID companyId,
            String companyName, String status, String saleType, UUID partyId, String customerName,
            String customerGstin, String paymentModeLabel, BigDecimal gross, BigDecimal discount, BigDecimal taxable,
            BigDecimal cgst, BigDecimal sgst, BigDecimal igst, BigDecimal cess, BigDecimal roundOff, BigDecimal net,
            Instant postedAt, Instant cancelledAt, String cancelReason, String createdByName, long version,
            String printTemplate, boolean composition, boolean billOfSupply, BigDecimal tcsPct,
            BigDecimal tcsAmount, BigDecimal tdsPct, BigDecimal tdsAmount, String buyerDl, String sellerDl,
            UUID pharmacistId, String pharmacistName, String pharmacistRegNo, String pharmacistCouncilState) {
    }

    /** One invoice line as stored (a snapshot: the item name, batch and tax are what was sold, not today's master). */
    public record Line(UUID id, UUID batchId, int lineNo, UUID itemId, String itemName, String batchNo, LocalDate expiryDate,
            BigDecimal qty, BigDecimal freeQty, BigDecimal mrp, BigDecimal rate, BigDecimal discountPct,
            BigDecimal discount, BigDecimal gstRate, BigDecimal taxable, BigDecimal cgst, BigDecimal sgst,
            BigDecimal igst, BigDecimal lineTotal, String hsnCode) {
    }

    private static final String FROM = """
              from sales_invoice i
              join branch b on b.id = i.branch_id and b.tenant_id = i.tenant_id
              left join party p on p.id = i.party_id and p.tenant_id = i.tenant_id
             where i.tenant_id = :tenantId and i.status <> 'DRAFT'""";

    private final NamedParameterJdbcTemplate jdbc;

    SalesInvoiceStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Summary summary(UUID tenantId, Filter f) {
        MapSqlParameterSource p = tenant(tenantId);
        String where = filter(f, p);
        return jdbc.queryForObject("""
                select count(*) as invoice_count,
                       coalesce(sum(i.grand_total) filter (where i.status <> 'CANCELLED'), 0) as net_total,
                       count(*) filter (where i.status = 'CANCELLED') as cancelled_count
                """ + FROM + where, p, (rs, n) -> new Summary(rs.getLong("invoice_count"),
                rs.getBigDecimal("net_total"), rs.getLong("cancelled_count")));
    }

    /** Newest first by invoice date, ties by id (UUIDv7, time-ordered) so pages never overlap. */
    public List<Row> page(UUID tenantId, Filter f, int offset, int limit) {
        MapSqlParameterSource p = tenant(tenantId).addValue("offset", offset).addValue("limit", limit);
        return jdbc.query("""
                select i.id, i.doc_no, i.doc_date, i.branch_id, b.name as branch_name,
                       coalesce(i.customer_name, p.name) as customer_name, i.customer_gstin, i.party_id, i.status, i.sale_type,
                       (select count(*) from sales_line l where l.tenant_id = i.tenant_id and l.invoice_id = i.id)
                           as line_count,
                       i.gross_total, i.discount_total, i.taxable_total,
                       i.cgst_total + i.sgst_total + i.igst_total + i.cess_total as tax_total, i.round_off,
                       i.grand_total, i.posted_at
                """ + FROM + filter(f, p) + " order by i.doc_date desc, i.id desc offset :offset limit :limit", p,
                SalesInvoiceStore::row);
    }

    /** One non-draft invoice of the tenant; empty for an unknown id, another tenant's id or a draft. */
    public Optional<Header> find(UUID tenantId, UUID id) {
        MapSqlParameterSource p = tenant(tenantId).addValue("id", id);
        return jdbc.query("""
                select i.id, i.doc_no, i.doc_date, i.branch_id, b.name as branch_name, i.company_id,
                       (select c.legal_name from company c where c.id = i.company_id and c.tenant_id = i.tenant_id)
                           as company_name,
                       i.status, i.sale_type, i.party_id, coalesce(i.customer_name, p.name) as customer_name,
                       i.customer_gstin, i.payment_mode_label, i.gross_total, i.discount_total, i.taxable_total,
                       i.cgst_total, i.sgst_total, i.igst_total, i.cess_total, i.round_off, i.grand_total,
                       i.posted_at, i.cancelled_at, i.cancel_reason,
                       (select u.full_name from app_user u where u.id = i.created_by and u.tenant_id = i.tenant_id)
                           as created_by_name, i.version, i.print_template, i.composition_scheme,
                           i.bill_of_supply, i.tcs_pct, i.tcs_amount, i.tds_pct, i.tds_amount,
                           i.buyer_dl_no, i.seller_dl_no, i.pharmacist_id, i.pharmacist_name,
                           i.pharmacist_reg_no, i.pharmacist_council_state
                """ + FROM + " and i.id = :id", p, SalesInvoiceStore::header).stream().findFirst();
    }

    /** What only a counter bill carries: the patient or walk-in, the doctor, the place of supply (POS-05, POS-30, GST-01). */
    public record Counter(String mobile, Integer age, String gender, String address, String doctorName, String placeOfSupply,
            BigDecimal servicesTotal) {
    }

    public record ServiceLine(int lineNo, String name, String sacCode, BigDecimal qty, BigDecimal rate, BigDecimal gstRate,
            BigDecimal taxable, BigDecimal cgst, BigDecimal sgst, BigDecimal igst, BigDecimal lineTotal) {
    }

    public Optional<Counter> counter(UUID tenantId, UUID invoiceId) {
        return jdbc.query("""
                select i.walkin_mobile, i.walkin_age, i.walkin_address, i.doctor_name, i.services_total,
                       (select o.label from lookup_option o where o.list_code = 'gender' and o.code = i.walkin_gender) as gender,
                       (select s.name from state s where s.code = i.place_of_supply) as place
                  from sales_invoice i where i.tenant_id = :tenantId and i.id = :id""", tenant(tenantId).addValue("id", invoiceId),
                (rs, n) -> new Counter(rs.getString("walkin_mobile"), (Integer) rs.getObject("walkin_age", Integer.class),
                        rs.getString("gender"), rs.getString("walkin_address"), rs.getString("doctor_name"), rs.getString("place"),
                        rs.getBigDecimal("services_total"))).stream().findFirst();
    }

    public List<ServiceLine> serviceLines(UUID tenantId, UUID invoiceId) {
        return jdbc.query("""
                select line_no, name, sac_code, qty, rate, gst_rate, taxable, cgst, sgst, igst, line_total
                  from sales_service_line where tenant_id = :tenantId and invoice_id = :id order by line_no""",
                tenant(tenantId).addValue("id", invoiceId),
                (rs, n) -> new ServiceLine(rs.getInt("line_no"), rs.getString("name"), rs.getString("sac_code"), rs.getBigDecimal("qty"),
                        rs.getBigDecimal("rate"), rs.getBigDecimal("gst_rate"), rs.getBigDecimal("taxable"), rs.getBigDecimal("cgst"),
                        rs.getBigDecimal("sgst"), rs.getBigDecimal("igst"), rs.getBigDecimal("line_total")));
    }

    /** The lines of an invoice in the order they were entered. */
    public List<Line> lines(UUID tenantId, UUID invoiceId) {
        return jdbc.query("""
                select id, batch_id, line_no, item_id, item_name, batch_no, expiry_date, qty, free_qty, mrp, rate, discount_pct,
                       discount, gst_rate, taxable, cgst, sgst, igst, line_total, hsn_code
                  from sales_line
                 where tenant_id = :tenantId and invoice_id = :id
                 order by line_no""", tenant(tenantId).addValue("id", invoiceId), SalesInvoiceStore::line);
    }

    public Optional<UUID> findByKey(UUID tenantId, UUID userId, UUID idempotencyKey) {
        if (idempotencyKey == null) return Optional.empty();
        return jdbc.query("""
                select id from sales_invoice
                 where tenant_id = :tenantId and idempotency_key = :key
                   and (cast(:userId as uuid) is null or created_by = :userId)
                 limit 1""",
                tenant(tenantId).addValue("key", idempotencyKey).addValue("userId", userId),
                (rs, n) -> rs.getObject("id", UUID.class)).stream().findFirst();
    }

    public Optional<PartyFacts> party(UUID tenantId, UUID partyId) {
        return jdbc.query("""
                select p.id, p.name, p.gstin,
                       (select pl.number from party_licence pl
                         where pl.tenant_id = p.tenant_id and pl.party_id = p.id
                           and pl.kind = 'DRUG'
                         order by pl.valid_to desc limit 1) as dl_no,
                       p.discount_pct, p.cash_discount_pct, p.special_discount_pct
                  from party p
                 where p.tenant_id = :tenantId and p.id = :id
                   and p.party_type in ('CUSTOMER', 'RETAILER') and p.is_active
                 limit 1""",
                tenant(tenantId).addValue("id", partyId),
                (rs, n) -> new PartyFacts(rs.getObject("id", UUID.class), rs.getString("name"),
                        rs.getString("gstin"), rs.getString("dl_no"),
                        rs.getBigDecimal("discount_pct"), rs.getBigDecimal("cash_discount_pct"),
                        rs.getBigDecimal("special_discount_pct"))).stream().findFirst();
    }

    public Optional<ItemFacts> item(UUID tenantId, UUID itemId) {
        return jdbc.query("""
                select i.id, i.name, i.pack_quantity as units_per_pack,
                       (select hr.rate from hsn_tax h
                                  join tax_rate hr on hr.id = h.tax_rate_id and hr.tenant_id = h.tenant_id
                                 where h.tenant_id = :tenantId and h.hsn = i.hsn_code
                                   and h.valid_from <= (now() at time zone 'Asia/Kolkata')::date
                                   and (h.valid_to is null or h.valid_to >= (now() at time zone 'Asia/Kolkata')::date)
                                 order by h.valid_from desc limit 1) as gst_rate
                  from item i
                 where i.tenant_id = :tenantId and i.id = :id and i.is_active
                 limit 1""",
                tenant(tenantId).addValue("id", itemId),
                (rs, n) -> new ItemFacts(rs.getObject("id", UUID.class), rs.getString("name"),
                        rs.getBigDecimal("gst_rate"), rs.getBigDecimal("units_per_pack"))).stream().findFirst();
    }

    public Optional<BatchFacts> batch(UUID tenantId, UUID branchId, UUID batchId) {
        return jdbc.query("""
                select b.id, b.item_id, b.status, b.batch_no, b.expiry_date, b.mrp, b.ptr,
                       coalesce(sb.qty, 0) as stock
                  from batch b
                  left join stock_balance sb on sb.batch_id = b.id and sb.tenant_id = b.tenant_id
                 where b.tenant_id = :tenantId and b.branch_id = :branchId and b.id = :id
                 limit 1""",
                tenant(tenantId).addValue("branchId", branchId).addValue("id", batchId),
                (rs, n) -> new BatchFacts(rs.getObject("id", UUID.class), rs.getString("batch_no"),
                        rs.getDate("expiry_date").toLocalDate(), rs.getBigDecimal("mrp"),
                        rs.getBigDecimal("ptr"), rs.getBigDecimal("stock"),
                        rs.getObject("item_id", UUID.class), rs.getString("status"))).stream().findFirst();
    }

    public Optional<PharmacistFacts> pharmacist(UUID tenantId, UUID branchId, UUID pharmacistId) {
        return jdbc.query("""
                select id, name, reg_no, council_state
                  from pharmacist
                 where tenant_id = :tenantId and id = :id and is_active
                   and (branch_id is null or branch_id = :branchId)
                 limit 1""",
                tenant(tenantId).addValue("branchId", branchId).addValue("id", pharmacistId),
                (rs, n) -> new PharmacistFacts(rs.getObject("id", UUID.class), rs.getString("name"),
                        rs.getString("reg_no"), rs.getString("council_state"))).stream().findFirst();
    }

    public boolean templateExists(UUID tenantId, String code) {
        return !jdbc.queryForList("""
                select 1 from sales_print_template
                 where tenant_id = :tenantId and code = :code and active
                 limit 1""",
                tenant(tenantId).addValue("code", code), Integer.class).isEmpty();
    }

    public record PrintTemplate(String code, String name, String paperSize) {}

    public List<PrintTemplate> printTemplates(UUID tenantId) {
        return jdbc.query("""
                select code, name, paper_size
                  from sales_print_template
                 where tenant_id = :tenantId and active
                 order by case code when 'THERMAL_2' then 1 when 'THERMAL_3' then 2
                                    when 'A4' then 3 else 4 end""",
                tenant(tenantId),
                (rs, n) -> new PrintTemplate(rs.getString("code"), rs.getString("name"),
                        rs.getString("paper_size")));
    }

    public Optional<String> branchState(UUID tenantId, UUID branchId) {
        return jdbc.query("""
                select state_code from branch where tenant_id = :tenantId and id = :id limit 1""",
                tenant(tenantId).addValue("id", branchId),
                (rs, n) -> rs.getString("state_code")).stream().findFirst();
    }

    public record BranchFacts(UUID id, UUID companyId, String name) {}

    public Optional<BranchFacts> branch(UUID tenantId, UUID branchId) {
        return jdbc.query("""
                select b.id, b.company_id, b.name
                  from branch b
                 where b.tenant_id = :tenantId and b.id = :id
                 limit 1""",
                tenant(tenantId).addValue("id", branchId),
                (rs, n) -> new BranchFacts(rs.getObject("id", UUID.class),
                        rs.getObject("company_id", UUID.class), rs.getString("name"))).stream().findFirst();
    }

    public Optional<String> companyState(UUID tenantId, UUID companyId) {
        return jdbc.query("""
                select state_code from company where tenant_id = :tenantId and id = :id limit 1""",
                tenant(tenantId).addValue("id", companyId),
                (rs, n) -> rs.getString("state_code")).stream().findFirst();
    }

    /**
     * The seller's drug licence number printed on the bill (Rule 65(3), CMP-05): the branch's own drug licence, else the company's, preferring the kind that matches the sale
     * ({@code preferredKind}: the retail or the wholesale licence), then the one valid longest. The kinds are the tenancy module's {@code DRUG_*} licences.
     */
    public Optional<String> branchDl(UUID tenantId, UUID branchId, String preferredKind) {
        return jdbc.query("""
                select l.number from licence l
                  join branch b on b.id = :id and b.tenant_id = l.tenant_id
                 where l.tenant_id = :tenantId and l.kind like 'DRUG\\_%'
                   and (l.branch_id = :id or (l.branch_id is null and l.company_id = b.company_id))
                 order by (l.kind = :kind) desc, (l.branch_id is not null) desc, l.valid_to desc nulls last limit 1""",
                tenant(tenantId).addValue("id", branchId).addValue("kind", preferredKind),
                (rs, n) -> rs.getString("number")).stream().findFirst();
    }

    /** A retailer's (wholesale customer's) drug licence state: whether the party is a retailer and the latest end date of its drug licences (null when it has none). */
    public record RetailerLicence(boolean retailer, java.time.LocalDate validTo) {}

    public Optional<RetailerLicence> retailerLicence(UUID tenantId, UUID partyId) {
        return jdbc.query("""
                select p.party_type = 'RETAILER' as retailer,
                       (select max(pl.valid_to) from party_licence pl where pl.tenant_id = p.tenant_id and pl.party_id = p.id and pl.kind = 'DRUG') as valid_to
                  from party p where p.tenant_id = :tenantId and p.id = :id""",
                tenant(tenantId).addValue("id", partyId),
                (rs, n) -> new RetailerLicence(rs.getBoolean("retailer"), rs.getDate("valid_to") == null ? null : rs.getDate("valid_to").toLocalDate())).stream().findFirst();
    }

    /** One additional charge as stored (DOC-06). */
    public record ChargeRow(UUID id, String kind, BigDecimal amount, BigDecimal gstRate, BigDecimal gstAmount) {}

    /** The parts of a fresh draft that are not in the header insert: its charges (rows and totals) and which lines are replacements. */
    public void saveExtras(UUID tenantId, UUID invoiceId, List<ChargeRow> charges, BigDecimal chargesTotal, BigDecimal chargesGstTotal, List<Integer> replacementLineNos) {
        for (ChargeRow c : charges) {
            jdbc.update("insert into sales_invoice_charge (id, tenant_id, invoice_id, kind, amount, gst_rate, gst_amount) values (:id, :tenantId, :i, :k, :a, :r, :g)",
                    tenant(tenantId).addValue("id", c.id()).addValue("i", invoiceId).addValue("k", c.kind()).addValue("a", c.amount()).addValue("r", c.gstRate()).addValue("g", c.gstAmount()));
        }
        if (!charges.isEmpty()) {
            jdbc.update("update sales_invoice set charges_total = :a, charges_gst_total = :g where tenant_id = :tenantId and id = :i", tenant(tenantId).addValue("i", invoiceId).addValue("a", chargesTotal).addValue("g", chargesGstTotal));
        }
        for (int no : replacementLineNos) {
            jdbc.update("update sales_line set replacement = true where tenant_id = :tenantId and invoice_id = :i and line_no = :n", tenant(tenantId).addValue("i", invoiceId).addValue("n", no));
        }
    }

    /** {@code placeOfSupply} is the GST state code of the buyer (GST-01). The medicine's HSN, maker, pack and schedule are copied onto each line. */
    public void insert(UUID tenantId, CreateHeader h, List<CreateLine> lines, String placeOfSupply,
            UUID idempotencyKey, UUID userId, Instant now) {
        Timestamp ts = Timestamp.from(now);
        MapSqlParameterSource p = tenant(tenantId)
                .addValue("id", h.id()).addValue("branchId", h.branchId()).addValue("companyId", h.companyId())
                .addValue("fyId", h.fyId()).addValue("docNo", h.docNo()).addValue("docDate", h.docDate())
                .addValue("saleType", h.saleType()).addValue("partyId", h.partyId(), Types.OTHER)
                .addValue("customerName", h.customerName()).addValue("customerGstin", h.customerGstin())
                .addValue("paymentMode", h.paymentMode()).addValue("gross", h.gross()).addValue("discount", h.discount())
                .addValue("taxable", h.taxable()).addValue("cgst", h.cgst()).addValue("sgst", h.sgst())
                .addValue("igst", h.igst()).addValue("cess", h.cess()).addValue("roundOff", h.roundOff())
                .addValue("net", h.net()).addValue("printTemplate", h.printTemplate())
                .addValue("composition", h.composition()).addValue("billOfSupply", h.billOfSupply())
                .addValue("tcsPct", h.tcsPct()).addValue("tcsAmount", h.tcsAmount())
                .addValue("tdsPct", h.tdsPct()).addValue("tdsAmount", h.tdsAmount())
                .addValue("buyerDl", h.buyerDl()).addValue("sellerDl", h.sellerDl())
                .addValue("pharmacistId", h.pharmacistId(), Types.OTHER)
                .addValue("pharmacistName", h.pharmacistName()).addValue("pharmacistRegNo", h.pharmacistRegNo())
                .addValue("pharmacistCouncilState", h.pharmacistCouncilState())
                .addValue("place", placeOfSupply, Types.VARCHAR)
                .addValue("key", idempotencyKey, Types.OTHER).addValue("now", ts).addValue("by", userId, Types.OTHER);
        jdbc.update("""
                insert into sales_invoice (
                    id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, sale_type, party_id,
                    customer_name, customer_gstin, payment_mode_label, status, gross_total, discount_total,
                    taxable_total, cgst_total, sgst_total, igst_total, cess_total, round_off, grand_total,
                    idempotency_key, print_template, composition_scheme, bill_of_supply, tcs_pct, tcs_amount,
                    tds_pct, tds_amount, buyer_dl_no, seller_dl_no, pharmacist_id, pharmacist_name,
                    pharmacist_reg_no, pharmacist_council_state, place_of_supply, created_at, created_by, updated_at, updated_by
                ) values (
                    :id, :tenantId, :branchId, :companyId, :fyId, :docNo, :docDate, :saleType, :partyId,
                    :customerName, :customerGstin, :paymentMode, 'DRAFT', :gross, :discount, :taxable, :cgst,
                    :sgst, :igst, :cess, :roundOff, :net, :key, :printTemplate, :composition, :billOfSupply,
                    :tcsPct, :tcsAmount, :tdsPct, :tdsAmount, :buyerDl, :sellerDl, :pharmacistId,
                    :pharmacistName, :pharmacistRegNo, :pharmacistCouncilState, :place, :now, :by, :now, :by
                )""", p);
        for (CreateLine l : lines) {
            MapSqlParameterSource lp = tenant(tenantId).addValue("id", l.id()).addValue("branchId", h.branchId())
                    .addValue("invoiceId", h.id()).addValue("lineNo", l.lineNo()).addValue("itemId", l.itemId())
                    .addValue("itemName", l.itemName()).addValue("batchId", l.batchId(), Types.OTHER)
                    .addValue("batchNo", l.batchNo()).addValue("expiry", l.expiry() == null ? null : java.sql.Date.valueOf(l.expiry()))
                    .addValue("qty", l.qty()).addValue("freeQty", l.freeQty()).addValue("mrp", l.mrp())
                    .addValue("rate", l.rate()).addValue("discountPct", l.discountPct())
                    .addValue("cashDiscountPct", l.cashDiscountPct()).addValue("specialDiscountPct", l.specialDiscountPct())
                    .addValue("discount", l.discount()).addValue("gstRate", l.gstRate())
                    .addValue("taxable", l.taxable()).addValue("cgst", l.cgst()).addValue("sgst", l.sgst())
                    .addValue("igst", l.igst()).addValue("lineTotal", l.lineTotal())
                    .addValue("now", ts).addValue("by", userId, Types.OTHER);
            jdbc.update("""
                    insert into sales_line (
                        id, tenant_id, branch_id, invoice_id, line_no, item_id, item_name, batch_id,
                        batch_no, expiry_date, qty, free_qty, mrp, rate, discount_pct, cash_discount_pct,
                        special_discount_pct, discount, gst_rate, taxable, cgst, sgst, igst, line_total,
                        hsn_code, manufacturer_name, pack_label, schedule_code,
                        created_at, created_by, updated_at, updated_by
                    ) values (
                        :id, :tenantId, :branchId, :invoiceId, :lineNo, :itemId, :itemName, :batchId,
                        :batchNo, :expiry, :qty, :freeQty, :mrp, :rate, :discountPct, :cashDiscountPct,
                        :specialDiscountPct, :discount, :gstRate, :taxable, :cgst, :sgst, :igst, :lineTotal,
                        (select i.hsn_code from item i where i.tenant_id = :tenantId and i.id = :itemId),
                        (select m.name from item i join manufacturer m on m.id = i.manufacturer_id and m.tenant_id = i.tenant_id
                          where i.tenant_id = :tenantId and i.id = :itemId),
                        (select left(i.pack_label, 100) from item i where i.tenant_id = :tenantId and i.id = :itemId),
                        (select i.schedule from item i where i.tenant_id = :tenantId and i.id = :itemId),
                        :now, :by, :now, :by
                    )""", lp);
        }
    }

    public Optional<CreateHeader> draftHeader(UUID tenantId, UUID id) {
        return jdbc.query("""
                select i.id, i.branch_id, i.company_id, i.fy_id, i.doc_no, i.doc_date, i.sale_type, i.party_id,
                       i.customer_name, i.customer_gstin, i.payment_mode_label, i.gross_total, i.discount_total,
                       i.taxable_total, i.cgst_total, i.sgst_total, i.igst_total, i.cess_total, i.round_off,
                       i.grand_total, i.print_template, i.composition_scheme, i.bill_of_supply,
                       i.tcs_pct, i.tcs_amount, i.tds_pct, i.tds_amount, i.buyer_dl_no, i.seller_dl_no,
                       i.pharmacist_id, i.pharmacist_name, i.pharmacist_reg_no, i.pharmacist_council_state
                  from sales_invoice i
                 where i.tenant_id = :tenantId and i.id = :id and i.status = 'DRAFT'
                 limit 1""", tenant(tenantId).addValue("id", id),
                (rs, n) -> new CreateHeader(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class),
                        rs.getObject("company_id", UUID.class), rs.getObject("fy_id", UUID.class),
                        rs.getString("doc_no"), rs.getDate("doc_date").toLocalDate(), rs.getString("sale_type"),
                        rs.getObject("party_id", UUID.class), rs.getString("customer_name"),
                        rs.getString("customer_gstin"), rs.getString("payment_mode_label"),
                        rs.getBigDecimal("gross_total"), rs.getBigDecimal("discount_total"),
                        rs.getBigDecimal("taxable_total"), rs.getBigDecimal("cgst_total"),
                        rs.getBigDecimal("sgst_total"), rs.getBigDecimal("igst_total"),
                        rs.getBigDecimal("cess_total"), rs.getBigDecimal("round_off"),
                        rs.getBigDecimal("grand_total"), rs.getString("print_template"),
                        rs.getBoolean("composition_scheme"), rs.getBoolean("bill_of_supply"),
                        rs.getBigDecimal("tcs_pct"), rs.getBigDecimal("tcs_amount"),
                        rs.getBigDecimal("tds_pct"), rs.getBigDecimal("tds_amount"),
                        rs.getString("buyer_dl_no"), rs.getString("seller_dl_no"),
                        rs.getObject("pharmacist_id", UUID.class), rs.getString("pharmacist_name"),
                        rs.getString("pharmacist_reg_no"),
                        rs.getString("pharmacist_council_state"))).stream().findFirst();
    }

    public boolean post(UUID tenantId, UUID id, long version, Instant now, UUID userId) {
        Timestamp ts = Timestamp.from(now);
        return jdbc.update("""
                update sales_invoice
                   set status = 'POSTED', posted_at = :now, updated_at = :now, updated_by = :by,
                       version = version + 1
                 where tenant_id = :tenantId and id = :id and status = 'DRAFT' and version = :version""",
                tenant(tenantId).addValue("id", id).addValue("version", version).addValue("now", ts)
                        .addValue("by", userId, Types.OTHER)) == 1;
    }

    public boolean branchExists(UUID tenantId, UUID branchId) {
        return exists("select 1 from branch where tenant_id = :tenantId and id = :id", tenantId, branchId);
    }

    /** A customer or retailer of the tenant (a supplier or doctor is not someone an invoice is made out to). */
    public boolean customerExists(UUID tenantId, UUID partyId) {
        return exists("select 1 from party where tenant_id = :tenantId and id = :id "
                + "and party_type in ('CUSTOMER', 'RETAILER')", tenantId, partyId);
    }

    private boolean exists(String sql, UUID tenantId, UUID id) {
        return !jdbc.queryForList(sql + " limit 1", tenant(tenantId).addValue("id", id), Integer.class).isEmpty();
    }

    /** The LIKE pattern for a typed search: case-insensitive "contains", with the wildcards escaped. */
    public static String likePattern(String search) {
        return "%" + search.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }

    private static MapSqlParameterSource tenant(UUID tenantId) {
        return new MapSqlParameterSource("tenantId", tenantId);
    }

    private static String filter(Filter f, MapSqlParameterSource p) {
        List<String> c = new ArrayList<>();
        if (f.status() != null) {
            c.add("i.status = :status");
            p.addValue("status", f.status());
        }
        if (f.saleType() != null) {
            c.add("i.sale_type = :saleType");
            p.addValue("saleType", f.saleType());
        }
        if (f.partyId() != null) {
            c.add("i.party_id = :partyId");
            p.addValue("partyId", f.partyId());
        }
        if (f.branchId() != null) {
            c.add("i.branch_id = :branchId");
            p.addValue("branchId", f.branchId());
        }
        if (f.pattern() != null) {
            c.add("(lower(i.doc_no) like :pattern escape '\\' or lower(coalesce(i.customer_name, p.name)) "
                    + "like :pattern escape '\\' or lower(i.customer_gstin) like :pattern escape '\\' or i.walkin_mobile like :pattern)");
            p.addValue("pattern", f.pattern());
        }
        if (f.from() != null) {
            c.add("i.doc_date >= :from");
            p.addValue("from", f.from());
        }
        if (f.to() != null) {
            c.add("i.doc_date <= :to");
            p.addValue("to", f.to());
        }
        return c.isEmpty() ? "" : " and " + String.join(" and ", c);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }

    private static Header header(ResultSet rs, int n) throws SQLException {
        return new Header(rs.getObject("id", UUID.class), rs.getString("doc_no"), rs.getDate("doc_date").toLocalDate(),
                rs.getObject("branch_id", UUID.class), rs.getString("branch_name"),
                rs.getObject("company_id", UUID.class), rs.getString("company_name"), rs.getString("status"),
                rs.getString("sale_type"), rs.getObject("party_id", UUID.class), rs.getString("customer_name"),
                rs.getString("customer_gstin"), rs.getString("payment_mode_label"), rs.getBigDecimal("gross_total"),
                rs.getBigDecimal("discount_total"), rs.getBigDecimal("taxable_total"), rs.getBigDecimal("cgst_total"),
                rs.getBigDecimal("sgst_total"), rs.getBigDecimal("igst_total"), rs.getBigDecimal("cess_total"),
                rs.getBigDecimal("round_off"), rs.getBigDecimal("grand_total"), instant(rs, "posted_at"),
                instant(rs, "cancelled_at"), rs.getString("cancel_reason"), rs.getString("created_by_name"),
                rs.getLong("version"), rs.getString("print_template"), rs.getBoolean("composition_scheme"),
                rs.getBoolean("bill_of_supply"), rs.getBigDecimal("tcs_pct"), rs.getBigDecimal("tcs_amount"),
                rs.getBigDecimal("tds_pct"), rs.getBigDecimal("tds_amount"), rs.getString("buyer_dl_no"),
                rs.getString("seller_dl_no"), rs.getObject("pharmacist_id", UUID.class),
                rs.getString("pharmacist_name"), rs.getString("pharmacist_reg_no"),
                rs.getString("pharmacist_council_state"));
    }

    private static Line line(ResultSet rs, int n) throws SQLException {
        java.sql.Date expiry = rs.getDate("expiry_date");
        return new Line(rs.getObject("id", UUID.class), rs.getObject("batch_id", UUID.class), rs.getInt("line_no"), rs.getObject("item_id", UUID.class),
                rs.getString("item_name"), rs.getString("batch_no"), expiry == null ? null : expiry.toLocalDate(),
                rs.getBigDecimal("qty"), rs.getBigDecimal("free_qty"), rs.getBigDecimal("mrp"),
                rs.getBigDecimal("rate"), rs.getBigDecimal("discount_pct"), rs.getBigDecimal("discount"),
                rs.getBigDecimal("gst_rate"), rs.getBigDecimal("taxable"), rs.getBigDecimal("cgst"),
                rs.getBigDecimal("sgst"), rs.getBigDecimal("igst"), rs.getBigDecimal("line_total"), rs.getString("hsn_code"));
    }

    private static Row row(ResultSet rs, int n) throws SQLException {
        Timestamp posted = rs.getTimestamp("posted_at");
        return new Row(rs.getObject("id", UUID.class), rs.getString("doc_no"), rs.getDate("doc_date").toLocalDate(),
                rs.getObject("branch_id", UUID.class), rs.getString("branch_name"), rs.getString("customer_name"),
                rs.getString("customer_gstin"), rs.getObject("party_id", UUID.class), rs.getString("status"),
                rs.getString("sale_type"), rs.getLong("line_count"), rs.getBigDecimal("gross_total"), rs.getBigDecimal("discount_total"),
                rs.getBigDecimal("taxable_total"), rs.getBigDecimal("tax_total"), rs.getBigDecimal("round_off"),
                rs.getBigDecimal("grand_total"), posted == null ? null : posted.toInstant());
    }
}
