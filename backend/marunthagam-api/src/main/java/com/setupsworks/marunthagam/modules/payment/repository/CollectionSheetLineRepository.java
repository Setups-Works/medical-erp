package com.setupsworks.marunthagam.modules.payment.repository;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.payment.domain.CollectionSheetLine;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CollectionSheetLineRepository extends JpaRepository<CollectionSheetLine, UUID> {

    interface SheetBills {

        UUID getSheetId();

        long getBills();

        BigDecimal getAssigned();
    }

    interface Tagged {

        UUID getInvoiceId();

        String getDocNo();
    }

    List<CollectionSheetLine> findByTenantIdAndSheetIdOrderByLineNo(UUID tenantId, UUID sheetId);

    @Query("""
            select l.sheetId as sheetId, count(l) as bills, sum(l.assigned) as assigned from CollectionSheetLine l
             where l.tenantId = :tenantId and l.sheetId in :sheetIds group by l.sheetId""")
    List<SheetBills> sumBySheet(@Param("tenantId") UUID tenantId, @Param("sheetIds") Collection<UUID> sheetIds);

    /** Those of the bills that are on an open sheet, with that sheet's number. */
    @Query("""
            select l.invoiceId as invoiceId, s.docNo as docNo
              from CollectionSheetLine l join CollectionSheet s on s.id = l.sheetId and s.tenantId = l.tenantId
             where l.tenantId = :tenantId and l.active = true and l.invoiceId in :invoiceIds""")
    List<Tagged> findOnOpenSheets(@Param("tenantId") UUID tenantId, @Param("invoiceIds") Collection<UUID> invoiceIds);

    /** The sheet is over: its bills are free for another one. */
    @Modifying
    @Query("update CollectionSheetLine l set l.active = false where l.tenantId = :tenantId and l.sheetId = :sheetId")
    void release(@Param("tenantId") UUID tenantId, @Param("sheetId") UUID sheetId);
}
