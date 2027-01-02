package com.setupsworks.marunthagam.modules.purchase.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.IndentLine;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The lines of indents, and the open ones head office works from. */
public interface IndentLineRepository extends JpaRepository<IndentLine, UUID> {

    interface LineCounts {

        UUID getIndentId();

        long getTotal();

        long getHandled();

        /** Ordered or sent, not declined. */
        long getServed();
    }

    /** A line nobody has handled yet, with the indent it belongs to. */
    interface OpenLine {

        UUID getLineId();

        UUID getIndentId();

        String getIndentNo();

        UUID getBranchId();

        String getBranchName();

        LocalDate getNeededBy();

        UUID getItemId();

        String getItemName();

        String getItemCode();

        BigDecimal getQty();
    }

    interface ItemQty {

        UUID getItemId();

        BigDecimal getQty();
    }

    String OPEN = """
            select l.id as "lineId", x.id as "indentId", x.doc_no as "indentNo", x.branch_id as "branchId",
                   b.name as "branchName", x.needed_by as "neededBy", l.item_id as "itemId", i.name as "itemName",
                   i.code as "itemCode", l.qty as "qty"
              from indent_line l
              join indent x on x.id = l.indent_id and x.tenant_id = l.tenant_id
              join branch b on b.id = x.branch_id and b.tenant_id = x.tenant_id
              join item i on i.id = l.item_id and i.tenant_id = l.tenant_id
             where l.tenant_id = :tenantId and l.fulfilment is null and x.status in ('SUBMITTED', 'PARTIAL')
            """;
    String OLDEST_NEED_FIRST = " order by x.needed_by nulls last, x.doc_date, x.doc_no, l.line_no";

    @EntityGraph(attributePaths = "item")
    List<IndentLine> findByTenantIdAndIndentIdOrderByLineNo(UUID tenantId, UUID indentId);

    @Query("""
            select l.indentId as indentId, count(l) as total, count(l.fulfilment) as handled,
                   sum(case when l.qtyFulfilled is not null then 1 else 0 end) as served
              from IndentLine l where l.tenantId = :tenantId and l.indentId in :ids group by l.indentId""")
    List<LineCounts> countLines(@Param("tenantId") UUID tenantId, @Param("ids") Collection<UUID> ids);

    /** Before the new lines of a changed draft are saved. */
    @Modifying(flushAutomatically = true)
    @Query("delete from IndentLine l where l.tenantId = :tenantId and l.indentId = :indentId")
    void deleteLines(@Param("tenantId") UUID tenantId, @Param("indentId") UUID indentId);

    /** Every open line of every indent waiting for head office. */
    @Query(nativeQuery = true, value = OPEN + OLDEST_NEED_FIRST)
    List<OpenLine> findOpen(@Param("tenantId") UUID tenantId);

    /** Those of these lines that are still open, locked until the transaction ends. */
    @Query(nativeQuery = true, value = OPEN + " and l.id in (:ids)" + OLDEST_NEED_FIRST + " for update of l")
    List<OpenLine> lockOpen(@Param("tenantId") UUID tenantId, @Param("ids") Collection<UUID> ids);

    List<IndentLine> findByTenantIdAndIdIn(UUID tenantId, Collection<UUID> ids);

    /** Units of each medicine already asked for on this branch's indents and not yet handled. */
    @Query("""
            select l.item.id as itemId, sum(l.qty) as qty from IndentLine l join Indent x on x.id = l.indentId
             where l.tenantId = :tenantId and x.tenantId = :tenantId and x.branch.id = :branchId
               and l.fulfilment is null and x.status in (DRAFT, SUBMITTED, PARTIAL)
             group by l.item.id""")
    List<ItemQty> sumAsked(@Param("tenantId") UUID tenantId, @Param("branchId") UUID branchId);
}
