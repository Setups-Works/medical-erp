package com.setupsworks.marunthagam.modules.payment.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.payment.domain.BankAccount;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The business's own bank accounts. Every query names the tenant, on top of row-level security. */
public interface BankAccountRepository extends JpaRepository<BankAccount, UUID> {

    /** One transaction at a time per key may add an account, so the duplicate check cannot race. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lockForAdd(@Param("key") String key);

    Optional<BankAccount> findByTenantIdAndId(UUID tenantId, UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from BankAccount b where b.tenantId = :tenantId and b.id = :id")
    Optional<BankAccount> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** Those that could be the same account; only opening the numbers tells. */
    @Query("""
            select b from BankAccount b
             where b.tenantId = :tenantId and b.details.ifsc = :ifsc and b.details.last4 = :last4""")
    List<BankAccount> findAlike(@Param("tenantId") UUID tenantId, @Param("ifsc") String ifsc,
            @Param("last4") String last4);

    /** Active accounts first, then by holder name; ties by id so pages never overlap. */
    @Query("""
            select b from BankAccount b where b.tenantId = :tenantId
             order by b.active desc, lower(b.details.holderName), b.id""")
    Page<BankAccount> findPage(@Param("tenantId") UUID tenantId, Pageable page);
}
