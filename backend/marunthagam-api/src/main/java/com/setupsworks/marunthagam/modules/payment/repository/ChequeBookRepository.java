package com.setupsworks.marunthagam.modules.payment.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.payment.domain.ChequeBook;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ChequeBookRepository extends JpaRepository<ChequeBook, UUID> {

    @EntityGraph(attributePaths = {"bankAccount", "format"})
    List<ChequeBook> findByTenantIdOrderByCreatedAtDescFromNoAsc(UUID tenantId);

    @EntityGraph(attributePaths = {"bankAccount", "format"})
    List<ChequeBook> findByTenantIdAndStatusOrderByCreatedAtDescFromNoAsc(UUID tenantId, ChequeBook.Status status);

    @EntityGraph(attributePaths = {"bankAccount", "format"})
    Optional<ChequeBook> findByTenantIdAndId(UUID tenantId, UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from ChequeBook b where b.tenantId = :tenantId and b.id = :id")
    Optional<ChequeBook> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** Whether a book of the account has any of these numbers. */
    @Query("""
            select count(b) > 0 from ChequeBook b
             where b.tenantId = :tenantId and b.bankAccount.id = :bankAccountId
               and b.fromNo <= :toNo and b.toNo >= :fromNo""")
    boolean overlaps(@Param("tenantId") UUID tenantId, @Param("bankAccountId") UUID bankAccountId,
            @Param("fromNo") int fromNo, @Param("toNo") int toNo);
}
