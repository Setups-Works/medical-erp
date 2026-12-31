package com.setupsworks.marunthagam.modules.taxation.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.taxation.domain.TransferInvoice;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Tax invoices of stock transfers (INV-08). Reads the transfer (inventory), its branches and companies (tenancy) and the
 * medicine's HSN (catalog), which other modules own, without changing them. Every query names the tenant.
 */
public interface TransferInvoiceRepository extends JpaRepository<TransferInvoice, UUID> {

    interface Transfer {
        UUID getId();

        String getDocNo();

        String getStatus();

        UUID getFromBranchId();

        UUID getToBranchId();
    }

    /** A line of the transfer; {@code hsn} is the medicine's own today. */
    interface Sent {
        int getLineNo();

        UUID getItemId();

        String getItemName();

        String getHsn();

        String getBatchNo();

        LocalDate getExpiry();

        BigDecimal getQty();

        BigDecimal getPurchaseRate();
    }

    interface Place {
        UUID getBranchId();

        UUID getCompanyId();

        String getLegalName();

        String getGstin();

        String getAddress();
    }

    @Query(nativeQuery = true, value = """
            select id, doc_no as "docNo", status, from_branch_id as "fromBranchId", to_branch_id as "toBranchId"
              from stock_transfer where tenant_id = :tenantId and id = :id""")
    Optional<Transfer> findTransfer(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** Locked, so receiving, cancelling and invoicing a transfer happen one after the other. */
    @Query(nativeQuery = true, value = """
            select id, doc_no as "docNo", status, from_branch_id as "fromBranchId", to_branch_id as "toBranchId"
              from stock_transfer where tenant_id = :tenantId and id = :id for update""")
    Optional<Transfer> findTransferForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Query(nativeQuery = true, value = """
            select l.line_no as "lineNo", l.item_id as "itemId", i.name as "itemName", i.hsn_code as hsn,
                   l.batch_no as "batchNo", l.expiry_date as expiry, l.qty, l.purchase_rate as "purchaseRate"
              from stock_transfer_line l join item i on i.id = l.item_id and i.tenant_id = l.tenant_id
             where l.tenant_id = :tenantId and l.transfer_id = :transferId order by l.line_no""")
    List<Sent> findSent(@Param("tenantId") UUID tenantId, @Param("transferId") UUID transferId);

    @Query(nativeQuery = true, value = """
            select b.id as "branchId", c.id as "companyId", c.legal_name as "legalName", c.gstin,
                   concat_ws(', ', nullif(b.address_line1, ''), nullif(b.address_line2, ''), nullif(b.city, ''),
                             nullif(b.pin, '')) as address
              from branch b join company c on c.id = b.company_id and c.tenant_id = b.tenant_id
             where b.tenant_id = :tenantId and b.id = :branchId""")
    Place findPlace(@Param("tenantId") UUID tenantId, @Param("branchId") UUID branchId);

    /** The posted one first, then the last cancelled. */
    @Query("""
            select v from TransferInvoice v where v.tenantId = :tenantId and v.transferId = :transferId
             order by case when v.status = 'POSTED' then 0 else 1 end, v.createdAt desc""")
    List<TransferInvoice> findOfTransfer(@Param("tenantId") UUID tenantId, @Param("transferId") UUID transferId,
            Limit limit);
}
