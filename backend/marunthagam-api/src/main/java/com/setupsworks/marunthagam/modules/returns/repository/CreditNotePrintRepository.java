package com.setupsworks.marunthagam.modules.returns.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.domain.CreditNotePrint;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The printed copies of credit notes, and what the paper shows of the company, branch and customer tables. */
public interface CreditNotePrintRepository extends JpaRepository<CreditNotePrint, UUID> {

    interface Paper {
        String getCompanyName();

        String getTradeName();

        String getGstin();

        String getCompanyAddress();

        String getCompanyPhone();

        String getBranchAddress();

        String getBranchPhone();

        String getCustomerAddress();
    }

    /** The buyer's address as the invoice kept it; the customer's own address when the note names no invoice. */
    @Query(nativeQuery = true, value = """
            select c.legal_name as "companyName", c.trade_name as "tradeName", c.gstin as gstin, c.phone as "companyPhone",
                   concat_ws(', ', c.address_line1, c.address_line2, c.city, c.pin) as "companyAddress",
                   concat_ws(', ', b.address_line1, b.address_line2, b.city, b.pin) as "branchAddress",
                   b.phone as "branchPhone",
                   coalesce(si.buyer_address, si.walkin_address,
                            (select concat_ws(', ', a.line1, a.line2, a.city, a.pincode) from party_address a
                              where a.party_id = n.party_id and a.tenant_id = n.tenant_id
                              order by a.created_at, a.id limit 1)) as "customerAddress"
              from sales_credit_note n
              join branch b on b.id = n.branch_id and b.tenant_id = n.tenant_id
              join company c on c.id = b.company_id and c.tenant_id = b.tenant_id
              left join sales_invoice si on si.id = n.sales_invoice_id and si.tenant_id = n.tenant_id
             where n.tenant_id = :tenantId and n.id = :noteId""")
    Optional<Paper> paper(@Param("tenantId") UUID tenantId, @Param("noteId") UUID noteId);

    @Query("select coalesce(max(p.copyNo), 0) from CreditNotePrint p where p.tenantId = :tenantId and p.creditNoteId = :noteId")
    int lastCopyNo(@Param("tenantId") UUID tenantId, @Param("noteId") UUID noteId);

    Optional<CreditNotePrint> findByTenantIdAndPrintedByAndIdempotencyKey(UUID tenantId, UUID userId, UUID key);

    /** Newest first. */
    List<CreditNotePrint> findByTenantIdAndCreditNoteIdOrderByCopyNoDesc(UUID tenantId, UUID noteId, Limit limit);
}
