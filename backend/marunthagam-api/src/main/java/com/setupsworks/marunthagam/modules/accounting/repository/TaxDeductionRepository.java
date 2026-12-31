package com.setupsworks.marunthagam.modules.accounting.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.domain.TaxDeduction;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TaxDeductionRepository extends JpaRepository<TaxDeduction, UUID> {

    /** A deduction with the names of its section and ledger. */
    interface Row {

        UUID getId();

        String getKind();

        String getCode();

        String getLedgerName();

        LocalDate getDate();

        BigDecimal getAmount();

        BigDecimal getTax();
    }

    /** Latest first. */
    @Query("""
            select d.id as id, s.kind as kind, s.code as code, l.name as ledgerName, d.deductedOn as date,
                   d.amount as amount, d.tax as tax
              from TaxDeduction d join TaxSection s on s.id = d.sectionId and s.tenantId = d.tenantId
              join LedgerAccount l on l.id = d.ledgerId and l.tenantId = d.tenantId
             where d.tenantId = :tenantId order by d.deductedOn desc, d.createdAt desc""")
    List<Row> findLatest(@Param("tenantId") UUID tenantId, Limit limit);

    boolean existsByTenantIdAndId(UUID tenantId, UUID id);

    /** What a ledger had under a section in a period, whatever the rate was; null when nothing. */
    @Query("""
            select sum(d.amount) from TaxDeduction d join TaxSection s on s.id = d.sectionId and s.tenantId = d.tenantId
             where d.tenantId = :tenantId and d.ledgerId = :ledgerId and s.kind = :kind and s.code = :code
               and d.deductedOn >= :from and d.deductedOn < :before""")
    BigDecimal sumAmounts(@Param("tenantId") UUID tenantId, @Param("ledgerId") UUID ledgerId,
            @Param("kind") String kind, @Param("code") String code, @Param("from") LocalDate from,
            @Param("before") LocalDate before);
}
