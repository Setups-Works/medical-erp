package com.setupsworks.marunthagam.modules.payment.repository;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.payment.domain.ChequeLeaf;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ChequeLeafRepository extends JpaRepository<ChequeLeaf, UUID>, JpaSpecificationExecutor<ChequeLeaf> {

    /** The leaves of a book that have one status; {@code firstNo} is the lowest of their numbers. */
    interface BookCount {

        UUID getBookId();

        ChequeLeaf.Status getStatus();

        long getLeaves();

        int getFirstNo();
    }

    interface StatusSum {

        ChequeLeaf.Status getStatus();

        long getLeaves();

        /** Null when no leaf has an amount. */
        BigDecimal getAmount();
    }

    /** With the book and its bank account, which every shown leaf needs. */
    @Override
    @EntityGraph(attributePaths = {"book", "book.bankAccount"})
    Page<ChequeLeaf> findAll(Specification<ChequeLeaf> matching, Pageable page);

    List<ChequeLeaf> findByTenantIdAndBookIdOrderByLeafNo(UUID tenantId, UUID bookId);

    @EntityGraph(attributePaths = {"book", "book.bankAccount", "book.format"})
    Optional<ChequeLeaf> findByTenantIdAndId(UUID tenantId, UUID id);

    Optional<ChequeLeaf> findByTenantIdAndIdempotencyKey(UUID tenantId, UUID key);

    boolean existsByTenantIdAndSupplierPaymentIdAndStatusIn(UUID tenantId, UUID supplierPaymentId,
            Collection<ChequeLeaf.Status> statuses);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from ChequeLeaf l where l.tenantId = :tenantId and l.id = :id")
    Optional<ChequeLeaf> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<ChequeLeaf> findFirstByTenantIdAndBookIdAndStatusOrderByLeafNo(UUID tenantId, UUID bookId,
            ChequeLeaf.Status status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<ChequeLeaf> findByTenantIdAndBookIdAndLeafNoAndStatus(UUID tenantId, UUID bookId, int leafNo,
            ChequeLeaf.Status status);

    @Query("""
            select l.book.id as bookId, l.status as status, count(l) as leaves, min(l.leafNo) as firstNo
              from ChequeLeaf l where l.tenantId = :tenantId and l.book.id in :bookIds group by l.book.id, l.status""")
    List<BookCount> countByBook(@Param("tenantId") UUID tenantId, @Param("bookIds") Collection<UUID> bookIds);

    /** Every cheque of the business, by status. */
    @Query("""
            select l.status as status, count(l) as leaves, sum(l.amount) as amount
              from ChequeLeaf l where l.tenantId = :tenantId and l.status <> 'UNUSED' group by l.status""")
    List<StatusSum> sumByStatus(@Param("tenantId") UUID tenantId);
}
