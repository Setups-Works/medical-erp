package com.setupsworks.marunthagam.modules.returns.repository;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnLine;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The lines of sales returns. Every query names the tenant; row-level security is the safety net behind it. */
public interface SalesReturnLineRepository
        extends JpaRepository<SalesReturnLine, UUID>, JpaSpecificationExecutor<SalesReturnLine> {

    interface LineCount {

        UUID getReturnId();

        long getLines();
    }

    /** What replacements took of a returned line; a line that is on none has no row. */
    interface Replaced {

        UUID getLineId();

        BigDecimal getQty();
    }

    /** The line with everything the inspection screen shows. */
    @EntityGraph(attributePaths = { "batch", "salesReturn", "salesReturn.place", "salesReturn.party", "salesReturn.bill" })
    Optional<SalesReturnLine> findByTenantIdAndId(UUID tenantId, UUID id);

    @Override
    @EntityGraph(attributePaths = { "batch", "salesReturn", "salesReturn.place", "salesReturn.party", "salesReturn.bill" })
    Page<SalesReturnLine> findAll(Specification<SalesReturnLine> spec, Pageable pageable);

    /** Locks the line, not the return: two people saving the same line queue up, and the version tells the second one. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from SalesReturnLine l where l.tenantId = :tenantId and l.id = :id")
    Optional<SalesReturnLine> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    List<SalesReturnLine> findByTenantIdAndSalesReturnIdOrderByLineNo(UUID tenantId, UUID returnId);

    /**
     * Holds every line of a return, so none is inspected or put on a replacement while the return is changed or posted.
     * Ask for the lines this way first: a line that is already read is not read again.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from SalesReturnLine l where l.tenantId = :tenantId and l.salesReturn.id = :returnId order by l.id")
    List<SalesReturnLine> findAllForUpdate(@Param("tenantId") UUID tenantId, @Param("returnId") UUID returnId);

    /**
     * Line numbers are unique within a return: its lines step aside before the numbers are given out again. Past the
     * entities on purpose: changing a line raises its version once, and an inspection is made under that version.
     */
    @Modifying
    @Query("update SalesReturnLine l set l.lineNo = l.lineNo + 1000000 where l.tenantId = :tenantId and l.salesReturn.id = :returnId")
    void stepAside(@Param("tenantId") UUID tenantId, @Param("returnId") UUID returnId);

    @Query("""
            select l.salesReturn.id as returnId, count(l) as lines from SalesReturnLine l
             where l.tenantId = :tenantId and l.salesReturn.id in :returnIds group by l.salesReturn.id""")
    List<LineCount> countLines(@Param("tenantId") UUID tenantId, @Param("returnIds") Collection<UUID> returnIds);

    @Query(nativeQuery = true, value = """
            select x.return_line_id as "lineId",
                   coalesce(sum(x.qty_due) filter (where r.status <> 'CANCELLED'), 0) as qty
              from replacement_line x
              join replacement r on r.id = x.replacement_id and r.tenant_id = x.tenant_id
              join sales_return_line l on l.id = x.return_line_id and l.tenant_id = x.tenant_id
             where x.tenant_id = :tenantId and l.return_id = :returnId
             group by x.return_line_id""")
    List<Replaced> replaced(@Param("tenantId") UUID tenantId, @Param("returnId") UUID returnId);
}
