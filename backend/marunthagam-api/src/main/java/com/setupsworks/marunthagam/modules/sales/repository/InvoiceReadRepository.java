package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.SalesInvoice;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Invoices as the list, the details page, the paper and the government portals show them. */
public interface InvoiceReadRepository extends Repository<SalesInvoice, UUID> {

    interface InvoiceRow {

        UUID getId();

        String getDocNo();

        LocalDate getDocDate();

        UUID getBranchId();

        String getBranchName();

        String getCustomerName();

        String getCustomerGstin();

        UUID getPartyId();

        String getStatus();

        String getSaleType();

        long getLineCount();

        BigDecimal getGross();

        BigDecimal getDiscount();

        BigDecimal getTaxable();

        BigDecimal getTax();

        BigDecimal getRoundOff();

        BigDecimal getNet();

        Instant getPostedAt();

        String getPaymentMode();

        boolean getOnCredit();

        LocalDate getDueDate();

        boolean getInterState();
    }

    /** Over the whole filtered set. {@code netTotal} leaves cancelled invoices out. */
    interface ListTotals {

        long getInvoiceCount();

        BigDecimal getNetTotal();

        long getCancelledCount();
    }

    /** The names an invoice points to. {@code placeOfSupply}: the state's name. */
    interface Names {

        String getBranchName();

        String getCompanyName();

        String getCustomerName();

        String getCreatedByName();

        String getGender();

        String getPlaceOfSupply();
    }

    /** What the government portals need: the e-invoice so far, and who sells and buys. */
    interface InvoiceFacts {

        String getStatus();

        String getSaleType();

        UUID getBranchId();

        LocalDate getDocDate();

        String getDocNo();

        String getIrn();

        String getAckNo();

        Instant getAckAt();

        String getSignedQr();

        String getProvider();

        BigDecimal getChargesTotal();

        BigDecimal getChargesGst();

        BigDecimal getGrandTotal();

        String getSellerGstin();

        String getSellerName();

        String getSellerAddress();

        String getSellerCity();

        String getSellerPin();

        String getSellerState();

        String getBuyerGstin();

        String getBuyerName();

        String getBuyerAddress();

        String getBuyerCity();

        String getBuyerPin();

        String getBuyerState();

        String getFinancialYear();

        boolean getBillOfSupply();

        Instant getCancelledAt();

        String getCancelCode();

        String getCancelRemark();

        boolean getLiveEwayBill();
    }

    interface CreditNote {

        String getDocNo();

        LocalDate getNoteDate();

        String getReasonCode();

        BigDecimal getTaxable();

        BigDecimal getTax();

        BigDecimal getTotal();
    }

    /** {@code billStatement}: what the law makes a composition dealer print on a bill of supply; else null. */
    interface Letterhead {

        String getCompanyName();

        String getTradeName();

        String getGstin();

        String getCompanyAddress();

        String getCompanyPhone();

        String getCompanyEmail();

        String getBranchAddress();

        String getBranchPhone();

        String getBillStatement();
    }

    /** What anyone may see who scans a printed bill's QR. */
    interface Verified {

        String getDocNo();

        LocalDate getDocDate();

        String getStatus();

        BigDecimal getNet();

        String getBranchName();

        String getCompanyName();
    }

    /** Left on the customer's account, by the same names the ledger knows; a mode of the business's own counts as money received. */
    String ON_CREDIT = """
            (i.party_id is not null and (coalesce(btrim(i.payment_mode_label), '') = '' or upper(btrim(i.payment_mode_label)) = 'CREDIT'))""";

    /** A draft only when DRAFT is asked for. {@code status} and {@code saleType}: "" = every one; {@code pattern}: "%" finds all. */
    String CHOSEN = """
            \sfrom sales_invoice i
              join branch b on b.id = i.branch_id and b.tenant_id = i.tenant_id
              left join party p on p.id = i.party_id and p.tenant_id = i.tenant_id
             where i.tenant_id = :tenantId and (i.status = :status or (:status = '' and i.status <> 'DRAFT'))
               and (:saleType = '' or i.sale_type = :saleType) and (:anyCustomer or i.party_id = :partyId)
               and (:anyBranch or i.branch_id = :branchId) and i.doc_date between :from and :to
               and (not :creditOnly or """ + ON_CREDIT + """
            ) and (:pattern = '%' or lower(i.doc_no) like :pattern escape '!'
                    or lower(coalesce(i.customer_name, p.name)) like :pattern escape '!'
                    or lower(i.customer_gstin) like :pattern escape '!' or i.walkin_mobile like :pattern escape '!')\s""";

    @Query(nativeQuery = true, value = """
            select count(*) as "invoiceCount", coalesce(sum(i.grand_total) filter (where i.status <> 'CANCELLED'), 0) as "netTotal",
                   count(*) filter (where i.status = 'CANCELLED') as "cancelledCount\"""" + CHOSEN)
    ListTotals sum(@Param("tenantId") UUID tenantId, @Param("status") String status, @Param("saleType") String saleType,
            @Param("anyCustomer") boolean anyCustomer, @Param("partyId") UUID partyId, @Param("anyBranch") boolean anyBranch,
            @Param("branchId") UUID branchId, @Param("pattern") String pattern, @Param("from") LocalDate from, @Param("to") LocalDate to,
            @Param("creditOnly") boolean creditOnly);

    /** Newest first by invoice date, ties by id (UUIDv7, time-ordered) so pages never overlap. */
    @Query(nativeQuery = true, value = """
            select i.id, i.doc_no as "docNo", i.doc_date as "docDate", i.branch_id as "branchId", b.name as "branchName",
                   coalesce(i.customer_name, p.name) as "customerName", i.customer_gstin as "customerGstin", i.party_id as "partyId",
                   i.status, i.sale_type as "saleType",
                   (select count(*) from sales_line l where l.tenant_id = i.tenant_id and l.invoice_id = i.id) as "lineCount",
                   i.gross_total as gross, i.discount_total as discount, i.taxable_total as taxable,
                   i.cgst_total + i.sgst_total + i.igst_total + i.cess_total as tax, i.round_off as "roundOff", i.grand_total as net,
                   i.posted_at as "postedAt", i.payment_mode_label as "paymentMode", i.due_date as "dueDate", i.igst_total > 0 as "interState",
                   """ + ON_CREDIT + " as \"onCredit\"" + CHOSEN + "order by i.doc_date desc, i.id desc offset :offset limit :limit")
    List<InvoiceRow> findPage(@Param("tenantId") UUID tenantId, @Param("status") String status, @Param("saleType") String saleType,
            @Param("anyCustomer") boolean anyCustomer, @Param("partyId") UUID partyId, @Param("anyBranch") boolean anyBranch,
            @Param("branchId") UUID branchId, @Param("pattern") String pattern, @Param("from") LocalDate from, @Param("to") LocalDate to,
            @Param("creditOnly") boolean creditOnly, @Param("offset") long offset, @Param("limit") int limit);

    @Query(nativeQuery = true, value = """
            select b.name as "branchName", c.legal_name as "companyName", coalesce(i.customer_name, p.name) as "customerName",
                   (select u.full_name from app_user u where u.id = i.created_by and u.tenant_id = i.tenant_id) as "createdByName",
                   (select o.label from lookup_option o where o.list_code = 'gender' and o.code = i.walkin_gender) as gender,
                   (select s.name from state s where s.code = i.place_of_supply) as "placeOfSupply"
              from sales_invoice i
              join branch b on b.id = i.branch_id and b.tenant_id = i.tenant_id
              left join company c on c.id = i.company_id and c.tenant_id = i.tenant_id
              left join party p on p.id = i.party_id and p.tenant_id = i.tenant_id
             where i.tenant_id = :tenantId and i.id = :id""")
    Names findNames(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query(nativeQuery = true, value = """
            select i.status, i.sale_type as "saleType", i.branch_id as "branchId", i.doc_date as "docDate", i.doc_no as "docNo",
                   i.einvoice_irn as irn, i.einvoice_ack_no as "ackNo", i.einvoice_ack_at as "ackAt", i.einvoice_signed_qr as "signedQr",
                   i.einvoice_provider as provider, i.einvoice_cancelled_at as "cancelledAt", i.einvoice_cancel_code as "cancelCode",
                   i.einvoice_cancel_remark as "cancelRemark",
                   exists (select 1 from eway_bill e
                            where e.tenant_id = i.tenant_id and e.invoice_id = i.id and e.status = 'GENERATED') as "liveEwayBill",
                   i.charges_total as "chargesTotal", i.charges_gst_total as "chargesGst", i.grand_total as "grandTotal",
                   i.bill_of_supply as "billOfSupply", c.gstin as "sellerGstin", c.legal_name as "sellerName",
                   c.address_line1 as "sellerAddress", c.city as "sellerCity", c.pin as "sellerPin",
                   cast(c.state_code as varchar) as "sellerState", coalesce(i.customer_gstin, p.gstin) as "buyerGstin",
                   coalesce(i.customer_name, p.name) as "buyerName", a.line1 as "buyerAddress", a.city as "buyerCity",
                   a.pincode as "buyerPin", cast(coalesce(a.state_code, p.state_code) as varchar) as "buyerState",
                   (select to_char(f.start_date, 'YY') || '-' || to_char(f.end_date, 'YY') from financial_year f
                     where f.id = i.fy_id and f.tenant_id = i.tenant_id) as "financialYear"
              from sales_invoice i
              join company c on c.id = i.company_id and c.tenant_id = i.tenant_id
              left join party p on p.id = i.party_id and p.tenant_id = i.tenant_id
              left join lateral (select x.line1, x.city, x.pincode, x.state_code from party_address x
                                  where x.party_id = i.party_id and x.tenant_id = i.tenant_id order by x.created_at limit 1) a on true
             where i.tenant_id = :tenantId and i.id = :id""")
    Optional<InvoiceFacts> findFacts(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** The HSN each line's medicine has now, in line order; "" without one. */
    @Query(nativeQuery = true, value = """
            select coalesce(it.hsn_code, '') from sales_line l join item it on it.id = l.item_id and it.tenant_id = l.tenant_id
             where l.tenant_id = :tenantId and l.invoice_id = :id order by l.line_no""")
    List<String> findItemHsn(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** The posted credit notes made against the invoice, with the reason of the return they came from. */
    @Query(nativeQuery = true, value = """
            select n.credit_note_no as "docNo", n.note_date as "noteDate", r.reason_code as "reasonCode", n.taxable_total as taxable,
                   n.cgst_total + n.sgst_total + n.igst_total + n.cess_total as tax, n.grand_total as total
              from sales_credit_note n left join sales_return r on r.id = n.sales_return_id and r.tenant_id = n.tenant_id
             where n.tenant_id = :tenantId and n.sales_invoice_id = :id and n.status = 'POSTED' order by n.note_date, n.credit_note_no""")
    List<CreditNote> findCreditNotes(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query(nativeQuery = true, value = """
            select c.legal_name as "companyName", c.trade_name as "tradeName", c.gstin, c.phone as "companyPhone",
                   c.email as "companyEmail", concat_ws(', ', c.address_line1, c.address_line2, c.city, c.pin) as "companyAddress",
                   concat_ws(', ', b.address_line1, b.address_line2, b.city, b.pin) as "branchAddress", b.phone as "branchPhone",
                   (select r.bill_statement from registration_type_rule r
                     where i.composition_scheme and r.code = 'COMPOSITION') as "billStatement"
              from sales_invoice i
              join branch b on b.id = i.branch_id and b.tenant_id = i.tenant_id
              join company c on c.id = i.company_id and c.tenant_id = i.tenant_id
             where i.tenant_id = :tenantId and i.id = :id""")
    Optional<Letterhead> findLetterhead(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /**
     * By the QR's token alone, across businesses (run as the system). Drafts and unprinted invoices have no token; a practice bill is never
     * confirmed as real.
     */
    @Query(nativeQuery = true, value = """
            select i.doc_no as "docNo", i.doc_date as "docDate", i.status, i.grand_total as net, b.name as "branchName",
                   c.legal_name as "companyName"
              from sales_invoice i
              join branch b on b.id = i.branch_id and b.tenant_id = i.tenant_id
              join company c on c.id = i.company_id and c.tenant_id = i.tenant_id
             where i.verify_token = :token and i.status <> 'DRAFT'
               and not exists (select 1 from tenant_sandbox x where x.tenant_id = i.tenant_id)""")
    Optional<Verified> findVerified(@Param("token") String token);
}
