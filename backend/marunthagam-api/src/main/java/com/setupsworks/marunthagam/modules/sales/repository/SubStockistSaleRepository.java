package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.SubStockistSale;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SubStockistSaleRepository extends JpaRepository<SubStockistSale, UUID> {

    @Query("""
            select s from SubStockistSale s where s.tenantId = :tenantId and s.subStockistId = :ownerId
             order by s.docDate desc, s.id desc""")
    Page<SubStockistSale> findLatest(@Param("tenantId") UUID tenantId, @Param("ownerId") UUID ownerId, Pageable at);

    Optional<SubStockistSale> findByTenantIdAndSubStockistIdAndId(UUID tenantId, UUID subStockistId, UUID id);

    /** The sale an Idempotency-Key already made. */
    Optional<SubStockistSale> findByTenantIdAndIdempotencyKey(UUID tenantId, UUID key);

    @Query("""
            select min(s.docDate) from SubStockistSale s
             where s.tenantId = :tenantId and s.subStockistId = :ownerId and s.status = POSTED""")
    Optional<LocalDate> firstDay(@Param("tenantId") UUID tenantId, @Param("ownerId") UUID ownerId);

    @Query("""
            select coalesce(sum(s.total), 0) from SubStockistSale s where s.tenantId = :tenantId and s.subStockistId = :ownerId
               and s.status = POSTED and s.docDate between :from and :to""")
    BigDecimal total(@Param("tenantId") UUID tenantId, @Param("ownerId") UUID ownerId, @Param("from") LocalDate from,
            @Param("to") LocalDate to);
}
