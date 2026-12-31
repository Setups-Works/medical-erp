package com.setupsworks.marunthagam.modules.accounting.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.domain.CommissionVoucher;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CommissionVoucherRepository extends JpaRepository<CommissionVoucher, UUID> {

    /** A voucher of the payee: the same name (any case), salesman or agent. */
    String OF_PAYEE = """
             where c.tenantId = :tenantId and c.status = 'POSTED' and c.payeeType = :type
               and (lower(c.payeeName) = lower(:name) or c.salesmanId = :payeeId or c.agentId = :payeeId)
            """;

    List<CommissionVoucher> findByTenantIdOrderByNumberDesc(UUID tenantId, Limit limit);

    Optional<CommissionVoucher> findByTenantIdAndId(UUID tenantId, UUID id);

    @Query("select max(c.number) from CommissionVoucher c where c.tenantId = :tenantId")
    Optional<Integer> findLastNumber(@Param("tenantId") UUID tenantId);

    /** {@code payeeId}: the salesman or agent, null for a name only. */
    @Query("select count(c) > 0 from CommissionVoucher c" + OF_PAYEE
            + " and c.side = :side and c.from <= :to and c.to >= :from")
    boolean overlaps(@Param("tenantId") UUID tenantId, @Param("type") String type, @Param("name") String name,
            @Param("payeeId") UUID payeeId, @Param("side") String side, @Param("from") LocalDate from,
            @Param("to") LocalDate to);

    /** What the payee was given since a day; null when nothing. */
    @Query("select sum(c.commission) from CommissionVoucher c" + OF_PAYEE + " and c.date >= :from")
    BigDecimal sumSince(@Param("tenantId") UUID tenantId, @Param("type") String type, @Param("name") String name,
            @Param("payeeId") UUID payeeId, @Param("from") LocalDate from);
}
