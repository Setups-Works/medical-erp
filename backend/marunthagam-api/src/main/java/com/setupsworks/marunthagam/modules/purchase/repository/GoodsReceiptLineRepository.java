package com.setupsworks.marunthagam.modules.purchase.repository;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.GoodsReceiptLine;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The lines of goods received notes. */
public interface GoodsReceiptLineRepository extends JpaRepository<GoodsReceiptLine, UUID> {

    interface Totals {

        UUID getReceiptId();

        long getLineCount();

        BigDecimal getReceived();

        BigDecimal getDamaged();
    }

    @Query("""
            select l from GoodsReceiptLine l join fetch l.item
             where l.tenantId = :tenantId and l.receiptId = :receiptId order by l.lineNo""")
    List<GoodsReceiptLine> findLines(@Param("tenantId") UUID tenantId, @Param("receiptId") UUID receiptId);

    @Query("""
            select l.receiptId as receiptId, count(l) as lineCount, sum(l.receivedQty) as received,
                   sum(l.damagedQty) as damaged
              from GoodsReceiptLine l where l.tenantId = :tenantId and l.receiptId in :ids group by l.receiptId""")
    List<Totals> totals(@Param("tenantId") UUID tenantId, @Param("ids") Collection<UUID> ids);

    /** Before the new lines of a changed note are saved; free its order shares first. */
    @Modifying(flushAutomatically = true)
    @Query("delete from GoodsReceiptLine l where l.tenantId = :tenantId and l.receiptId = :receiptId")
    void deleteLines(@Param("tenantId") UUID tenantId, @Param("receiptId") UUID receiptId);
}
