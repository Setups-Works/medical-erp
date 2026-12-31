package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.SchemeClaim;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SchemeClaimRepository extends JpaRepository<SchemeClaim, UUID> {

    interface Given {

        UUID getManufacturerId();

        String getManufacturerName();

        BigDecimal getFreeQty();

        BigDecimal getValue();
    }

    /** Free goods on posted bills, at what they cost. */
    @Query(nativeQuery = true, value = """
            select m.id as "manufacturerId", m.name as "manufacturerName", sum(l.free_qty) as "freeQty",
                   sum(l.free_qty * coalesce(b.purchase_rate, b.landed_cost, 0)) as value
              from sales_line l
              join sales_invoice s on s.id = l.invoice_id and s.tenant_id = l.tenant_id
              join item i on i.id = l.item_id and i.tenant_id = l.tenant_id
              join manufacturer m on m.id = i.manufacturer_id and m.tenant_id = i.tenant_id
              left join batch b on b.id = l.batch_id and b.tenant_id = l.tenant_id
             where l.tenant_id = :tenantId and s.status = 'POSTED' and s.doc_date between :from and :to and l.free_qty > 0
             group by m.id, m.name order by lower(m.name)""")
    List<Given> findGiven(@Param("tenantId") UUID tenantId, @Param("from") LocalDate from, @Param("to") LocalDate to);

    @EntityGraph(attributePaths = "manufacturer")
    @Query("select c from SchemeClaim c where c.tenantId = :tenantId order by c.to desc, c.createdAt desc")
    List<SchemeClaim> findLatest(@Param("tenantId") UUID tenantId, Pageable at);

    /** Holds the manufacturer, so that two claims for it cannot be checked at the same time. Empty when there is none. */
    @Query(nativeQuery = true, value = "select id from manufacturer where tenant_id = :tenantId and id = :id for update")
    Optional<UUID> lockManufacturer(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    boolean existsByTenantIdAndId(UUID tenantId, UUID id);

    @Query("""
            select count(c) > 0 from SchemeClaim c where c.tenantId = :tenantId and c.manufacturer.id = :manufacturerId
               and c.from <= :to and c.to >= :from""")
    boolean overlaps(@Param("tenantId") UUID tenantId, @Param("manufacturerId") UUID manufacturerId,
            @Param("from") LocalDate from, @Param("to") LocalDate to);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from SchemeClaim c where c.tenantId = :tenantId and c.id = :id")
    Optional<SchemeClaim> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);
}
