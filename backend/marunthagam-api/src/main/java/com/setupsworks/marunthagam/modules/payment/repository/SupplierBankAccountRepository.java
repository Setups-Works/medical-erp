package com.setupsworks.marunthagam.modules.payment.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.payment.domain.SupplierBankAccount;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Suppliers' bank accounts. Every query names the tenant, on top of row-level security. */
public interface SupplierBankAccountRepository extends JpaRepository<SupplierBankAccount, UUID> {

    /** Saves for one supplier take turns, so two people can't both add or replace the account unseen. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lock(@Param("key") String key);

    /** The account payments use. */
    @Query("""
            select a from SupplierBankAccount a
             where a.tenantId = :tenantId and a.supplierId = :supplierId and a.primary""")
    Optional<SupplierBankAccount> findPrimary(@Param("tenantId") UUID tenantId, @Param("supplierId") UUID supplierId);

    /** The extra accounts, oldest first. */
    @Query("""
            select a from SupplierBankAccount a
             where a.tenantId = :tenantId and a.supplierId = :supplierId and not a.primary
             order by a.createdAt, a.id""")
    List<SupplierBankAccount> findExtras(@Param("tenantId") UUID tenantId, @Param("supplierId") UUID supplierId);

    Optional<SupplierBankAccount> findByTenantIdAndSupplierIdAndId(UUID tenantId, UUID supplierId, UUID id);

    long countByTenantIdAndSupplierId(UUID tenantId, UUID supplierId);
}
